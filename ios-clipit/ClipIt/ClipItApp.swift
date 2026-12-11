import SwiftUI

@main
struct ClipItApp: App {
    @ObservedObject private var engine = SyncEngine.shared
    @Environment(\.scenePhase) private var scenePhase

    init() {
        // The Send Clipboard intent (Shortcuts, Siri, Action Button, Control Center)
        // opens the app and asks for a send.
        SendClipboardHook.run = { ClipboardSender.shared.requestSend() }
        Analytics.configure()
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
                .environmentObject(engine)
        }
        .onChange(of: scenePhase) { phase in
            switch phase {
            case .active:
                engine.start()
                ClipboardSender.shared.appBecameActive()
            case .background: engine.enterBackground() // keep syncing for the time iOS allows
            default: break
            }
        }
    }
}
