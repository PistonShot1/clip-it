import CryptoKit
import Foundation
import Network
import UIKit

enum ConnStatus {
    case handshaking, needsApproval, waitingForPeer, ready

    var label: String {
        switch self {
        case .handshaking: return "Connecting…"
        case .needsApproval: return "Confirm code"
        case .waitingForPeer: return "Waiting for other device"
        case .ready: return "Connected"
        }
    }
}

struct UiConn: Identifiable {
    let id: UUID
    let addr: String
    let peerId: String?
    let name: String?
    let platform: String?
    let status: ConnStatus
    let code: String?
}

struct DiscoveredPeer: Identifiable {
    let id: String // Bonjour service name
    let peerId: String
    let name: String
    let platform: String
    let endpoint: NWEndpoint
}

struct Notice: Equatable {
    let id = UUID()
    let text: String
}

struct HistoryItem: Identifiable {
    var id = UUID()
    let direction: String // "in" | "out" | "info"
    let text: String
    let device: String
    let date: Date
}

/// LAN sync engine: a WebSocket listener advertised over Bonjour, a Bonjour browser,
/// outgoing WebSocket connections, pairing and encrypted clip exchange.
///
/// Everything runs on the main queue (traffic is tiny), so no locking is needed.
/// iOS suspends the app in the background, so the app calls `start()` when it
/// becomes active and `enterBackground()` when it leaves the screen. Sync keeps
/// going for the short time iOS allows, then stops until the app is active again.
final class SyncEngine: ObservableObject {
    /// One engine per process: shared by the UI and the App Intents.
    static let shared = SyncEngine()

    @Published private(set) var connections: [UiConn] = []
    @Published private(set) var discovered: [DiscoveredPeer] = []
    @Published private(set) var trusted: [TrustedPeer] = []
    /// Clips sent and received, newest first (stored in SQLite).
    @Published private(set) var history: [HistoryItem] = []
    /// Connection log, newest first, kept for a day across launches.
    @Published private(set) var events: [HistoryItem] = []
    /// Known devices the user disconnected; they stay disconnected until `connect`.
    @Published private(set) var paused: Set<String> = []
    @Published private(set) var running = false
    /// Clips older than this many days are deleted.
    @Published private(set) var retentionDays = Retention.defaultDays
    /// Short status for the toast (e.g. "Sent to 1 device").
    @Published private(set) var notice: Notice?

    let store = Store()
    private let clipDB = ClipDB()

    private final class Conn {
        let uid = UUID()
        let nw: NWConnection
        let initiator: Bool
        var peerId: String?
        var peerName: String?
        var peerPlatform: String?
        var peerPub: String?
        var key: SymmetricKey?
        var code: String?
        var localTrust = false
        var remoteAccept = false

        init(nw: NWConnection, initiator: Bool) {
            self.nw = nw
            self.initiator = initiator
        }

        var status: ConnStatus {
            if peerId == nil { return .handshaking }
            if !localTrust { return .needsApproval }
            if !remoteAccept { return .waitingForPeer }
            return .ready
        }
    }

    private var listener: NWListener?
    private var browser: NWBrowser?
    private var retryTimer: Timer?
    private var conns: [ObjectIdentifier: Conn] = [:]
    private var pending: [ObjectIdentifier: NWConnection] = [:] // keeps not-yet-ready connections alive
    private var connecting: Set<String> = []
    private var seenClips: [String] = []
    private var pendingSend: (text: String, source: String, completion: (Int) -> Void, timer: Timer)?
    /// Background time iOS gave us after the app left the screen.
    private var backgroundTask: UIBackgroundTaskIdentifier = .invalid

    private init() {
        trusted = store.trusted
        events = store.events()
        paused = store.paused
        history = clipDB.all()
        retentionDays = store.retentionDays
        pruneOldClips()
    }

    // MARK: - Clip retention

    func setRetentionDays(_ days: Int) {
        store.retentionDays = days
        retentionDays = store.retentionDays
        pruneOldClips()
    }

    /// Deletes clips older than the retention setting, on disk and in memory.
    func pruneOldClips() {
        let cutoff = Retention.cutoff(days: retentionDays)
        clipDB.deleteOlder(than: cutoff)
        if history.contains(where: { $0.date < cutoff }) {
            history.removeAll { $0.date < cutoff }
        }
    }

