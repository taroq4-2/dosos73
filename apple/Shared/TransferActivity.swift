import ActivityKit
import Foundation

struct TransferActivity: ActivityAttributes {
    struct ContentState: Codable, Hashable {
        let received: Int64
        let total: Int64
        let status: String
        var fraction: Double? {
            guard total > 0 else { return nil }
            return min(1, max(0, Double(received) / Double(total)))
        }
    }
    let id: UUID
    let filename: String
}

