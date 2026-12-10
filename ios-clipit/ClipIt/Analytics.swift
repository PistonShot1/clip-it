import Foundation
import FirebaseCore
import FirebaseAnalytics
import FirebaseCrashlytics

/// Anonymous usage analytics (Firebase / Google Analytics) and crash reports (Crashlytics).
/// One user setting covers both.
///
/// Privacy rules, shared with the Android and macOS apps:
/// - Only event names and small enum-like values are sent (e.g. source = "app",
///   peer_platform = "android"). Never clipboard text, device names, peer ids or IPs.
/// - No IDFA: the app doesn't link AdSupport, and ad personalisation signals are off
///   (GOOGLE_ANALYTICS_DEFAULT_ALLOW_AD_PERSONALIZATION_SIGNALS in Info.plist).
/// - The user can turn analytics off in the app; the choice is stored in UserDefaults.
enum Analytics {
    private static let enabledKey = "analytics_enabled"
    private static var configured = false

    /// Call once at launch. Analytics must never break the app: if the config is missing
    /// or doesn't look valid, Firebase isn't started and every call here is a no-op.
    ///
    /// FirebaseApp.configure() reports bad config by raising an Objective-C exception, which
    /// Swift can't catch, so the config is checked first and handed over with
    /// configure(options:) only when it passes the same checks Firebase makes.
    static func configure() {
        guard !configured else { return }
        guard FirebaseApp.app() == nil else { // already started elsewhere
            configured = true
            return
        }
        guard let path = Bundle.main.path(forResource: "GoogleService-Info", ofType: "plist") else {
            NSLog("[ClipIt] GoogleService-Info.plist not bundled; analytics off")
            return
        }
        guard let options = FirebaseOptions(contentsOfFile: path), isValid(options) else {
            NSLog("[ClipIt] GoogleService-Info.plist is invalid; analytics off")
            return
        }
        FirebaseApp.configure(options: options)
        configured = FirebaseApp.app() != nil
        if configured {
            FirebaseAnalytics.Analytics.setAnalyticsCollectionEnabled(isEnabled)
            // Crashlytics starts with FirebaseApp; this setting persists across launches.
            Crashlytics.crashlytics().setCrashlyticsCollectionEnabled(isEnabled)
        }
        #if DEBUG
        // Verify crash reporting end to end: launch with -ClipItTestCrash, relaunch normally,
        // and the report shows up in the Crashlytics console. Debug builds only.
        if configured, ProcessInfo.processInfo.arguments.contains("-ClipItTestCrash") {
            DispatchQueue.main.asyncAfter(deadline: .now() + 3) { fatalError("Crashlytics test crash") }
        }
        #endif
    }

    /// Mirrors Firebase's own checks, so configure(options:) won't raise.
    static func isValid(_ o: FirebaseOptions) -> Bool {
        // GOOGLE_APP_ID looks like 1:649885924816:ios:d8e38f97b5a8cc7f
        let appId = o.googleAppID.split(separator: ":")
        return appId.count == 4 && appId[0] == "1" && appId[2] == "ios"
            && !o.gcmSenderID.isEmpty
            && !(o.apiKey ?? "").isEmpty
            && !(o.projectID ?? "").isEmpty
            && (o.bundleID.isEmpty || o.bundleID == Bundle.main.bundleIdentifier)
    }

    static var isEnabled: Bool {
        get { UserDefaults.standard.object(forKey: enabledKey) as? Bool ?? true }
        set {
            UserDefaults.standard.set(newValue, forKey: enabledKey)
            guard configured else { return }
            FirebaseAnalytics.Analytics.setAnalyticsCollectionEnabled(newValue)
            Crashlytics.crashlytics().setCrashlyticsCollectionEnabled(newValue)
            if !newValue {
                FirebaseAnalytics.Analytics.resetAnalyticsData()
                Crashlytics.crashlytics().deleteUnsentReports()
            }
        }
    }

    // MARK: - Events (keep names and params identical across platforms)

    /// `source`: "app" (Paste button), "auto" (on open), "intent" (Send Clipboard action:
    /// Action Button, Control Center, Siri) or "shortcut" (Send Text, runs in background).
    static func clipSent(source: String, peerCount: Int) {
        log("clip_sent", ["source": source, "peer_count": peerCount])
    }

    static func clipReceived() { log("clip_received") }

    /// `peerPlatform` is the protocol's platform tag ("android", "macos", ...).
    static func pairSuccess(peerPlatform: String) {
        log("pair_success", ["peer_platform": String(peerPlatform.prefix(16))])
    }

    static func pairRejected() { log("pair_rejected") }

    static func deviceForgotten() { log("device_forgotten") }

    private static func log(_ name: String, _ params: [String: Any]? = nil) {
        guard configured else { return }
        FirebaseAnalytics.Analytics.logEvent(name, parameters: params)
    }
}