    func deleteClip(_ id: UUID) {
        clipDB.delete(id: id)
        history.removeAll { $0.id == id }
    }

    func clearHistory() {
        clipDB.deleteAll()
        history.removeAll()
    }

    // MARK: - Lifecycle

    func start() {
        pruneOldClips() // runs each time the app comes to the foreground
        // Back on screen within the grace period: the connections are still open.
        endBackgroundTask()
        guard listener == nil else { return }
        do {
            let l = try NWListener(using: Self.wsParameters(), on: NWEndpoint.Port(rawValue: ClipItConfig.port)!)
            var txt = NWTXTRecord()
            txt["id"] = store.id
            txt["name"] = store.name
            txt["platform"] = ClipItConfig.platform
            let instance = "\(store.name.replacingOccurrences(of: ".", with: "-"))-\(store.id.prefix(8))"
            l.service = NWListener.Service(name: instance, type: ClipItConfig.serviceType, domain: nil, txtRecord: txt)
            l.newConnectionHandler = { [weak self] nw in self?.attach(nw, initiator: false, peerIdHint: nil) }
            l.stateUpdateHandler = { [weak self] state in
                if case let .failed(error) = state {
                    self?.log("info", "Listener failed: \(error.localizedDescription)", "this device")
                }
            }
            l.start(queue: .main)
            listener = l
        } catch {
            log("info", "Could not start listener: \(error.localizedDescription)", "this device")
        }

        let b = NWBrowser(for: .bonjourWithTXTRecord(type: ClipItConfig.serviceType, domain: nil), using: NWParameters())
        b.browseResultsChangedHandler = { [weak self] results, _ in self?.updateDiscovered(results) }
        b.start(queue: .main)
        browser = b

        retryTimer = Timer.scheduledTimer(withTimeInterval: 5, repeats: true) { [weak self] _ in
            self?.retryConnects()
        }
        running = true
        refresh()
    }

    func stop() {
        finishPendingSend(sent: 0)
        retryTimer?.invalidate(); retryTimer = nil
        browser?.cancel(); browser = nil
        listener?.cancel(); listener = nil
        conns.values.forEach { $0.nw.cancel() }
        conns.removeAll()
        pending.values.forEach { $0.cancel() }
        pending.removeAll()
        connecting.removeAll()
        discovered = []
        running = false
        refresh()
        endBackgroundTask()
    }

    /// The app left the screen. Keeps syncing (clips from other devices still land
    /// on the clipboard) for the extra time iOS grants, usually about 30 seconds,
    /// so switching to another app and back doesn't drop the connection. When the
    /// time runs out, sync stops and resumes when the app is active again.
    func enterBackground() {
        guard running else { return }
        guard backgroundTask == .invalid else { return }
        backgroundTask = UIApplication.shared.beginBackgroundTask(withName: "ClipItSync") { [weak self] in
            self?.stop()
        }
        if backgroundTask == .invalid { stop() } // iOS gave us no time
    }

    private func endBackgroundTask() {
        guard backgroundTask != .invalid else { return }
        let task = backgroundTask
        backgroundTask = .invalid
        UIApplication.shared.endBackgroundTask(task)
    }

    private static func wsParameters() -> NWParameters {
        let params = NWParameters.tcp
        let ws = NWProtocolWebSocket.Options()
        ws.autoReplyPing = true
        params.defaultProtocolStack.applicationProtocols.insert(ws, at: 0)
        params.allowLocalEndpointReuse = true
        params.includePeerToPeer = false
        return params
    }

    // MARK: - Discovery

    private func updateDiscovered(_ results: Set<NWBrowser.Result>) {
        var list: [DiscoveredPeer] = []
        for r in results {
            guard case let .service(name, _, _, _) = r.endpoint,
                  case let .bonjour(txt) = r.metadata,
                  let peerId = txt["id"], peerId != store.id else { continue }
            list.append(DiscoveredPeer(id: name, peerId: peerId, name: txt["name"] ?? name, platform: txt["platform"] ?? "?", endpoint: r.endpoint))
        }
        discovered = list.sorted { $0.name < $1.name }
        retryConnects()
    }

