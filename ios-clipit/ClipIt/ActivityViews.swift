import SwiftUI

extension SyncEngine {
    /// Copied text sent or received, newest first.
    var clips: [HistoryItem] { history }
    /// Connection and pairing events from the last day, newest first.
    var connectionEvents: [HistoryItem] {
        let now = Date()
        return events.filter { now.timeIntervalSince($0.date) < Store.eventTTL }
    }
    var pendingApprovals: Int { connections.filter { $0.status == .needsApproval }.count }
}

struct ClipRow: View {
    let item: HistoryItem
    @State private var expanded = false

    private var isLong: Bool { item.text.count > 280 || item.text.filter { $0 == "\n" }.count >= 6 }

    var body: some View {
        let incoming = item.direction == "in"
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 6) {
                Image(systemName: incoming ? "arrow.down" : "arrow.up")
                    .font(.caption2.weight(.bold))
                    .foregroundStyle(incoming ? Theme.ok : Theme.aqua)
                    .frame(width: 20, height: 20)
                    .background((incoming ? Theme.ok : Theme.aqua).opacity(0.15),
                                in: RoundedRectangle(cornerRadius: 6))
                (Text(incoming ? "From " : "To ").foregroundColor(.secondary)
                    + Text(item.device).bold())
                    .lineLimit(1)
                Spacer()
                Text(item.date.formatted(date: .omitted, time: .shortened))
                    .foregroundStyle(.secondary).monospacedDigit()
                Button {
                    ClipboardSender.shared.copyLocally(item.text)
                } label: {
                    Image(systemName: "doc.on.doc").font(.footnote)
                        .frame(minWidth: 44, minHeight: 44)
                        .contentShape(Rectangle())
                }
                .buttonStyle(.borderless)
                // A 44 pt target without making the row taller.
                .padding(.vertical, -14)
                .padding(.trailing, -14)
                .accessibilityLabel("Copy")
            }
            .font(.caption)
            // Drag to select any part of the text.
            SelectableText(text: item.text, maxLines: expanded ? 0 : 6)
            if isLong {
                Button(expanded ? "Show less" : "Show more") { withAnimation { expanded.toggle() } }
                    .font(.caption)
                    .buttonStyle(.borderless)
            }
        }
        .padding(.vertical, 2)
        .swipeActions {
            Button("Delete", role: .destructive) { SyncEngine.shared.deleteClip(item.id) }
        }
    }
}

/// Read-only text that supports partial selection (SwiftUI's Text only copies the whole string).
struct SelectableText: UIViewRepresentable {
    let text: String
    var maxLines = 0
    /// Re-measures the text when the person changes the system text size.
    @Environment(\.dynamicTypeSize) private var dynamicTypeSize

    func makeUIView(context: Context) -> UITextView {
        let v = UITextView()
        v.isEditable = false
        v.isSelectable = true
        v.isScrollEnabled = false
        v.backgroundColor = .clear
        v.textContainerInset = .zero
        v.textContainer.lineFragmentPadding = 0
        v.font = UIFontMetrics(forTextStyle: .footnote)
            .scaledFont(for: .monospacedSystemFont(ofSize: 13, weight: .regular))
        v.adjustsFontForContentSizeCategory = true
        v.textColor = .label
        v.dataDetectorTypes = [.link]
        v.setContentCompressionResistancePriority(.defaultLow, for: .horizontal)
        return v
    }

    func updateUIView(_ v: UITextView, context: Context) {
        if v.text != text { v.text = text }
        v.textContainer.maximumNumberOfLines = maxLines
        v.textContainer.lineBreakMode = maxLines > 0 ? .byTruncatingTail : .byWordWrapping
    }

    func sizeThatFits(_ proposal: ProposedViewSize, uiView: UITextView, context: Context) -> CGSize? {
        let width = proposal.width ?? 320
        let size = uiView.sizeThatFits(CGSize(width: width, height: .greatestFiniteMagnitude))
        return CGSize(width: width, height: ceil(size.height))
    }
}

