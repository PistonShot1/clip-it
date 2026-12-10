import SwiftUI

/// Opt-out for anonymous usage stats and crash reports. Never includes clipboard text or device names.
struct AnalyticsSection: View {
    @State private var enabled = Analytics.isEnabled

    var body: some View {
        Section {
            Toggle("Share usage stats and crash reports", isOn: $enabled)
                .onChange(of: enabled) { Analytics.isEnabled = $0 }
        } footer: {
            Text("Anonymous counts like \"clip sent\" and crash details help improve Clip It. Never your clipboard, device names or network details.")
        }
    }
}
