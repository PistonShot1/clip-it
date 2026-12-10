import XCTest
import FirebaseCore
@testable import ClipIt

/// A bad GoogleService-Info.plist must turn analytics off, never reach
/// FirebaseApp.configure (which raises an uncatchable exception on bad config).
final class AnalyticsConfigTests: XCTestCase {
    private func options(appId: String = "1:649885924816:ios:d8e38f97b5a8cc7fa48dd5",
                         sender: String = "649885924816",
                         apiKey: String? = "AIzaTest",
                         project: String? = "clipward-app") -> FirebaseOptions {
        let o = FirebaseOptions(googleAppID: appId, gcmSenderID: sender)
        o.apiKey = apiKey
        o.projectID = project
        return o
    }

    func testValidConfigPasses() {
        XCTAssertTrue(Analytics.isValid(options()))
    }

    func testMalformedAppIdFails() {
        XCTAssertFalse(Analytics.isValid(options(appId: "")))
        XCTAssertFalse(Analytics.isValid(options(appId: "not-an-id")))
        XCTAssertFalse(Analytics.isValid(options(appId: "1:649885924816:android:abc")))
    }

    func testMissingFieldsFail() {
        XCTAssertFalse(Analytics.isValid(options(sender: "")))
        XCTAssertFalse(Analytics.isValid(options(apiKey: nil)))
        XCTAssertFalse(Analytics.isValid(options(project: "")))
    }
}
