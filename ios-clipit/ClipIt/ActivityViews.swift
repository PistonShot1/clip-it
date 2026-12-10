import SwiftUI

extension SyncEngine {
    /// Copied text sent or received, newest first.
    var clips: [HistoryItem] { history.filter { $0.direction != "info" } }
    /// Connection and pairing events, newest first.
    var connectionEvents: [HistoryItem] { history.filter { $0.direction == "info" } }
    var pendingApprovals: Int { connections.filter { $0.status == .needsApproval }.count }
}

struct ClipRow: View {
    let item: HistoryItem

    var body: some View {
        let incoming = item.direction == "in"
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 6) {
                Image(systemName: incoming ? "arrow.down" : "arrow.up")
                    .font(.caption2.weight(.bold))
                    .foregroundStyle(incoming ? Color.green : Color.accentColor)
                    .frame(width: 20, height: 20)
                    .background((incoming ? Color.green : Color.accentColor).opacity(0.15),
                                in: RoundedRectangle(cornerRadius: 6))
                Text(incoming ? "From " : "To ").foregroundColor(.secondary)
                    + Text(item.device).bold()
                Spacer()
                Text(item.date.formatted(date: .omitted, time: .shortened))
                    .foregroundStyle(.secondary).monospacedDigit()
            }
            .font(.caption)
            Text(item.text)
                .font(.system(.footnote, design: .monospaced))
                .lineLimit(6)
                .textSelection(.enabled)
        }
        .padding(.vertical, 2)
    }
}

/// Second tab: everything about devices and connections, kept out of the clip list.
struct DevicesView: View {
    @EnvironmentObject private var engine: SyncEngine

    var body: some View {
        NavigationStack {
            List {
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

                Section("Connection log") {
                    if engine.connectionEvents.isEmpty {
                        Text("No connection events yet.").font(.footnote).foregroundStyle(.secondary)
                    }
                    ForEach(engine.connectionEvents) { h in
                        HStack(alignment: .firstTextBaseline) {
                            Text(h.text).font(.subheadline)
                            Spacer()
                            Text("\(h.device) · \(h.date.formatted(date: .omitted, time: .shortened))")
                                .font(.caption).foregroundStyle(.secondary)
                        }
                    }
                }
            }
            .navigationTitle("Devices")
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
