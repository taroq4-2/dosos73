import AVFoundation
import SwiftUI
import UniformTypeIdentifiers

enum MediaExport {
    static func video(source: URL, output: URL, resolution: Int, start: Double = 0, end: Double? = nil) async throws {
        let asset = AVURLAsset(url:source)
        let seconds = try await asset.load(.duration).seconds
        let until = end ?? seconds
        guard seconds.isFinite, start >= 0, until <= seconds + 0.05, until > start else { throw URLError(.cannotDecodeContentData) }
        let preset = resolution == 720 ? AVAssetExportPreset1280x720 : resolution == 1080 ? AVAssetExportPreset1920x1080 : AVAssetExportPresetHighestQuality
        guard let session = AVAssetExportSession(asset:asset,presetName:preset),
              session.supportedFileTypes.contains(.mp4) else { throw CocoaError(.featureUnsupported) }
        session.outputURL = output; session.outputFileType = .mp4
        session.timeRange = CMTimeRange(start:CMTime(seconds:start,preferredTimescale:600),end:CMTime(seconds:until,preferredTimescale:600))
        await session.export()
        guard session.status == .completed else { throw session.error ?? CocoaError(.fileWriteUnknown) }
    }
}

enum Destination {
    static let key = "exportFolder"
    static func set(_ url: URL) throws {
        guard url.startAccessingSecurityScopedResource() else { throw CocoaError(.fileWriteNoPermission) }
        defer { url.stopAccessingSecurityScopedResource() }
        UserDefaults.standard.set(try url.bookmarkData(options:.minimalBookmark,includingResourceValuesForKeys:nil,relativeTo:nil),forKey:key)
    }
    static func copy(_ source: URL) throws {
        guard let data = UserDefaults.standard.data(forKey:key) else { return }
        var stale = false
        let directory = try URL(resolvingBookmarkData:data,options:[],relativeTo:nil,bookmarkDataIsStale:&stale)
        guard directory.startAccessingSecurityScopedResource() else { throw CocoaError(.fileWriteNoPermission) }
        defer { directory.stopAccessingSecurityScopedResource() }
        if stale { UserDefaults.standard.set(try directory.bookmarkData(options:.minimalBookmark,includingResourceValuesForKeys:nil,relativeTo:nil),forKey:key) }
        var target = directory.appendingPathComponent(source.lastPathComponent)
        var n = 1
        while FileManager.default.fileExists(atPath:target.path) {
            n += 1
            let stem = source.deletingPathExtension().lastPathComponent
            target = directory.appendingPathComponent("\(stem) (\(n))")
            if !source.pathExtension.isEmpty { target.appendPathExtension(source.pathExtension) }
        }
        try FileManager.default.copyItem(at:source,to:target)
    }
}

struct ClipEditor: View {
    let job: Job
    @State private var start = 0.0
    @State private var end = 0.0
    @State private var duration = 0.0
    @State private var url: URL?
    @State private var error = ""
    @State private var busy = false
    var body: some View {
        Form {
            if duration > 0 {
                LabeledContent("From") { Text(start,format:.number.precision(.fractionLength(1))) }
                Slider(value:$start,in:0...duration).accessibilityLabel("From")
                LabeledContent("Until") { Text(end,format:.number.precision(.fractionLength(1))) }
                Slider(value:$end,in:0...duration).accessibilityLabel("Until")
                Button("Export clip") {
                    busy = true; error = ""
                    Task {
                        defer { busy = false }
                        let output = URL.temporaryDirectory.appendingPathComponent(UUID().uuidString + ".mp4")
                        do {
                            try await MediaExport.video(source:job.file,output:output,resolution:0,start:start,end:end)
                            if let url { try? FileManager.default.removeItem(at:url) }
                            url = output
                        } catch let e { error = e.localizedDescription }
                    }
                }.disabled(busy || start >= end)
            }
            if busy { ProgressView() }
            if !error.isEmpty { Text(error).foregroundStyle(.red) }
            if let url { ShareLink(item:url) { Label("Save clip",systemImage:"square.and.arrow.up") } }
        }.navigationTitle("Export clip").task {
            do {
                duration = try await AVURLAsset(url:job.file).load(.duration).seconds
                end = duration
            } catch let e { error = e.localizedDescription }
        }
    }
}

