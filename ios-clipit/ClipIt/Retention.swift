import Foundation

/// How long clips are kept before they're deleted.
enum Retention {
    static let defaultDays = 1
    static let maxDays = 3650
    static let key = "retentionDays"

    static func clamp(_ days: Int) -> Int { min(max(days, 1), maxDays) }

    /// Clips copied before this date are expired.
    static func cutoff(now: Date = Date(), days: Int) -> Date {
        now.addingTimeInterval(-TimeInterval(clamp(days)) * 24 * 60 * 60)
    }
}