    /// Dials known devices the user hasn't disconnected. Unknown ones wait for Pair.
    private func retryConnects() {
        let known = Set(store.trusted.map(\.id))
        for d in discovered where known.contains(d.peerId) && !paused.contains(d.peerId) {
            dial(d)
        }
    }

    private func dial(_ d: DiscoveredPeer) {
        let alreadyConnected = conns.values.contains { $0.peerId == d.peerId }
        if alreadyConnected || connecting.contains(d.peerId) { return }
        connecting.insert(d.peerId)
        attach(NWConnection(to: d.endpoint, using: Self.wsParameters()), initiator: true, peerIdHint: d.peerId)
    }

    // MARK: - Connections

    private func attach(_ nw: NWConnection, initiator: Bool, peerIdHint: String?) {
        let key = ObjectIdentifier(nw)
        pending[key] = nw
        nw.stateUpdateHandler = { [weak self, weak nw] state in
            guard let self, let nw else { return }
            switch state {
            case .ready:
                self.pending.removeValue(forKey: key)
                if let hint = peerIdHint { self.connecting.remove(hint) }
                let conn = Conn(nw: nw, initiator: initiator)
                self.conns[key] = conn
                self.send(.hello(id: self.store.id, name: self.store.name, platform: ClipItConfig.platform, pub: self.store.publicB64), on: conn)
                self.receive(nw)
                self.refresh()
            case .failed, .cancelled:
                self.pending.removeValue(forKey: key)
                if let hint = peerIdHint { self.connecting.remove(hint) }
                if let lost = self.conns.removeValue(forKey: key) {
                    self.peerLost(lost)
                    self.refresh()
                }
            case .waiting:
                // e.g. connection refused: give up now, the retry timer will try again
                nw.cancel()
            default:
                break
            }
        }
        nw.start(queue: .main)
    }

    private func receive(_ nw: NWConnection) {
        nw.receiveMessage { [weak self, weak nw] data, context, _, error in
            guard let self, let nw else { return }
            let meta = context?.protocolMetadata(definition: NWProtocolWebSocket.definition) as? NWProtocolWebSocket.Metadata
            if meta?.opcode == .close || error != nil {
                nw.cancel()
                return
            }
            if meta?.opcode == .text, let data, let msg = Msg.parse(data) {
                self.handle(msg, from: ObjectIdentifier(nw))
            }
            if self.conns[ObjectIdentifier(nw)] != nil { self.receive(nw) }
        }
    }

    private func send(_ msg: Msg, on conn: Conn) {
        let meta = NWProtocolWebSocket.Metadata(opcode: .text)
        let context = NWConnection.ContentContext(identifier: "clipit", metadata: [meta])
        conn.nw.send(content: msg.json(), contentContext: context, isComplete: true, completion: .contentProcessed { _ in })
    }

    /// A ready connection dropped without us closing it: log it, and tell the user
    /// if the device hasn't come back after a few seconds (Wi-Fi blips do).
    private func peerLost(_ c: Conn) {
        guard c.status == .ready, let id = c.peerId, running else { return }
        let name = c.peerName ?? "?"
        log("info", "Disconnected", name)
        DispatchQueue.main.asyncAfter(deadline: .now() + 10) { [weak self] in
            guard let self, self.running, !self.paused.contains(id),
                  self.store.trusted.contains(where: { $0.id == id }),
                  !self.conns.values.contains(where: { $0.peerId == id && $0.status == .ready }) else { return }
            self.announce("\(name) disconnected")
        }
    }

    private func close(_ key: ObjectIdentifier) {
        if let c = conns.removeValue(forKey: key) { c.nw.cancel() }
    }

    // MARK: - Protocol

