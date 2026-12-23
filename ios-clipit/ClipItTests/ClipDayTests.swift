import XCTest
@testable import ClipIt

final class ClipDayTests: XCTestCase {
    func testGroupsByDayAndKeepsOrder() {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(identifier: "UTC")!
        let noon = Date(timeIntervalSince1970: 1_700_049_600) // 15 Nov 2023, 12:00 UTC
        let clips = [0.0, -3600, -86400, -90000].enumerated().map { i, offset in
            HistoryItem(direction: "in", text: "\(i)", device: "Mac", date: noon.addingTimeInterval(offset))
        }
        let days = ClipDay.group(clips, calendar: cal)
        XCTAssertEqual(days.map { $0.clips.map(\.text) }, [["0", "1"], ["2", "3"]])
        XCTAssertTrue(ClipDay.group([]).isEmpty)
    }
}