/// Aqua on near-black, the same palette as Android and desktop.
enum Theme {
    static let aqua = Color(red: 0x2E / 255, green: 0xE6 / 255, blue: 0xF0 / 255)
    static let background = Color(red: 0x05 / 255, green: 0x07 / 255, blue: 0x08 / 255)
    static let card = Color(red: 0x13 / 255, green: 0x1C / 255, blue: 0x1F / 255)
    static let ok = Color(red: 0x4A / 255, green: 0xDE / 255, blue: 0x80 / 255)
    static let warn = Color(red: 0xF0 / 255, green: 0xB4 / 255, blue: 0x55 / 255)
    static let danger = Color(red: 0xFF / 255, green: 0x6B / 255, blue: 0x6B / 255)
}

/// One row in the Devices tab: a known (paired) device or an unknown one on the network.
private struct DeviceRow: Identifiable {
    let id: String
    let name: String
    let platform: String
    let conn: UiConn?
    let online: Bool
    let paused: Bool

    enum Known { case connected, connecting, disconnected, offline }

    var known: Known {
        if conn?.status == .ready { return .connected }
        if paused { return .disconnected }
        if conn != nil || online { return .connecting }
        return .offline
    }
}

/// Second tab: known devices, unknown devices on the network, and the connection log.
struct DevicesView: View {
    @EnvironmentObject private var engine: SyncEngine
    @State private var forgetting: DeviceRow?
    /// iPad: devices and the connection log side by side.
    var wide = false

    private var knownRows: [DeviceRow] {
        engine.trusted.map { t in
            DeviceRow(id: t.id, name: t.name, platform: t.platform,
                      conn: engine.connections.first { $0.peerId == t.id },
                      online: engine.discovered.contains { $0.peerId == t.id },
                      paused: engine.paused.contains(t.id))
        }
    }

    /// Devices on the network that aren't paired, plus any that dialed us to pair.
    private var unknownRows: [DeviceRow] {
        let known = Set(engine.trusted.map(\.id))
        var rows: [DeviceRow] = []
        var seen = Set<String>()
        for d in engine.discovered where !known.contains(d.peerId) && !seen.contains(d.peerId) {
            seen.insert(d.peerId)
            rows.append(DeviceRow(id: d.peerId, name: d.name, platform: d.platform,
                                  conn: engine.connections.first { $0.peerId == d.peerId }, online: true, paused: false))
        }
        for c in engine.connections {
            guard let pid = c.peerId, !known.contains(pid), !seen.contains(pid) else { continue }
            seen.insert(pid)
            rows.append(DeviceRow(id: pid, name: c.name ?? c.addr, platform: c.platform ?? "", conn: c, online: false, paused: false))
        }
        return rows
    }

    var body: some View {
        NavigationStack {
            Group {
                if wide {
                    HStack(alignment: .top, spacing: 20) {
                        deviceList(withLog: false)
                        VStack(alignment: .leading, spacing: 8) {
                            Text("Connection log").font(.subheadline.weight(.semibold)).foregroundStyle(.secondary)
                            TerminalLog(events: engine.connectionEvents)
                            Spacer()
                        }
                        .padding(.top, 20)
                        .padding(.trailing, 20)
                        .frame(maxWidth: 440)
                    }
                    .frame(maxWidth: 1100)
                    .frame(maxWidth: .infinity)
                } else {
                    deviceList(withLog: true)
                }
            }
            .background(Theme.background)
            .navigationTitle("Devices")
            .confirmationDialog(
                "Forget \(forgetting?.name ?? "")?",
                isPresented: Binding(get: { forgetting != nil }, set: { if !$0 { forgetting = nil } }),
                titleVisibility: .visible,
                presenting: forgetting
            ) { row in
                Button("Forget", role: .destructive) { engine.forget(row.id) }
            } message: { _ in
                Text("It moves to Unknown devices. You'll need to compare codes to pair it again.")
            }
        }
    }