    private func handle(_ msg: Msg, from key: ObjectIdentifier) {
        guard let conn = conns[key] else { return }
        switch msg {
        case let .hello(id, name, platform, pub):
            guard id != store.id,
                  let sessionKey = try? Crypto.deriveKey(myPrivate: store.privateKey, myId: store.id, peerId: id, peerPubB64: pub)
            else { close(key); refresh(); return }

            // Duplicate-connection rule: keep the connection dialed by the smaller id.
            let dupes = conns.filter { $0.key != key && $0.value.peerId == id }
            if !dupes.isEmpty {
                let keepMine = store.id < id
                if conn.initiator != keepMine {
                    close(key); refresh(); return
                }
                dupes.keys.forEach { close($0) }
            }

            conn.peerId = id
            conn.peerName = name
            conn.peerPlatform = platform
            conn.peerPub = pub
            conn.key = sessionKey
            conn.code = Crypto.pairingCode(myId: store.id, myPubB64: store.publicB64, peerId: id, peerPubB64: pub)
            conn.localTrust = store.isTrusted(id: id, pub: pub)
            if conn.localTrust && paused.contains(id) {
                // The user disconnected this device; it keeps dialing us, so turn it away.
                close(key); refresh(); return
            }
            if conn.localTrust {
                send(.pairAccept, on: conn)
            } else {
                log("info", "Pairing request — compare the code and accept", name)
            }

        case .pairAccept:
            conn.remoteAccept = true
            if conn.localTrust { log("info", "Connected", conn.peerName ?? "?") }

        case .pairReject:
            close(key)

        case let .clip(nonce, ct):
            guard conn.localTrust, let k = conn.key,
                  let plain = try? Crypto.open(key: k, nonceB64: nonce, ctB64: ct),
                  let payload = try? JSONDecoder().decode(ClipPayload.self, from: plain),
                  !seenClips.contains(payload.id) else { return }
            remember(payload.id)
            UIPasteboard.general.string = payload.text
            let text = payload.text
            Task { @MainActor in ClipboardSender.shared.noteReceived(text) }
            log("in", payload.text, conn.peerName ?? "?")
            Analytics.clipReceived()
        }
        refresh()
    }

    // MARK: - Actions

    /// Encrypts and sends `text` to every ready peer; returns how many it went to.
    @discardableResult
    func broadcast(_ text: String, source: String = "app") -> Int {
        guard !text.isEmpty else { return 0 }
        let payload = ClipPayload(id: UUID().uuidString.lowercased(), text: text, ts: Int64(Date().timeIntervalSince1970 * 1000))
        guard let plain = try? JSONEncoder().encode(payload) else { return 0 }
        remember(payload.id)
        let targets = conns.values.filter { $0.status == .ready }
        for c in targets {
            guard let k = c.key, let sealed = try? Crypto.seal(key: k, plaintext: plain) else { continue }
            send(.clip(nonce: sealed.0, ct: sealed.1), on: c)
        }
        if !targets.isEmpty {
            log("out", text, targets.compactMap(\.peerName).joined(separator: ", "))
            Analytics.clipSent(source: source, peerCount: targets.count)
        }
        refresh()
        return targets.count
    }

    /// Sends `text` as soon as a paired device is connected, waiting up to `timeout`
    /// (right after the app opens, connections take a moment). Calls `completion`
    /// once, with the number of devices it went to (0 = none connected in time).
    func sendWhenReady(_ text: String, source: String = "app", timeout: TimeInterval = 10, completion: @escaping (Int) -> Void) {
        if readyCount > 0 { return completion(broadcast(text, source: source)) }
        if store.trusted.isEmpty { return completion(0) }
        if !running { start() }
        finishPendingSend(sent: 0) // a newer clip replaces one still waiting
        let timer = Timer.scheduledTimer(withTimeInterval: timeout, repeats: false) { [weak self] _ in
            self?.finishPendingSend(sent: 0)
        }
        pendingSend = (text, source, completion, timer)
    }

    /// For App Intents running while the app is in the background: connects,
    /// sends, and stops again if the app isn't on screen.
    @MainActor
    func sendInBackground(_ text: String, source: String = "shortcut", timeout: TimeInterval = 12) async -> Int {
        let sent = await withCheckedContinuation { cont in
            sendWhenReady(text, source: source, timeout: timeout) { cont.resume(returning: $0) }
        }
        if UIApplication.shared.applicationState == .background {
            try? await Task.sleep(nanoseconds: 500_000_000) // let the frame go out
            // Leave the engine running if the app is in its background grace period.
            if UIApplication.shared.applicationState == .background, backgroundTask == .invalid { stop() }
        }
        return sent
    }

    static func resultMessage(_ sent: Int) -> String {
        sent > 0 ? "Sent to \(sent) device\(sent == 1 ? "" : "s")" : "No paired device connected"
    }

    func announce(_ text: String) {
        notice = Notice(text: text)
    }

