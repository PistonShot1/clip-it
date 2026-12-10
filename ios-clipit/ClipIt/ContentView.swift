import SwiftUI
import UIKit

struct ContentView: View {
    @EnvironmentObject private var engine: SyncEngine
    @State private var toast: String?
    @AppStorage(ClipboardSender.autoSendKey) private var autoSend = true

    @State private var tab = "clips"

    var body: some View {
        TabView(selection: $tab) {
            clipsTab
                .tabItem { Label("Clips", systemImage: "doc.on.clipboard") }
                .tag("clips")
            DevicesView()
                .tabItem { Label("Devices", systemImage: "laptopcomputer.and.iphone") }
                .badge(engine.pendingApprovals)
                .tag("devices")
        }
        // A pairing request needs the user, so bring them to it.
        .onChange(of: engine.pendingApprovals) { count in
            if count > 0 { tab = "devices" }
        }
    }

    private var clipsTab: some View {
        NavigationStack {
            List {
                Section {
                    // PasteButton reads the clipboard without the "Allow Paste" prompt.
                    PasteButton(payloadType: String.self) { strings in
                        DispatchQueue.main.async {
                            ClipboardSender.shared.sendFromPasteButton(strings.first ?? "")
                        }
                    }
                    .labelStyle(.titleAndIcon)
                    .frame(maxWidth: .infinity, alignment: .center)
                    Toggle("Send clipboard when Clip It opens", isOn: $autoSend)
                } footer: {
                    Text(autoSend
                         ? "New clipboard text goes out as soon as you open Clip It. Paste sends it again. Clips from your other devices land on this clipboard while Clip It is open."
                         : "Tap Paste to send your clipboard. Clips from your other devices land on this clipboard while Clip It is open.")
                }

                Section {
                    if autoSend {
                        VStack(alignment: .leading, spacing: 6) {
                            Text("Skip the paste prompt").bold()
                            Text("In Settings → Clip It → Paste from Other Apps, choose Allow so iOS stops asking each time you open Clip It.")
                                .font(.footnote).foregroundStyle(.secondary)
                            Button("Open Settings") {
                                if let url = URL(string: UIApplication.openSettingsURLString) {
                                    UIApplication.shared.open(url)
                                }
                            }
                            .font(.footnote)
                        }
                        .padding(.vertical, 2)
                    }
                    VStack(alignment: .leading, spacing: 6) {
                        Text("Send in one tap").bold()
                        Text("Add \u{201C}Send Clipboard\u{201D} to the Action Button or Control Center (iOS 18+), or say \u{201C}Send clipboard with Clip It\u{201D} to Siri. In Shortcuts, Get Clipboard followed by Clip It's Send Text sends without opening the app.")
                            .font(.footnote).foregroundStyle(.secondary)
                    }
                    .padding(.vertical, 2)
                }

                Section("Activity") {
                    if engine.clips.isEmpty {
                        Text("Clips you send and receive show up here.").font(.footnote).foregroundStyle(.secondary)
                    }
                    ForEach(engine.clips) { ClipRow(item: $0) }
                }
            }
            .navigationTitle("Clip It")
            .onChange(of: engine.notice) { notice in
                if let notice { show(notice.text) }
            }
            .safeAreaInset(edge: .bottom) {
                if let toast {
                    Text(toast)
                        .padding(.horizontal, 16).padding(.vertical, 10)
                        .background(.thinMaterial, in: Capsule())
                        .padding(.bottom, 8)
                        .transition(.opacity)
                }
            }
        }
    }

    private func show(_ message: String) {
        withAnimation { toast = message }
        DispatchQueue.main.asyncAfter(deadline: .now() + 2) {
            withAnimation { if toast == message { toast = nil } }
        }
    }
}
