import SwiftUI

extension SyncEngine {
    /// Copied text sent or received, newest first.
    var clips: [HistoryItem] { history }
    /// Connection and pairing events from the last day, newest first.
    var connectionEvents: [HistoryItem] {
        let now = Date()
        return events.filter { now.timeIntervalSince($0.date) < Store.eventTTL }
    }
    /// Connections waiting for the person to compare codes.
    var approvalIDs: [UUID] { connections.filter { $0.status == .needsApproval }.map(\.id) }
    var pendingApprovals: Int { approvalIDs.count }

    fileprivate var pairedRows: [DeviceRow] {
        trusted.map { t in
            DeviceRow(id: t.id, name: t.name, platform: t.platform,
                      conn: connections.first { $0.peerId == t.id },
                      online: discovered.contains { $0.peerId == t.id },
                      paused: paused.contains(t.id))
        }
    }

    /// Devices on the network that aren't paired, plus any that dialed us to pair.
    fileprivate var otherRows: [DeviceRow] {
        let known = Set(trusted.map(\.id))
        var rows: [DeviceRow] = []
        var seen = Set<String>()
        for d in discovered where !known.contains(d.peerId) && !seen.contains(d.peerId) {
            seen.insert(d.peerId)
            rows.append(DeviceRow(id: d.peerId, name: d.name, platform: d.platform,
                                  conn: connections.first { $0.peerId == d.peerId }, online: true, paused: false))
        }
        for c in connections {
            guard let pid = c.peerId, !known.contains(pid), !seen.contains(pid) else { continue }
            seen.insert(pid)
            rows.append(DeviceRow(id: pid, name: c.name ?? c.addr, platform: c.platform ?? "", conn: c, online: false, paused: false))
        }
        return rows
    }
}

/// How a device's platform is shown.
struct Platform {
    let symbol: String
    let name: String

    init(_ raw: String) {
        switch raw.lowercased() {
        case "ios": (symbol, name) = ("iphone", "iPhone or iPad")
        case "android": (symbol, name) = ("smartphone", "Android")
        case "macos", "mac": (symbol, name) = ("laptopcomputer", "Mac")
        case "windows": (symbol, name) = ("desktopcomputer", "Windows")
        case "linux": (symbol, name) = ("desktopcomputer", "Linux")
        case "desktop": (symbol, name) = ("desktopcomputer", "Computer")
        default: (symbol, name) = ("questionmark", "Unknown device")
        }
    }
}

/// One row in the Devices tab: a paired device or another one on the network.
private struct DeviceRow: Identifiable {
    let id: String
    let name: String
    let platform: String
    let conn: UiConn?
    let online: Bool
    let paused: Bool

    enum State { case connected, connecting, disconnected, offline }

    var state: State {
        if conn?.status == .ready { return .connected }
        if paused { return .disconnected }
        if conn != nil || online { return .connecting }
        return .offline
    }

    var status: String {
        switch state {
        case .connected: return "Connected"
        case .connecting: return conn?.status == .waitingForPeer ? "Waiting for the other device" : "Connecting…"
        case .disconnected: return "Disconnected"
        case .offline: return "Not on this Wi-Fi"
        }
    }
}

/// Second tab: paired devices, other devices on the network, and the connection log.
struct DevicesView: View {
    @EnvironmentObject private var engine: SyncEngine
    let openSettings: () -> Void
    let openPairing: (UUID) -> Void

    var body: some View {
        NavigationStack {
            List {
                Section {
                    let paired = engine.pairedRows
                    if paired.isEmpty {
                        Text("Devices you pair with show up here and reconnect on their own.")
                            .font(.subheadline).foregroundStyle(Theme.secondary)
                    }
                    ForEach(paired) { row in
                        NavigationLink { DeviceDetailView(id: row.id) } label: {
                            DeviceLabel(name: row.name, detail: row.status, platform: row.platform)
                        }
                    }
                } header: { Text("Paired Devices").textCase(nil) }
                .listRowBackground(Theme.card)

                Section {
                    ForEach(engine.otherRows) { row in
                        HStack {
                            DeviceLabel(name: row.name, detail: Platform(row.platform).name, platform: row.platform)
                            Spacer()
                            if let c = row.conn {
                                if c.status == .needsApproval {
                                    Button("Compare Codes") { openPairing(c.id) }.primaryButton()
                                } else {
                                    Text(c.status.label).font(.footnote).foregroundStyle(Theme.secondary)
                                }
                            } else {
                                Button("Pair") { engine.pair(row.id) }
                                    .primaryButton()
                                    .accessibilityLabel("Pair \(row.name)")
                            }
                        }
                    }
                } header: { Text("Other Devices").textCase(nil) } footer: {
                    Text(engine.running ? "Looking for devices on this Wi-Fi. Open Clipward on another device to pair it." : "Paused")
                }
                .listRowBackground(Theme.card)

                Section {
                    NavigationLink("Connection Log") { ConnectionLogView() }
                }
                .listRowBackground(Theme.card)
            }
            .toolbar {
                ToolbarItem(placement: .primaryAction) { SettingsButton(action: openSettings) }
            }
            .screenBackground()
            .navigationTitle("Devices")
        }
    }
}

private struct DeviceLabel: View {
    let name: String
    let detail: String
    let platform: String

