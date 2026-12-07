import SwiftUI

@main
struct ClipItApp: App {
    @StateObject private var engine = SyncEngine()
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        WindowGroup {
            ContentView()
                .environmentObject(engine)
        }
        .onChange(of: scenePhase) { phase in
            switch phase {
            case .active: engine.start()
            case .background: engine.stop() // iOS suspends us anyway; reconnect on return
            default: break
            }
        }
    }
}