    private func finishPendingSend(sent: Int) {
        guard let p = pendingSend else { return }
        pendingSend = nil
        p.timer.invalidate()
        p.completion(sent)
    }

    private func flushPendingSendIfReady() {
        guard let p = pendingSend, readyCount > 0 else { return }
        pendingSend = nil
        p.timer.invalidate()
        p.completion(broadcast(p.text, source: p.source))
    }

    func accept(_ uid: UUID) {
        guard let conn = conns.values.first(where: { $0.uid == uid }),
              let id = conn.peerId, let pub = conn.peerPub else { return }
        store.addTrusted(TrustedPeer(id: id, name: conn.peerName ?? "?", platform: conn.peerPlatform ?? "?", pub: pub))
        Analytics.pairSuccess(peerPlatform: conn.peerPlatform ?? "unknown")
        conn.localTrust = true
        send(.pairAccept, on: conn)
        if conn.remoteAccept { log("info", "Paired and connected", conn.peerName ?? "?") }
        refresh()
    }

    func reject(_ uid: UUID) {
        guard let entry = conns.first(where: { $0.value.uid == uid }) else { return }
        let key = entry.key
        send(.pairReject, on: entry.value)
        Analytics.pairRejected()
        // let the reject frame go out before closing
        DispatchQueue.main.asyncAfter(deadline: .now() + 0.2) { [weak self] in
            self?.close(key)
            self?.refresh()
        }
    }

    /// Pair with an unknown device found on the network.
    func pair(_ peerId: String) {
        guard let d = discovered.first(where: { $0.peerId == peerId }) else { return }
        dial(d)
    }

    /// Reconnect a known device the user disconnected.
    func connect(_ peerId: String) {
        setPaused(peerId, false)
        retryConnects()
        refresh()
    }

    /// Close the connection to a known device and keep it closed until `connect`.
    func disconnect(_ peerId: String) {
        setPaused(peerId, true)
        let keys = conns.filter { $0.value.peerId == peerId }
        if let ready = keys.values.first(where: { $0.status == .ready }) {
            log("info", "Disconnected by you", ready.peerName ?? "?")
        }
        keys.keys.forEach { close($0) }
        refresh()
    }

    private func setPaused(_ id: String, _ value: Bool) {
        if value { paused.insert(id) } else { paused.remove(id) }
        store.setPaused(id, value)
    }

    func forget(_ peerId: String) {
        if let name = store.trusted.first(where: { $0.id == peerId })?.name {
            log("info", "Forgotten", name)
        }
        setPaused(peerId, false)
        store.removeTrusted(id: peerId)
        Analytics.deviceForgotten()
        conns.filter { $0.value.peerId == peerId }.keys.forEach { close($0) }
        refresh()
    }

    var readyCount: Int { conns.values.filter { $0.status == .ready }.count }

    // MARK: - State

    private func remember(_ clipId: String) {
        seenClips.append(clipId)
        if seenClips.count > 200 { seenClips.removeFirst(seenClips.count - 200) }
    }

    private func log(_ direction: String, _ text: String, _ device: String) {
        let preview = text.count > 200 ? String(text.prefix(200)) + "…" : text
        let now = Date()
        let item = HistoryItem(direction: direction, text: preview, device: device, date: now)
        if direction == "info" {
            // Connection log: persisted, kept for a day, capped so a flapping link can't grow it forever.
            events = Array(([item] + events).filter { now.timeIntervalSince($0.date) < Store.eventTTL }.prefix(100))
            store.saveEvents(events)
        } else {
            // Clips keep their full text: the history is searchable and copyable.
            let clip = HistoryItem(direction: direction, text: text, device: device, date: now)
            history = Array(([clip] + history).prefix(ClipDB.maxClips))
            clipDB.insert(clip)
        }
    }

    private func refresh() {
        connections = conns.values
            .map { c in
                UiConn(
                    id: c.uid,
                    addr: c.nw.endpoint.debugDescription,
                    peerId: c.peerId,
                    name: c.peerName,
                    platform: c.peerPlatform,
                    status: c.status,
                    code: c.localTrust ? nil : c.code
                )
            }
            .sorted { ($0.name ?? "") < ($1.name ?? "") }
        trusted = store.trusted
        flushPendingSendIfReady()
    }
}
