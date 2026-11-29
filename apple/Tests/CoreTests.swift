import XCTest
import AVFoundation
@testable import DosOS

final class CoreTests: XCTestCase {
    func testInputAndNames() {
        XCTAssertEqual(Input.url(" https://example.org/test.mp4\n")?.host,"example.org")
        for text in ["http://example.org/a","file:///a","https://user:pass@example.org/a","not a link"] { XCTAssertNil(Input.url(text)) }
        XCTAssertEqual(Input.filename("../unsafe\\safe.mp3"),"safe.mp3")
        XCTAssertEqual(Input.filename("..."),"Download")
    }
    func testUnknownProgressAndBounds() {
        XCTAssertNil(TransferActivity.ContentState(received:10,total:-1,status:"downloading").fraction)
        XCTAssertEqual(TransferActivity.ContentState(received:12,total:10,status:"finished").fraction,1)
    }
    func testOfflineMP3() async throws {
        let folder = URL.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        try FileManager.default.createDirectory(at:folder,withIntermediateDirectories:true)
        defer { try? FileManager.default.removeItem(at:folder) }
        let source = folder.appendingPathComponent("tone.wav")
        let dest = folder.appendingPathComponent("audio.mp3")
        let format = try XCTUnwrap(AVAudioFormat(standardFormatWithSampleRate:44100,channels:2))
        let buffer = try XCTUnwrap(AVAudioPCMBuffer(pcmFormat:format,frameCapacity:44100))
        buffer.frameLength = 44100
        for c in 0..<2 {
            for i in 0..<44100 { buffer.floatChannelData![c][i] = Float(sin(Double(i)*0.06)*0.25) }
        }
        do { let f = try AVAudioFile(forWriting:source,settings:format.settings); try f.write(from:buffer) }
        try await MP3.convert(source,to:dest,bitrate:192)
        let duration = try await AVURLAsset(url:dest).load(.duration)
        XCTAssertEqual(duration.seconds,1,accuracy:0.16)
        XCTAssertGreaterThan(try Data(contentsOf:dest).count,10000)
    }
}

