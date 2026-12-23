import AppIntents

/// "Send Clipboard": opens Clip It, which reads the clipboard and sends it to
/// paired devices. Compiled into both the app and the Control Center extension,
/// which the system requires for a control's intent to open the app.
///
/// Why it opens the app: iOS only lets an app read the general pasteboard while
/// it is in the foreground (background reads return nil), so a background intent
/// can't see the clipboard. To send text without opening the app, use
/// "Send Text with Clip It" after Shortcuts' own "Get Clipboard" action.
struct SendClipboardIntent: AppIntent {
    static let title: LocalizedStringResource = "Send Clipboard"
    static let description = IntentDescription(
        "Opens Clipward and sends what's on your clipboard to your paired devices."
    )
    static let openAppWhenRun = true

    @MainActor
    func perform() async throws -> some IntentResult {
        SendClipboardHook.run?()
        return .result()
    }
}

/// Set by the app at launch. Nil in the extension, where there's nothing to do:
/// the system opens the app, and the app sends when it becomes active.
enum SendClipboardHook {
    @MainActor static var run: (() -> Void)?
}