    private func deviceList(withLog: Bool) -> some View {
        List {
            Section {
                if knownRows.isEmpty {
                    Text("Devices you pair with show up here and reconnect on their own.")
                        .font(.footnote).foregroundStyle(.secondary)
                }
                ForEach(knownRows) { KnownRow(row: $0, onForget: { forgetting = $0 }) }
            } header: { Text("Known devices") }
            .listRowBackground(Theme.card)

            Section {
                if unknownRows.isEmpty {
                    Text(engine.running ? "Searching this Wi-Fi… Open Clip It on another device to pair it." : "Paused")
                        .font(.footnote).foregroundStyle(.secondary)
                }
                ForEach(unknownRows) { UnknownRow(row: $0) }
            } header: { Text("Unknown devices") }
            .listRowBackground(Theme.card)

            if withLog { Section {
                TerminalLog(events: engine.connectionEvents)
                    .listRowInsets(EdgeInsets())
                    .listRowBackground(Color.clear)
            } header: { Text("Connection log") } }
        }
        .scrollContentBackground(.hidden)
        .background(Theme.background)
    }
}

private struct PlatformBadge: View {
    let platform: String

    var body: some View {
        Image(systemName: symbol)
            .font(.system(size: 16, weight: .semibold))
            .foregroundStyle(Theme.aqua)
            .frame(width: 36, height: 36)
            .background(Theme.aqua.opacity(0.15), in: RoundedRectangle(cornerRadius: 10))
    }

    private var symbol: String {
        switch platform.lowercased() {
        case "ios": return "iphone"
        case "android": return "smartphone"
        case "macos", "mac": return "laptopcomputer"
        case "desktop", "windows", "linux": return "desktopcomputer"
        default: return "questionmark"
        }
    }
}

private struct KnownRow: View {
    @EnvironmentObject private var engine: SyncEngine
    let row: DeviceRow
    let onForget: (DeviceRow) -> Void

    var body: some View {
        HStack(spacing: 12) {
            PlatformBadge(platform: row.platform)
            VStack(alignment: .leading, spacing: 3) {
                Text(row.name).bold().lineLimit(1)
                HStack(spacing: 6) {
                    Circle().fill(dotColor).frame(width: 7, height: 7)
                    Text(label).font(.caption).foregroundStyle(.secondary)
                }
            }
            Spacer()
            switch row.known {
            case .connected, .connecting:
                Button("Disconnect") { engine.disconnect(row.id) }
                    .buttonStyle(.bordered).controlSize(.small)
            case .disconnected:
                Button("Connect") { engine.connect(row.id) }
                    .buttonStyle(.borderedProminent).foregroundStyle(Color.black).controlSize(.small)
            case .offline:
                EmptyView()
            }
        }
        .padding(.vertical, 4)
        .swipeActions {
            Button("Forget", role: .destructive) { onForget(row) }
        }
        .contextMenu {
            Button("Forget", role: .destructive) { onForget(row) }
        }
    }

    private var label: String {
        switch row.known {
        case .connected: return "Connected"
        case .connecting: return "Connecting…"
        case .disconnected: return "Disconnected"
        case .offline: return "Not on this Wi-Fi"
        }
    }

    private var dotColor: Color {
        switch row.known {
        case .connected: return Theme.ok
        case .connecting: return Theme.warn
        default: return .gray
        }
    }
}

private struct UnknownRow: View {
    @EnvironmentObject private var engine: SyncEngine
    let row: DeviceRow

