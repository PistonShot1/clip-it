@testable import ClipIt
import XCTest

final class ClipboardPolicyTests: XCTestCase {
    private let now = Date(timeIntervalSince1970: 1_000_000)

    func testReadsOnFirstLaunchAndWhenChanged() {
        XCTAssertTrue(ClipboardPolicy.shouldRead(changeCount: 5, lastSeen: nil, autoSend: true, force: false))
        XCTAssertTrue(ClipboardPolicy.shouldRead(changeCount: 6, lastSeen: 5, autoSend: true, force: false))
    }

    func testSkipsReadWhenUnchangedOrAutoSendOff() {
        XCTAssertFalse(ClipboardPolicy.shouldRead(changeCount: 5, lastSeen: 5, autoSend: true, force: false))
        XCTAssertFalse(ClipboardPolicy.shouldRead(changeCount: 6, lastSeen: 5, autoSend: false, force: false))
    }

    func testForcedReadIgnoresChangeCountAndToggle() {
        XCTAssertTrue(ClipboardPolicy.shouldRead(changeCount: 5, lastSeen: 5, autoSend: false, force: true))
    }

    func testSendsNewText() {
        let last = ClipboardPolicy.Last(text: "old", at: now)
        XCTAssertTrue(ClipboardPolicy.shouldSend(text: "new", last: last, now: now, force: false))
    }

    func testNeverSendsEmptyText() {
        let last = ClipboardPolicy.Last(text: nil, at: .distantPast)
        XCTAssertFalse(ClipboardPolicy.shouldSend(text: "", last: last, now: now, force: true))
    }

    func testAutoSendDoesNotEchoLastSyncedText() {
        let last = ClipboardPolicy.Last(text: "from mac", at: now.addingTimeInterval(-3600))
        XCTAssertFalse(ClipboardPolicy.shouldSend(text: "from mac", last: last, now: now, force: false))
    }

    func testForcedSendOfSameTextDedupesDoubleTrigger() {
        let recent = ClipboardPolicy.Last(text: "x", at: now.addingTimeInterval(-1))
        XCTAssertFalse(ClipboardPolicy.shouldSend(text: "x", last: recent, now: now, force: true))
        let older = ClipboardPolicy.Last(text: "x", at: now.addingTimeInterval(-10))
        XCTAssertTrue(ClipboardPolicy.shouldSend(text: "x", last: older, now: now, force: true))
    }
}