    var body: some View {
        HStack(spacing: 12) {
            Image(systemName: Platform(platform).symbol)
                .font(.title3)
                .foregroundStyle(Theme.accent)
                .frame(minWidth: 32)
                .accessibilityHidden(true)
            VStack(alignment: .leading, spacing: 2) {
                Text(name).lineLimit(2)
                Text(detail).font(.footnote).foregroundStyle(Theme.secondary)
            }
        }
        .padding(.vertical, 2)
        .accessibilityElement(children: .combine)
    }
}

/// A paired device: its status, and disconnecting or forgetting it.
private struct DeviceDetailView: View {
    @EnvironmentObject private var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    @State private var confirmingForget = false
    let id: String

    var body: some View {
        List {
            // Empty for the moment between forgetting the device and leaving this page.
            if let row = engine.pairedRows.first(where: { $0.id == id }) {
                Section {
                    LabeledContent("Status", value: row.status)
                    LabeledContent("Type", value: Platform(row.platform).name)
                }
                .listRowBackground(Theme.card)

                Section {
                    switch row.state {
                    case .connected, .connecting: Button("Disconnect") { engine.disconnect(id) }
                    case .disconnected: Button("Connect") { engine.connect(id) }
                    case .offline: EmptyView()
                    }
                    Button("Forget This Device", role: .destructive) { confirmingForget = true }
                        .foregroundStyle(Theme.danger)
                        .confirmationDialog("Forget \(row.name)?", isPresented: $confirmingForget, titleVisibility: .visible) {
                            Button("Forget", role: .destructive) { engine.forget(id); dismiss() }
                        } message: {
                            Text("You'll need to compare codes to pair it again.")
                        }
                } footer: {
                    if row.state == .disconnected {
                        Text("It stays disconnected until you connect it again.")
                    }
                }
                .listRowBackground(Theme.card)
                .navigationTitle(row.name)
            }
        }
        .screenBackground()
        .navigationBarTitleDisplayMode(.inline)
    }
}

/// Compare the code on both devices, then pair or cancel.
struct PairingSheet: View {
    @EnvironmentObject private var engine: SyncEngine
    @Environment(\.dismiss) private var dismiss
    let connection: UUID

    var body: some View {
        // Closes by itself (see ContentView) when the other device cancels.
        let conn = engine.connections.first { $0.id == connection }
        let name = conn?.name ?? "the other device"
        let code = conn?.code ?? ""
        ScrollView {
            VStack(spacing: 20) {
                Image(systemName: Platform(conn?.platform ?? "").symbol)
                    .font(.largeTitle).foregroundStyle(Theme.accent)
                    .accessibilityHidden(true)
                Text("Pair with \(name)?").font(.title2.bold())
                Text("Check that \(name) shows the same code.")
                    .foregroundStyle(Theme.secondary)
                Text("\(String(code.prefix(3))) \(String(code.suffix(3)))")
                    .font(.system(.largeTitle, design: .monospaced).weight(.semibold))
                    .minimumScaleFactor(0.5).lineLimit(1)
                    // Read digit by digit.
                    .accessibilityLabel(code.map(String.init).joined(separator: " "))
                VStack(spacing: 8) {
                    Button { engine.accept(connection); dismiss() } label: { Text("Pair").frame(maxWidth: .infinity) }
                        .primaryButton()
                    Button { engine.reject(connection); dismiss() } label: { Text("Cancel").frame(maxWidth: .infinity) }
                        .buttonStyle(.bordered).buttonBorderShape(.capsule)
                }
                .controlSize(.large)
            }
            .multilineTextAlignment(.center)
            .padding(24)
            .padding(.top, 8)
        }
        .background(Theme.background)
        .presentationDetents([.medium, .large])
        // Pairing is a security choice, so it takes a tap on one of the buttons.
        .interactiveDismissDisabled()
        .tint(Theme.accent)
    }
}

/// Connections and pairings from the last day, newest first.
private struct ConnectionLogView: View {
    @EnvironmentObject private var engine: SyncEngine

    var body: some View {
        List {
            let events = engine.connectionEvents
            Section {
                if events.isEmpty {
                    Text("No events yet.").font(.subheadline).foregroundStyle(Theme.secondary)
                }
                ForEach(events) { e in
                    HStack(alignment: .firstTextBaseline) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(e.text).foregroundStyle(color(for: e.text))
                            Text(e.device).font(.footnote).foregroundStyle(Theme.secondary)
                        }
                        Spacer()
                        Text(e.date.formatted(date: .omitted, time: .standard))
                            .font(.footnote).monospacedDigit().foregroundStyle(Theme.secondary)
                    }
                    .accessibilityElement(children: .combine)
                }
            } footer: {
                Text("Events from the last 24 hours.")
            }
            .listRowBackground(Theme.card)
        }
        .screenBackground()
        .navigationTitle("Connection Log")
        .navigationBarTitleDisplayMode(.inline)
    }

    private func color(for text: String) -> Color {
        if text.hasPrefix("Disconnected") || text.hasPrefix("Forgotten") { return Theme.danger }
        if text.contains("onnected") { return Theme.ok }
        if text.hasPrefix("Pairing") { return Theme.warn }
        return .primary
    }
}