    var body: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack(spacing: 12) {
                PlatformBadge(platform: row.platform)
                VStack(alignment: .leading, spacing: 3) {
                    Text(row.name).bold().lineLimit(1)
                    Text(row.platform).font(.caption).foregroundStyle(.secondary)
                }
                Spacer()
                if let c = row.conn {
                    if c.status != .needsApproval {
                        Text(c.status.label).font(.caption).foregroundStyle(.secondary)
                    }
                } else {
                    Button("Pair") { engine.pair(row.id) }
                        .buttonStyle(.borderedProminent).foregroundStyle(Color.black).controlSize(.small)
                }
            }
            if let c = row.conn, c.status == .needsApproval, let code = c.code {
                Text("Check the same code shows on \(row.name):")
                    .font(.footnote).foregroundStyle(.secondary)
                Text("\(String(code.prefix(3))) \(String(code.suffix(3)))")
                    .font(.system(size: 32, weight: .medium, design: .monospaced))
                    .frame(maxWidth: .infinity)
                HStack {
                    Button("Reject", role: .destructive) { engine.reject(c.id) }
                        .buttonStyle(.bordered)
                    Spacer()
                    Button("Accept") { engine.accept(c.id) }
                        .buttonStyle(.borderedProminent).foregroundStyle(Color.black)
                }
            }
        }
        .padding(.vertical, 4)
    }
}

/// The connection log as a small terminal. It grows to `lines` lines, then scrolls
/// (lazily) for the rest of the last day; long lines scroll sideways.
private struct TerminalLog: View {
    let events: [HistoryItem]
    var lines = 15

    private static let bg = Color(red: 0x0D / 255, green: 0x11 / 255, blue: 0x17 / 255)
    private static let border = Color(red: 0x30 / 255, green: 0x36 / 255, blue: 0x3D / 255)
    private static let dim = Color(red: 0x8B / 255, green: 0x94 / 255, blue: 0x9E / 255)
    private static let text = Color(red: 0xC9 / 255, green: 0xD1 / 255, blue: 0xD9 / 255)
    private static let green = Color(red: 0x3F / 255, green: 0xB9 / 255, blue: 0x50 / 255)
    private static let red = Color(red: 0xF8 / 255, green: 0x51 / 255, blue: 0x49 / 255)
    private static let yellow = Color(red: 0xD2 / 255, green: 0x99 / 255, blue: 0x22 / 255)
    private static let cyan = Color(red: 0x79 / 255, green: 0xC0 / 255, blue: 0xFF / 255)
    private static let lineHeight: CGFloat = 20

    var body: some View {
        VStack(spacing: 0) {
            HStack(spacing: 5) {
                ForEach([Self.red, Self.yellow, Self.green], id: \.self) { Circle().fill($0).frame(width: 9, height: 9) }
                Text("clipit — last 24h").padding(.leading, 6)
                Spacer()
                Text("\(events.count)")
            }
            .font(.system(size: 11, design: .monospaced))
            .foregroundStyle(Self.dim)
            .padding(.horizontal, 12).padding(.vertical, 8)
            Rectangle().fill(Self.border).frame(height: 1)
            ScrollView([.vertical, .horizontal]) {
                LazyVStack(alignment: .leading, spacing: 0) {
                    if events.isEmpty {
                        Text("$ waiting for devices…").foregroundStyle(Self.dim)
                            .frame(height: Self.lineHeight)
                    }
                    ForEach(events) { e in
                        (Text(e.date.formatted(.dateTime.hour(.twoDigits(amPM: .omitted)).minute(.twoDigits).second(.twoDigits)) + " ").foregroundColor(Self.dim)
                         + Text(e.device + " ").foregroundColor(Self.cyan)
                         + Text(e.text).foregroundColor(color(for: e.text)))
                            .lineLimit(1)
                            .fixedSize(horizontal: true, vertical: false)
                            .frame(height: Self.lineHeight, alignment: .leading)
                    }
                }
                .font(.system(size: 12, design: .monospaced))
                .padding(.horizontal, 12).padding(.vertical, 8)
            }
            .frame(height: Self.lineHeight * CGFloat(min(max(events.count, 1), lines)) + 16)
        }
        .background(Self.bg, in: RoundedRectangle(cornerRadius: 12))
        .overlay(RoundedRectangle(cornerRadius: 12).stroke(Self.border, lineWidth: 1))
    }

    private func color(for text: String) -> Color {
        if text.hasPrefix("Disconnected") || text.hasPrefix("Forgotten") { return Self.red }
        if text.contains("onnected") { return Self.green }
        if text.hasPrefix("Pairing") { return Self.yellow }
        return Self.text
    }
}
