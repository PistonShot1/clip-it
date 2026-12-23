import Foundation
import UIKit

/// Pure rules for when the clipboard should be read and sent. Kept free of
/// UIKit so they can be unit tested.
enum ClipboardPolicy {
    /// What was last synced through Clip It (sent, or received from a peer).
    struct Last: Equatable {
        var text: String?
        var at: Date
    }

    /// A forced send of the same text within this window counts as a double trigger
    /// (e.g. the Send Clipboard intent and the foreground auto-send firing together).
    static let duplicateWindow: TimeInterval = 3

    /// Read the pasteboard only if it changed since we last looked (reading another
    /// app's content can show the "Allow Paste" prompt), unless the user asked to send.
    static func shouldRead(changeCount: Int, lastSeen: Int?, autoSend: Bool, force: Bool) -> Bool {
        if force { return true }
        guard autoSend else { return false }
        return lastSeen != changeCount
    }

    static func shouldSend(text: String, last: Last, now: Date, force: Bool) -> Bool {
        guard !text.isEmpty else { return false }
        guard text == last.text else { return true }
        // Same text as last synced: an automatic send would just echo it back.
        guard force else { return false }
        return now.timeIntervalSince(last.at) > duplicateWindow
    }
}

/// Sends this iPhone's clipboard to paired devices: automatically when the app
/// becomes active (if the clipboard changed), from the PasteButton, and when the
/// Send Clipboard intent (Shortcuts, Siri, Action Button, Control Center) opens the app.
@MainActor
final class ClipboardSender {
    static let shared = ClipboardSender()

    /// UserDefaults key for the "Send clipboard when Clip It opens" toggle.
    static let autoSendKey = "autoSendOnOpen"
    private static let changeCountKey = "lastPasteboardChangeCount"

    private let defaults = UserDefaults.standard
    private var engine: SyncEngine { SyncEngine.shared }
    private var forceOnActive = false
    private var last = ClipboardPolicy.Last(text: nil, at: .distantPast)

    private var autoSend: Bool {
        defaults.object(forKey: Self.autoSendKey) as? Bool ?? true
    }

    /// Called every time the app becomes active.
    func appBecameActive() {
        let force = forceOnActive
        forceOnActive = false
        // Nothing paired yet: don't show the paste prompt for a send that can't go anywhere.
        guard force || !engine.trusted.isEmpty else { return }
        let pb = UIPasteboard.general
        let change = pb.changeCount // reading changeCount/hasStrings never prompts
        guard ClipboardPolicy.shouldRead(
            changeCount: change,
            lastSeen: defaults.object(forKey: Self.changeCountKey) as? Int,
            autoSend: autoSend,
            force: force
        ) else { return }
        defaults.set(change, forKey: Self.changeCountKey)

        // This read shows the "Allow Paste" prompt unless the user set
        // Settings → Clip It → Paste from Other Apps → Allow. If they tap
        // Don't Allow, `string` is nil and we don't ask again until the clipboard changes.
        guard pb.hasStrings, let text = pb.string, !text.isEmpty else {
            if force { engine.announce("Clipboard is empty") }
            return
        }
        send(text, force: force, source: force ? "intent" : "auto")
    }

    /// The Send Clipboard intent ran. The pasteboard can only be read while the
    /// app is in the foreground, so if we're not active yet, send on activation.
    func requestSend() {
        forceOnActive = true
        if UIApplication.shared.applicationState == .active { appBecameActive() }
    }

    /// The user pressed PasteButton.
    func sendFromPasteButton(_ text: String) {
        defaults.set(UIPasteboard.general.changeCount, forKey: Self.changeCountKey)
        guard !text.isEmpty else { return engine.announce("Clipboard is empty") }
        send(text, force: true, source: "app")
    }

    /// The user typed (or edited) text in the composer, or sent an old clip again.
    /// `completion` gets the number of devices it went to.
    func sendTyped(_ text: String, completion: ((Int) -> Void)? = nil) {
        guard !text.isEmpty else { return }
        send(text, force: true, source: "app", completion: completion)
    }

    /// Copy an old clip back to this pasteboard without sending it again.
    func copyLocally(_ text: String) {
        UIPasteboard.general.string = text
        noteReceived(text)
        engine.announce("Copied")
    }

    /// A clip from a peer was written to the pasteboard: don't send it back.
    func noteReceived(_ text: String) {
        defaults.set(UIPasteboard.general.changeCount, forKey: Self.changeCountKey)
        last = .init(text: text, at: Date())
    }

    /// `source` is only for analytics: "auto", "intent" (Send Clipboard action) or "app".
    private func send(_ text: String, force: Bool, source: String, completion: ((Int) -> Void)? = nil) {
        let now = Date()
        guard ClipboardPolicy.shouldSend(text: text, last: last, now: now, force: force) else { return }
        last = .init(text: text, at: now)
        engine.sendWhenReady(text, source: source) { [weak self] n in
            // It went nowhere, so sending it again right away isn't a duplicate.
            if n == 0 { self?.last = .init(text: nil, at: .distantPast) }
            self?.engine.announce(SyncEngine.resultMessage(n))
            completion?(n)
        }
    }
}
