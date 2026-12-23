import SwiftUI
import UIKit

/// Everything that's set once: sending, how long clips are kept, and privacy.
struct SettingsView: View {
    @EnvironmentObject private var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @AppStorage(ClipboardSender.autoSendKey) private var autoSend = true
    @State private var confirmingClear = false
    @State private var askingDays = false
    @State private var daysInput = ""

    private static let presets = [1, 7, 30]
    /// The picker's "Custom…" choice.
    private static let custom = 0

    var body: some View {
        NavigationStack {
            Form {
                Section {
                    Toggle("Send When Clipward Opens", isOn: $autoSend).tint(Theme.deepAccent)
                    if autoSend {
                        NavigationLink("Allow Pasting Without Asking") { PasteAccessHelp() }
                    }
                    NavigationLink { FasterSendingHelp() } label: {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Faster Ways to Send")
                            Text("Action button, Siri, Back Tap").font(.footnote).foregroundStyle(Theme.secondary)
                        }
                    }
                } header: { Text("Sending").textCase(nil) } footer: {
                    Text("Clipward keeps syncing for about 30 seconds after you leave it, then pauses until you come back.")
                }
                .listRowBackground(Theme.card)

                Section {
                    Picker("Keep Clips For", selection: retention) {
                        ForEach(Self.presets, id: \.self) { Text(Self.label($0)).tag($0) }
                        if !Self.presets.contains(engine.retentionDays) {
                            Text(Self.label(engine.retentionDays)).tag(engine.retentionDays)
                        }
                        Text("Custom…").tag(Self.custom)
                    }
                    Button("Clear History", role: .destructive) { confirmingClear = true }
                        .foregroundStyle(Theme.danger)
                        .confirmationDialog("Clear history?", isPresented: $confirmingClear, titleVisibility: .visible) {
                            Button("Clear History", role: .destructive) { engine.clearHistory() }
                        } message: {
                            Text("All clips are deleted from this device. You can't undo this.")
                        }
                } header: { Text("History").textCase(nil) } footer: {
                    Text("Older clips are deleted from this device.")
                }
                .listRowBackground(Theme.card)

                AnalyticsSection()
                    .listRowBackground(Theme.card)
            }
            .screenBackground()
            .navigationTitle("Settings")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } }
            }
            .alert("Keep Clips For", isPresented: $askingDays) {
                TextField("Days", text: $daysInput).keyboardType(.numberPad)
                Button("Cancel", role: .cancel) {}
                Button("Save") {
                    // Out of range or not a number: keep the current setting.
                    if let d = Int(daysInput.trimmingCharacters(in: .whitespaces)), (1...Retention.maxDays).contains(d) {
                        engine.setRetentionDays(d)
                    }
                }
            } message: {
                Text("Enter 1 to \(String(Retention.maxDays)) days.")
            }
        }
        .tint(Theme.accent)
    }

    private var retention: Binding<Int> {
        Binding(get: { engine.retentionDays }, set: { days in
            if days == Self.custom {
                daysInput = String(engine.retentionDays)
                askingDays = true
            } else {
                engine.setRetentionDays(days)
            }
        })
    }

    private static func label(_ days: Int) -> String { days == 1 ? "1 Day" : "\(days) Days" }
}

private struct PasteAccessHelp: View {
    var body: some View {
        Form {
            Section {
                Text("iOS asks before Clipward reads what you copied in another app. To stop it asking each time:")
                Text("1. Open Clipward in the Settings app.\n2. Tap Paste from Other Apps.\n3. Choose Allow.")
                Button("Open Settings") { openLink(UIApplication.openSettingsURLString) }
            } footer: {
                Text("Paste from Other Apps shows up after Clipward has asked once.")
            }
            .listRowBackground(Theme.card)
        }
        .screenBackground()
        .navigationTitle("Pasting")
        .navigationBarTitleDisplayMode(.inline)
    }
}

private struct FasterSendingHelp: View {
    var body: some View {
        Form {
            Section {
                Text("Add \u{201C}Send Clipboard\u{201D} to the Action button or Control Center.")
            } header: { Text("Action Button and Control Center").textCase(nil) } footer: { Text("Needs iOS 18 or later.") }
            .listRowBackground(Theme.card)

            Section {
                Text("Say \u{201C}Send clipboard with Clipward.\u{201D}")
            } header: { Text("Siri").textCase(nil) }
            .listRowBackground(Theme.card)

            Section {
                Text("1. In Shortcuts, make a shortcut with Get Clipboard, then Clipward's Send Text.\n2. In the Settings app, go to Accessibility > Touch > Back Tap > Double Tap and choose that shortcut.")
                Button("Open Shortcuts") { openLink("shortcuts://create-shortcut") }
            } header: { Text("Back Tap").textCase(nil) } footer: {
                Text("Double-tap the back of your iPhone to send what you copied, without opening Clipward.")
            }
            .listRowBackground(Theme.card)
        }
        .screenBackground()
        .navigationTitle("Faster Ways to Send")
        .navigationBarTitleDisplayMode(.inline)
    }
}

@MainActor
private func openLink(_ link: String) {
    if let url = URL(string: link) { UIApplication.shared.open(url) }
}
