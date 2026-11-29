import AVKit
import SwiftUI
import MediaPlayer

final class Playback: ObservableObject {
    static let shared = Playback()
    let player = AVPlayer()
    private var current: Job?
    private var timer: Task<Void,Never>?
    private var ended: NSObjectProtocol?
    private init() {
        let commands = MPRemoteCommandCenter.shared()
        commands.playCommand.addTarget { [weak self] _ in self?.player.play(); return .success }
        commands.pauseCommand.addTarget { [weak self] _ in self?.player.pause(); return .success }
        ended = NotificationCenter.default.addObserver(forName:.AVPlayerItemDidPlayToEndTime,object:nil,queue:.main) { [weak self] note in
            guard let self, let item = note.object as? AVPlayerItem, item === self.player.currentItem else { return }
            self.stop()
        }
    }
    func open(_ job: Job) {
        guard current?.id != job.id else { return }
        savePosition()
        do {
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(.playback,mode:.moviePlayback); try session.setActive(true)
        } catch { return }
        current = job
        player.replaceCurrentItem(with:AVPlayerItem(url:job.file))
        if UserDefaults.standard.bool(forKey:"bookmarks") {
            let time = UserDefaults.standard.double(forKey:"position."+job.id.uuidString)
            if time > 0 { player.seek(to:CMTime(seconds:time,preferredTimescale:600)) }
        }
        player.audiovisualBackgroundPlaybackPolicy = .continuesIfPossible
        MPNowPlayingInfoCenter.default().nowPlayingInfo = [MPMediaItemPropertyTitle:job.name]
        player.play()
    }
    func sleep(minutes: Int) {
        timer?.cancel()
        if minutes > 0 { timer = Task { @MainActor in
            do { try await Task.sleep(for:.seconds(minutes * 60)); stop() } catch { }
        } }
    }
    func savePosition() {
        guard let current, UserDefaults.standard.bool(forKey:"bookmarks"), player.currentTime().seconds.isFinite else { return }
        UserDefaults.standard.set(player.currentTime().seconds,forKey:"position."+current.id.uuidString)
    }
    func stop() {
        savePosition(); timer?.cancel(); player.pause(); player.replaceCurrentItem(with:nil); current = nil
        MPNowPlayingInfoCenter.default().nowPlayingInfo = nil
        try? AVAudioSession.sharedInstance().setActive(false,options:.notifyOthersOnDeactivation)
    }
}
struct PlayerSheet: View {
    let job: Job
    @Environment(\.dismiss) var dismiss
    @State private var minutes = 0
    var body: some View {
        NavigationStack {
            VStack {
                VideoPlayer(player:Playback.shared.player).frame(minHeight:180)
                Picker("Sleep timer",selection:$minutes) {
                    Text("Off").tag(0)
                    ForEach([5,15,30,60],id:\.self) { n in Text(Duration.seconds(n * 60).formatted(.units(allowed:[.minutes]))).tag(n) }
                }.onChange(of:minutes) { _, n in Playback.shared.sleep(minutes:n) }
                NavigationLink("Export clip") { ClipEditor(job:job) }
                Button("Stop playback") { Playback.shared.stop(); dismiss() }
            }.padding().navigationTitle(job.name).navigationBarTitleDisplayMode(.inline)
            .toolbar { Button("Done") { dismiss() } }
        }.onAppear { Playback.shared.open(job) }.onDisappear { Playback.shared.savePosition() }
    }
}

