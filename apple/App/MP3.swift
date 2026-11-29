import AVFoundation
import Foundation

enum MP3 {
    static func convert(_ source: URL, to destination: URL, bitrate: Int) async throws {
        let asset = AVURLAsset(url: source)
        guard let track = try await asset.loadTracks(withMediaType: .audio).first else { throw CocoaError(.fileReadCorruptFile) }
        let reader = try AVAssetReader(asset: asset)
        let output = AVAssetReaderTrackOutput(track: track, outputSettings: [
            AVFormatIDKey: kAudioFormatLinearPCM, AVSampleRateKey: 44100, AVNumberOfChannelsKey: 2,
            AVLinearPCMBitDepthKey: 16, AVLinearPCMIsFloatKey: false,
            AVLinearPCMIsBigEndianKey: false, AVLinearPCMIsNonInterleaved: false
        ])
        guard reader.canAdd(output), let encoder = lame_init() else { throw CocoaError(.featureUnsupported) }
        defer { lame_close(encoder) }
        reader.add(output)
        lame_set_num_channels(encoder, 2)
        lame_set_in_samplerate(encoder, 44100)
        lame_set_brate(encoder, Int32(bitrate))
        lame_set_bWriteVbrTag(encoder, 0)
        guard lame_init_params(encoder) >= 0, reader.startReading() else { throw reader.error ?? CocoaError(.fileReadCorruptFile) }
        guard FileManager.default.createFile(atPath: destination.path, contents: nil) else { throw CocoaError(.fileWriteUnknown) }
        let file = try FileHandle(forWritingTo: destination)
        defer { try? file.close() }
        var out = [UInt8](repeating: 0, count: 65536)
        func write(_ count: Int32) throws {
            guard count >= 0 else { throw CocoaError(.fileWriteUnknown) }
            try file.write(contentsOf: Data(out.prefix(Int(count))))
        }
        while let sample = output.copyNextSampleBuffer() {
            try Task.checkCancellation()
            guard let block = CMSampleBufferGetDataBuffer(sample) else { throw CocoaError(.fileReadCorruptFile) }
            let bytes = CMBlockBufferGetDataLength(block)
            guard bytes % 4 == 0 else { throw CocoaError(.fileReadCorruptFile) }
            var pcm = [Int16](repeating: 0, count: bytes / 2)
            let status = pcm.withUnsafeMutableBytes { buf in
                CMBlockBufferCopyDataBytes(block, atOffset: 0, dataLength: bytes, destination: buf.baseAddress!)
            }
            guard status == 0 else { throw CocoaError(.fileReadCorruptFile) }
            let count = Int32(out.count)
            let encoded = lame_encode_buffer_interleaved(encoder, &pcm, Int32(bytes / 4), &out, count)
            try write(encoded)
        }
        guard reader.status == .completed else { throw reader.error ?? CocoaError(.fileReadCorruptFile) }
        let capacity = Int32(out.count)
        let finalCount = lame_encode_flush(encoder, &out, capacity)
        try write(finalCount)
    }
}

