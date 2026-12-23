import AppIntents
import Foundation

/// "Send Text": sends the given text without opening the app. The app is
/// launched in the background, connects to paired devices on this Wi-Fi, sends,
/// and disconnects. Pair it with Shortcuts' "Get Clipboard" to send the clipboard
/// without opening Clip It, or turn on "Show in Share Sheet" in that shortcut to
/// send selected text from any app.
struct SendTextIntent: AppIntent {
    static let title: LocalizedStringResource = "Send Text"
    static let description = IntentDescription(
        "Sends text to your paired devices without opening Clipward. Use it after Get Clipboard to send your clipboard."
    )
    static let openAppWhenRun = false

    @Parameter(title: "Text", inputOptions: String.IntentInputOptions(multiline: true))
    var text: String

    static var parameterSummary: some ParameterSummary {
        Summary("Send \(\.$text) to paired devices")
    }

    @MainActor
    func perform() async throws -> some IntentResult & ProvidesDialog {
        guard !text.isEmpty else { throw SendError.empty }
        let sent = await SyncEngine.shared.sendInBackground(text)
        guard sent > 0 else { throw SendError.noDevice }
        return .result(dialog: "\(SyncEngine.resultMessage(sent))")
    }

    enum SendError: Error, CustomLocalizedStringResourceConvertible {
        case empty, noDevice

        var localizedStringResource: LocalizedStringResource {
            switch self {
            case .empty: return "There's no text to send."
            case .noDevice: return "No paired device answered. Make sure Clipward is running on your other device and both are on the same Wi-Fi."
            }
        }
    }
}

/// Siri phrases and the Action Button / Spotlight entry.
struct ClipItShortcuts: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(
            intent: SendClipboardIntent(),
            phrases: [
                "Send clipboard with \(.applicationName)",
                "Send my clipboard to my Mac with \(.applicationName)",
                "\(.applicationName) send clipboard",
            ],
            shortTitle: "Send Clipboard",
            systemImageName: "doc.on.clipboard"
        )
    }
}
