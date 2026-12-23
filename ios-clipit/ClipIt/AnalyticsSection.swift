import SwiftUI

/// Opt-out for anonymous usage stats and crash reports. Never includes clipboard text or device names.
struct AnalyticsSection: View {
    @State private var enabled = Analytics.isEnabled

    var body: some View {
        Section {
            Toggle("Share Usage Stats and Crash Reports", isOn: $enabled)
                .tint(Theme.deepAccent)
                .onChange(of: enabled) { Analytics.isEnabled = $0 }
        } header: { Text("Privacy").textCase(nil) } footer: {
            Text("Anonymous counts like \"clip sent\" and crash details help improve Clipward. Never your clipboard, device names or network details.")
        }
    }
}
