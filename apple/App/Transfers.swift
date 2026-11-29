import ActivityKit
import SwiftUI
import UserNotifications

final class Transfers: NSObject, ObservableObject, URLSessionDownloadDelegate, @unchecked Sendable {
    static let shared = Transfers()
    static let sessionID = "com.os73.dosos73.apple.transfers"
    @Published private(set) var jobs: [Job] = []
    private var tasks: [UUID: URLSessionDownloadTask] = [:]
    private var lastUpdate: [UUID: Date] = [:]
    private var restored = false
    var backgroundCompletion: (() -> Void)?
    private let db = URL.applicationSupportDirectory.appendingPathComponent("transfers.json")
    lazy var session: URLSession = {
        let config = URLSessionConfiguration.background(withIdentifier: Self.sessionID)
        config.sessionSendsLaunchEvents = true
        return URLSession(configuration: config, delegate: self, delegateQueue: .main)
    }()
    private override init() {
        super.init()
        if let data = try? Data(contentsOf: db), let saved = try? JSONDecoder().decode([Job].self, from: data) { jobs = saved }
    }
    func reconnect() {
        guard !restored else { return }
        session.getAllTasks { list in DispatchQueue.main.async {
            guard !self.restored else { return }
            for case let task as URLSessionDownloadTask in list {
                if let id = self.id(task) { self.tasks[id] = task }
            }
            for i in self.jobs.indices {
                let j = self.jobs[i]
                if j.phase == .downloading && self.tasks[j.id] == nil { self.jobs[i].phase = .waiting }
                if j.phase == .converting { self.convert(j) }
            }
            self.restored = true
            self.schedule()
        } }
    }
    private func save() {
        do {
            try FileManager.default.createDirectory(at: db.deletingLastPathComponent(), withIntermediateDirectories: true)
            try JSONEncoder().encode(jobs).write(to: db, options: .atomic)
        } catch { NSLog("Transfer index could not be saved: %@", error.localizedDescription) }
    }
    private func id(_ task: URLSessionTask) -> UUID? { task.taskDescription.flatMap(UUID.init(uuidString:)) }
    func enqueue(_ url: URL, bitrate: Int) {
        guard !jobs.contains(where: { $0.source == url && $0.bitrate == bitrate && $0.phase != .finished && $0.phase != .failed }) else { return }
        jobs.append(Job(source: url, bitrate: bitrate, name: Input.filename(url.lastPathComponent)))
        save(); schedule()
    }
    func schedule() {
        guard restored else { return }
        let limit = max(1, UserDefaults.standard.integer(forKey: "slots"))
        while jobs.filter({ $0.phase == .downloading }).count < limit,
              let i = jobs.firstIndex(where: { $0.phase == .waiting }) {
            let job = jobs[i]
            var req = URLRequest(url: job.source)
            req.allowsCellularAccess = !UserDefaults.standard.bool(forKey: "wifi")
            let task = tasks[job.id] ?? session.downloadTask(with: req)
            task.taskDescription = job.id.uuidString
            tasks[job.id] = task
            jobs[i].phase = .downloading
            save()
            if UserDefaults.standard.object(forKey: "live") as? Bool != false,
               ActivityAuthorizationInfo().areActivitiesEnabled,
               !Activity<TransferActivity>.activities.contains(where: { $0.attributes.id == job.id }) {
                _ = try? Activity.request(attributes: TransferActivity(id: job.id, filename: job.name),
                    content: ActivityContent(state: state(jobs[i]), staleDate: Date().addingTimeInterval(120)), pushType: nil)
            }
            task.resume()
        }
    }
    func move(from: IndexSet, to: Int) { jobs.move(fromOffsets: from, toOffset: to); save() }
    func toggle(_ job: Job) {
        guard let i = jobs.firstIndex(where: { $0.id == job.id }) else { return }
        switch jobs[i].phase {
        case .downloading, .waiting: tasks[job.id]?.suspend(); jobs[i].phase = .paused
        case .paused, .failed: jobs[i].phase = .waiting; jobs[i].error = nil
        default: return
        }
        save(); updateLive(jobs[i]); schedule()
    }
    func remove(_ job: Job) {
        guard job.phase != .converting else { return }
        tasks.removeValue(forKey: job.id)?.cancel()
        try? FileManager.default.removeItem(at: job.folder)
        jobs.removeAll { $0.id == job.id }
        lastUpdate.removeValue(forKey: job.id)
        endLive(job); save(); schedule()
    }
    private func state(_ job: Job) -> TransferActivity.ContentState {
        .init(received: job.received, total: job.total, status: job.phase.rawValue)
    }
    private func updateLive(_ job: Job) {
        let content = ActivityContent(state: state(job), staleDate: Date().addingTimeInterval(120))
        for activity in Activity<TransferActivity>.activities where activity.attributes.id == job.id {
            Task { await activity.update(content) }
        }
    }
    private func endLive(_ job: Job) {
        for activity in Activity<TransferActivity>.activities where activity.attributes.id == job.id {
            Task { await activity.end(ActivityContent(state: state(job), staleDate: nil), dismissalPolicy: .immediate) }
        }
    }
    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didWriteData bytesWritten: Int64, totalBytesWritten: Int64, totalBytesExpectedToWrite: Int64) {
        guard let key = id(downloadTask), let i = jobs.firstIndex(where: { $0.id == key }),
              Date().timeIntervalSince(lastUpdate[key] ?? .distantPast) >= 1 else { return }
        lastUpdate[key] = .now
        jobs[i].received = totalBytesWritten; jobs[i].total = totalBytesExpectedToWrite
        updateLive(jobs[i])
    }
    func urlSession(_ session: URLSession, downloadTask: URLSessionDownloadTask, didFinishDownloadingTo location: URL) {
        guard let key = id(downloadTask), let i = jobs.firstIndex(where: { $0.id == key }) else { return }
        do {
            guard let response = downloadTask.response as? HTTPURLResponse, (200..<300).contains(response.statusCode),
                  response.url?.scheme == "https", response.mimeType?.lowercased() != "text/html" else { throw URLError(.badServerResponse) }
            let job = jobs[i]
            try FileManager.default.createDirectory(at: job.folder, withIntermediateDirectories: true)
            jobs[i].name = Input.filename(response.suggestedFilename ?? job.name)
            let dest = job.bitrate != 0 ? staged(job) : jobs[i].file
            if FileManager.default.fileExists(atPath: dest.path) { try FileManager.default.removeItem(at: dest) }
            try FileManager.default.moveItem(at: location, to: dest)
            jobs[i].received = downloadTask.countOfBytesReceived; jobs[i].total = jobs[i].received
            if job.bitrate != 0 { jobs[i].phase = .converting; save(); updateLive(jobs[i]); convert(jobs[i]) }
            else { finish(key, error: nil) }
        } catch { finish(key, error: error) }
    }
    private func staged(_ j: Job) -> URL { j.folder.appendingPathComponent(".source") }
    private func convert(_ job: Job) {
        let stage = staged(job)
        let ext = job.bitrate < 0 ? ".mp4" : ".mp3"
        let dest = job.folder.appendingPathComponent((job.name as NSString).deletingPathExtension + ext)
        let temp = job.folder.appendingPathComponent(".encoding" + ext)
        Task {
            do {
                try? FileManager.default.removeItem(at: temp)
                if job.bitrate < 0 {
                    try await MediaExport.video(source: stage, output: temp, resolution: -job.bitrate)
                } else {
                    try await MP3.convert(stage, to: temp, bitrate: job.bitrate)
                }
                if FileManager.default.fileExists(atPath: dest.path) { try FileManager.default.removeItem(at: dest) }
                try FileManager.default.moveItem(at: temp, to: dest)
                await MainActor.run {
                    if let i = self.jobs.firstIndex(where: { $0.id == job.id }) { self.jobs[i].name = dest.lastPathComponent }
                    self.finish(job.id, error: nil)
                }
                try? FileManager.default.removeItem(at: stage)
            } catch { await MainActor.run { self.finish(job.id, error: error) } }
        }
    }
    private func finish(_ key: UUID, error: Error?) {
        guard let i = jobs.firstIndex(where: { $0.id == key }) else { return }
        jobs[i].phase = error == nil ? .finished : .failed
        jobs[i].error = error?.localizedDescription
        if error == nil, UserDefaults.standard.data(forKey: Destination.key) != nil {
            let file = jobs[i].file
            DispatchQueue.global(qos: .utility).async {
                do { try Destination.copy(file) } catch {
                    DispatchQueue.main.async {
                        guard let index = self.jobs.firstIndex(where: { $0.id == key }) else { return }
                        self.jobs[index].error = error.localizedDescription
                        self.save()
                    }
                }
            }
        }
        lastUpdate.removeValue(forKey: key)
        if error == nil, UserDefaults.standard.bool(forKey: "notify") {
            let note = UNMutableNotificationContent()
            note.title = NSLocalizedString("Download complete", comment: "")
            note.body = jobs[i].name
            UNUserNotificationCenter.current().add(.init(identifier: key.uuidString, content: note, trigger: nil))
        }
        tasks.removeValue(forKey: key); endLive(jobs[i]); save(); schedule()
    }
    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        if let key = id(task), let error, tasks[key]?.taskIdentifier == task.taskIdentifier { finish(key, error: error) }
    }
    func urlSessionDidFinishEvents(forBackgroundURLSession session: URLSession) {
        let done = backgroundCompletion; backgroundCompletion = nil; done?()
    }
}

