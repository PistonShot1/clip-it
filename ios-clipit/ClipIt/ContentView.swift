import SwiftUI
import UIKit

struct ContentView: View {
    @EnvironmentObject private var engine: SyncEngine
    @State private var toast: String?

    var body: some View {
        NavigationStack {
            List {
                Section {
                    // PasteButton reads the clipboard without the "Allow Paste" prompt.
                    PasteButton(payloadType: String.self) { strings in
                        DispatchQueue.main.async {
                            guard let text = strings.first, !text.isEmpty else { return show("Clipboard is empty") }
                            let n = engine.broadcast(text)
                            show(n > 0 ? "Sent to \(n) device\(n == 1 ? "" : "s")" : "No paired device connected")
                        }
                    }
                    .labelStyle(.titleAndIcon)
                    .frame(maxWidth: .infinity, alignment: .center)
                } footer: {
                    Text("Tap Paste to send your clipboard. Clips from your other devices land on this clipboard while Clip It is open.")
                }

                Section("Connections") {
                    if engine.connections.isEmpty {
                        Text("No connections yet. Open Clip It on another device on the same Wi-Fi.")
                            .font(.footnote).foregroundStyle(.secondary)
                    }
                    ForEach(engine.connections) { c in
                        ConnectionRow(conn: c)
                    }
                }

                Section("Nearby (same Wi-Fi)") {
                    if engine.discovered.isEmpty {
                        Text(engine.running ? "Searching…" : "Paused").font(.footnote).foregroundStyle(.secondary)
                    }
                    ForEach(engine.discovered) { d in
                        VStack(alignment: .leading) {
                            Text(d.name).bold()
                            Text(d.platform).font(.caption).foregroundStyle(.secondary)
                        }
                    }
                }

                Section("Paired devices") {
                    if engine.trusted.isEmpty {
                        Text("None yet.").font(.footnote).foregroundStyle(.secondary)
                    }
                    ForEach(engine.trusted) { t in
                        VStack(alignment: .leading) {
                            Text(t.name).bold()
                            Text("\(t.platform) · \(String(t.id.prefix(8)))").font(.caption).foregroundStyle(.secondary)
                        }
                        .swipeActions {
                            Button("Forget", role: .destructive) { engine.forget(t.id) }
                        }
                    }
                }

                Section("Activity") {
                    if engine.history.isEmpty {
                        Text("Clips you send and receive show up here.").font(.footnote).foregroundStyle(.secondary)
                    }
                    ForEach(engine.history) { h in
                        VStack(alignment: .leading, spacing: 2) {
                            Text("\(arrow(h.direction)) \(h.device) · \(h.date.formatted(date: .omitted, time: .shortened))")
                                .font(.caption).foregroundStyle(.secondary)
                            Text(h.text)
                                .font(h.direction == "info" ? .body : .system(.footnote, design: .monospaced))
                                .lineLimit(4)
                        }
                    }
                }
            }
            .navigationTitle("Clip It")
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

    private func arrow(_ direction: String) -> String {
        switch direction {
        case "in": return "↓ from"
        case "out": return "↑ to"
        default: return "•"
        }
    }

    private func show(_ message: String) {
        withAnimation { toast = message }
        DispatchQueue.main.asyncAfter(deadline: .now() + 2) {
            withAnimation { if toast == message { toast = nil } }
        }
    }
}

private struct ConnectionRow: View {
    @EnvironmentObject private var engine: SyncEngine
    let conn: UiConn

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                VStack(alignment: .leading) {
                    Text(conn.name ?? "Connecting…").bold()
                    Text(conn.platform ?? "").font(.caption).foregroundStyle(.secondary)
                }
                Spacer()
                Text(conn.status.label)
                    .font(.caption)
                    .padding(.horizontal, 8).padding(.vertical, 3)
                    .overlay(Capsule().stroke(conn.status == .ready ? Color.green : Color.orange))
            }
            if conn.status == .needsApproval, let code = conn.code {
                Text("Make sure the same code shows on the other device:")
                    .font(.footnote).foregroundStyle(.secondary)
                Text("\(String(code.prefix(3))) \(String(code.suffix(3)))")
                    .font(.system(size: 32, weight: .medium, design: .monospaced))
                    .frame(maxWidth: .infinity)
                HStack {
                    Button("Reject", role: .destructive) { engine.reject(conn.id) }
                        .buttonStyle(.bordered)
                    Spacer()
                    Button("Accept") { engine.accept(conn.id) }
                        .buttonStyle(.borderedProminent)
                }
            }
        }
        .padding(.vertical, 4)
    }
}
