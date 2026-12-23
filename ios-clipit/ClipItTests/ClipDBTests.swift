@testable import ClipIt
import XCTest

final class ClipDBTests: XCTestCase {
    func testDeleteRemovesOnlyThatClip() {
        let db = ClipDB()
        let a = HistoryItem(id: UUID(), direction: "in", text: "a", device: "test", date: Date())
        let b = HistoryItem(id: UUID(), direction: "out", text: "b", device: "test", date: Date())
        db.insert(a)
        db.insert(b)
        defer { db.delete(id: b.id) }
        db.delete(id: a.id)
        let ids = db.all().map(\.id)
        XCTAssertFalse(ids.contains(a.id))
        XCTAssertTrue(ids.contains(b.id))
    }
}
