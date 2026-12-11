@testable import ClipIt
import XCTest

final class RetentionTests: XCTestCase {
    private let day: TimeInterval = 24 * 60 * 60
    private let now = Date(timeIntervalSince1970: 1_000_000_000)

    func testDefaultIsOneDay() {
        XCTAssertEqual(Retention.defaultDays, 1)
    }

    func testClampsToAtLeastOneDay() {
        XCTAssertEqual(Retention.clamp(0), 1)
        XCTAssertEqual(Retention.clamp(-3), 1)
        XCTAssertEqual(Retention.clamp(14), 14)
        XCTAssertEqual(Retention.clamp(1_000_000), Retention.maxDays)
    }

    func testCutoffIsDaysBeforeNow() {
        XCTAssertEqual(Retention.cutoff(now: now, days: 1), now.addingTimeInterval(-day))
        XCTAssertEqual(Retention.cutoff(now: now, days: 30), now.addingTimeInterval(-30 * day))
    }
}
