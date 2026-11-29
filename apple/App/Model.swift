import Foundation

enum Phase: String, Codable { case waiting, downloading, paused, converting, finished, failed }
struct Job: Codable, Identifiable {
    var id = UUID()
    let source: URL
    let bitrate: Int
    var name: String
    var phase: Phase = .waiting
    var received: Int64 = 0
    var total: Int64 = -1
    var error: String?
    var fraction: Double? { total > 0 ? min(1, Double(received) / Double(total)) : nil }
    var folder: URL { URL.documentsDirectory.appending(path: id.uuidString, directoryHint: .isDirectory) }
    var file: URL { folder.appendingPathComponent(name) }
}

enum Input {
    static func url(_ text: String) -> URL? {
        let clean = text.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !clean.contains(where: \.isWhitespace),
              let url = URL(string: clean), url.scheme?.lowercased() == "https",
              let host = url.host, !host.isEmpty, url.user == nil, url.password == nil else { return nil }
        return url
    }
    static func filename(_ value: String?) -> String {
        let leaf = (value ?? "").components(separatedBy: CharacterSet(charactersIn: "/\\")).last ?? ""
        let result = leaf.components(separatedBy: .controlCharacters).joined()
            .trimmingCharacters(in: CharacterSet(charactersIn: ". ").union(.whitespacesAndNewlines))
        return result.isEmpty ? "Download" : String(result.prefix(120))
    }
}

