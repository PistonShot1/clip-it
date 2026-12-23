package co.quantyr.clipit.core

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.java_websocket.WebSocket
import org.java_websocket.client.WebSocketClient
import org.java_websocket.handshake.ClientHandshake
import org.java_websocket.handshake.ServerHandshake
import org.java_websocket.server.WebSocketServer
import java.net.InetSocketAddress
import java.net.URI
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

private const val TAG = "ClipIt"
private const val MAX_EVENTS = 100
private const val NOTICE_DELAY_MS = 10_000L

enum class ConnStatus(val label: String) {
    HANDSHAKING("Connecting…"),
    NEEDS_APPROVAL("Confirm code"),
    WAITING_FOR_PEER("Waiting for other device"),
    READY("Connected"),
}

data class UiConn(
    val key: Int,
    val addr: String,
    val peerId: String?,
    val name: String?,
    val platform: String?,
    val status: ConnStatus,
    val code: String?,
)

data class UiDiscovered(val id: String, val name: String, val platform: String, val host: String)

data class HistoryItem(
    val direction: String,
    val text: String,
    val device: String,
    val ts: Long,
    val id: String = UUID.randomUUID().toString(),
)

data class UiState(
    val myId: String = "",
    val myName: String = "",
    val running: Boolean = false,
    val connections: List<UiConn> = emptyList(),
    val discovered: List<UiDiscovered> = emptyList(),
    val trusted: List<TrustedPeer> = emptyList(),
    /** Known devices the user disconnected; they stay disconnected until "Connect". */
    val paused: Set<String> = emptySet(),
    /** Clips sent and received, newest first (stored in SQLite). */
    val history: List<HistoryItem> = emptyList(),
    /** Connection log, newest first, at most a day old. */
    val events: List<HistoryItem> = emptyList(),
    /** Clips older than this many days are deleted. */
    val retentionDays: Int = Retention.DEFAULT_DAYS,
)

/**
 * Process-wide sync engine. Owned by [co.quantyr.clipit.service.SyncService]
 * (a foreground service) so connections survive while the app is in the background.
 * The UI just observes [state].
 */
object SyncEngine {
    private class Conn(val socket: WebSocket, val initiator: Boolean, val addr: String) {
        var peerId: String? = null
        var peerName: String? = null
        var peerPlatform: String? = null
        var peerPub: String? = null
        var key: ByteArray? = null
        var code: String? = null
        var localTrust = false
        var remoteAccept = false

        val status: ConnStatus
            get() = when {
                peerId == null -> ConnStatus.HANDSHAKING
                !localTrust -> ConnStatus.NEEDS_APPROVAL
                !remoteAccept -> ConnStatus.WAITING_FOR_PEER
                else -> ConnStatus.READY
            }

        fun send(msg: Msg) {
            try {
                if (socket.isOpen) socket.send(msg.toJson())
            } catch (e: Exception) {
                Log.w(TAG, "send failed", e)
            }
        }
    }

    private val lock = Any()
    private val conns = LinkedHashMap<WebSocket, Conn>()
    private val discovered = HashMap<String, UiDiscovered>() // key: NSD service name
    private val connecting = HashSet<String>()
    private val seenClips = ArrayDeque<String>()
    /** Text last sent or received, so the keyboard doesn't echo a received clip back. */
    @Volatile var lastSyncedText: String? = null
        private set
    private val history = ArrayDeque<HistoryItem>()
    private val events = ArrayDeque<HistoryItem>()
    private var paused: Set<String> = emptySet()

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state

    private lateinit var appContext: Context
    private lateinit var store: Store
    private lateinit var clipDb: ClipDb
    private var server: WebSocketServer? = null
    private var discovery: Discovery? = null
    private var scheduler: ScheduledExecutorService? = null
    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    // ---------------- lifecycle ----------------

    fun init(context: Context) {
        if (::store.isInitialized) return
        appContext = context.applicationContext
        Analytics.init(appContext)
        store = Store(appContext)
        events.addAll(store.events())
        clipDb = ClipDb(appContext)
        history.addAll(runCatching { clipDb.all() }.getOrDefault(emptyList()))
        paused = store.paused()
        publish()
        pruneOldClips()
    }

    // ---------------- clip retention ----------------

    private const val PRUNE_EVERY_MS = 60L * 60 * 1000
    private val pruneTick = object : Runnable {
        override fun run() { pruneOldClips() }
    }

    fun setRetentionDays(days: Int) {
        if (!::store.isInitialized) return
        store.retentionDays = days
        pruneOldClips()
    }

    /** Deletes clips older than the retention setting (on disk and in memory), then again in an hour. */
    fun pruneOldClips() {
        if (!::store.isInitialized) return
        main.removeCallbacks(pruneTick)
        val cutoff = Retention.cutoff(System.currentTimeMillis(), store.retentionDays)
        synchronized(lock) { history.removeAll { it.ts < cutoff } }
        publish()
        io.execute { runCatching { clipDb.deleteOlderThan(cutoff) } }
        main.postDelayed(pruneTick, PRUNE_EVERY_MS)
    }

    // ---------------- deleting clips ----------------

    /** Deletes one clip from this device. False if it was already gone. */
    fun deleteClip(id: String): Boolean {
        val removed = synchronized(lock) { history.removeAll { it.id == id } }
        if (removed) {
            publish()
            io.execute { runCatching { clipDb.delete(id) } }
        }
        return removed
    }

    /** Puts back a clip from [deleteClip], where it was. */
    fun restoreClip(clip: HistoryItem) {
        synchronized(lock) {
            if (history.any { it.id == clip.id }) return
            val at = history.indexOfFirst { it.ts < clip.ts }
            if (at < 0) history.addLast(clip) else history.add(at, clip)
        }
        publish()
        io.execute { runCatching { clipDb.insert(clip) } }
    }

    /** Deletes every clip from this device. The connection log stays. */
    fun clearHistory() {
        if (!::clipDb.isInitialized) return
        synchronized(lock) { history.clear() }
        publish()
        io.execute { runCatching { clipDb.clear() } }
    }

    @Synchronized
    fun start(context: Context) {
        init(context)
        if (server != null) return
        if (!LocalNetwork.isGranted(appContext)) {
            // Android 17+: without this permission the server and mDNS can't work.
            log("info", "Allow \"Nearby devices\" in Clipward to find your other devices.", "this device")
            publish()
            return
        }

        val s = object : WebSocketServer(InetSocketAddress(PORT)) {
            override fun onOpen(conn: WebSocket, handshake: ClientHandshake) =
                onSocketOpen(conn, initiator = false, addr = conn.remoteSocketAddress?.address?.hostAddress ?: "?")
            override fun onClose(conn: WebSocket, code: Int, reason: String?, remote: Boolean) = onSocketClosed(conn)
            override fun onMessage(conn: WebSocket, message: String) = onSocketMessage(conn, message)
            override fun onError(conn: WebSocket?, ex: Exception) {
                Log.w(TAG, "server error", ex)
                if (conn == null) log("info", "Server error: ${ex.message}", "this device")
            }
            override fun onStart() {
                Log.i(TAG, "WebSocket server listening on $PORT")
            }
        }
        s.isReuseAddr = true
        s.connectionLostTimeout = 20
        s.start()
        server = s

        val d = Discovery(appContext, store.id, store.name) { event ->
            when (event) {
                is Discovery.Event.Found -> {
                    synchronized(lock) {
                        discovered[event.serviceName] = UiDiscovered(event.id, event.name, event.platform, event.host)
                    }
                    publish()
                    maybeConnect(event.id)
                }
                is Discovery.Event.Lost -> {
                    synchronized(lock) { discovered.remove(event.serviceName) }
                    publish()
                }
            }
        }
        try {
            d.start()
        } catch (e: SecurityException) {
            // The platform wants the local network ("Nearby devices") permission even
            // though our gate said it wasn't needed. Don't crash: stop, and ask for it.
            Log.w(TAG, "local network access refused", e)
            LocalNetwork.markBlocked()
            try { s.stop(500) } catch (_: Exception) {}
            server = null
            log("info", "Allow \"Nearby devices\" in Clipward to find your other devices.", "this device")
            publish()
            return
        }
        discovery = d

        scheduler = Executors.newSingleThreadScheduledExecutor().also {
            it.scheduleWithFixedDelay({
                val ids = synchronized(lock) { discovered.values.map { d -> d.id } }
                ids.forEach(::maybeConnect)
            }, 5, 5, TimeUnit.SECONDS)
        }
        publish()
    }

    @Synchronized
    fun stop() {
        scheduler?.shutdownNow(); scheduler = null
        discovery?.stop(); discovery = null
        try { server?.stop(500) } catch (_: Exception) {}
        server = null
        synchronized(lock) {
            conns.keys.forEach { runCatching { it.close() } }
            conns.clear(); discovered.clear(); connecting.clear()
        }
        publish()
    }

    // ---------------- connections ----------------

    /**
     * Dials a discovered device. On its own ([manual] false) only known devices the
     * user hasn't disconnected are dialed; unknown ones wait for the user to tap Pair.
     */
    private fun maybeConnect(peerId: String, manual: Boolean = false) {
        if (!manual && (peerId in paused || store.trusted().none { it.id == peerId })) return
        val target = synchronized(lock) {
            if (peerId in connecting || conns.values.any { it.peerId == peerId }) return
            val d = discovered.values.firstOrNull { it.id == peerId } ?: return
            connecting += peerId
            d
        }
        val host = if (target.host.contains(':')) "[${target.host}]" else target.host
        val client = object : WebSocketClient(URI("ws://$host:$PORT/")) {
            override fun onOpen(handshakedata: ServerHandshake) {
                synchronized(lock) { connecting -= peerId }
                onSocketOpen(this, initiator = true, addr = target.host)
            }
            override fun onMessage(message: String) = onSocketMessage(this, message)
            override fun onClose(code: Int, reason: String?, remote: Boolean) {
                synchronized(lock) { connecting -= peerId }
                onSocketClosed(this)
            }
            override fun onError(ex: Exception) {
                Log.w(TAG, "client error to ${target.host}: ${ex.message}")
            }
        }
        client.connectionLostTimeout = 20
        client.connect() // non-blocking, runs on its own thread
    }

    private fun onSocketOpen(socket: WebSocket, initiator: Boolean, addr: String) {
        val conn = Conn(socket, initiator, addr)
        synchronized(lock) { conns[socket] = conn }
        conn.send(Msg.Hello(store.id, store.name, PLATFORM, store.publicB64))
        publish()
    }

    private fun onSocketClosed(socket: WebSocket) {
        val lost = synchronized(lock) { conns.remove(socket) }
        // Removed by us (disconnect, forget, reject) means it isn't in the map any more.
        if (lost != null && lost.status == ConnStatus.READY) {
            val id = lost.peerId!!
            val name = lost.peerName ?: "?"
            log("info", "Disconnected", name)
            // Wi-Fi blips reconnect within seconds; only tell the user if it stays down.
            main.postDelayed({ if (!isReady(id) && id !in paused && store.trusted().any { it.id == id }) Notices.disconnected(appContext, id, name) }, NOTICE_DELAY_MS)
        }
        publish()
    }

    private fun isReady(peerId: String) = synchronized(lock) {
        conns.values.any { it.peerId == peerId && it.status == ConnStatus.READY }
    }

    private fun onSocketMessage(socket: WebSocket, text: String) {
        val msg = Msg.parse(text) ?: return
        when (msg) {
            is Msg.Hello -> onHello(socket, msg)
            Msg.PairAccept -> {
                var connectedName: String? = null
                synchronized(lock) {
                    val c = conns[socket] ?: return
                    c.remoteAccept = true
                    if (c.localTrust) connectedName = c.peerName
                }
                connectedName?.let { log("info", "Connected", it) }
                synchronized(lock) { conns[socket]?.peerId }?.let { Notices.clear(appContext, it) }
                publish()
            }
            Msg.PairReject -> socket.close()
            is Msg.Clip -> onClip(socket, msg)
        }
    }

    private fun onHello(socket: WebSocket, hello: Msg.Hello) {
        if (hello.id == store.id) { socket.close(); return }
        val key = try {
            Crypto.deriveKey(store.privateKey, store.id, hello.id, hello.pub)
        } catch (e: Exception) {
            Log.w(TAG, "bad public key from ${hello.name}", e); socket.close(); return
        }
        val code = Crypto.pairingCode(store.id, store.publicB64, hello.id, hello.pub)
        val trusted = store.isTrusted(hello.id, hello.pub)
        if (trusted && hello.id in paused) {
            // The user disconnected this device; it keeps dialing us, so turn it away.
            synchronized(lock) { conns.remove(socket) }
            socket.close(); publish(); return
        }

        val toClose = mutableListOf<WebSocket>()
        var needsApproval = false
        synchronized(lock) {
            val c = conns[socket] ?: return
            // Duplicate-connection rule: keep the connection dialed by the smaller id.
            val dupes = conns.values.filter { it !== c && it.peerId == hello.id }
            if (dupes.isNotEmpty()) {
                val keepMine = store.id < hello.id
                if (c.initiator != keepMine) {
                    conns.remove(socket); toClose += socket
                } else {
                    dupes.forEach { conns.remove(it.socket); toClose += it.socket }
                }
            }
            if (socket !in toClose) {
                c.peerId = hello.id
                c.peerName = hello.name
                c.peerPlatform = hello.platform
                c.peerPub = hello.pub
                c.key = key
                c.code = code
                c.localTrust = trusted
                if (trusted) c.send(Msg.PairAccept) else needsApproval = true
            }
        }
        toClose.forEach { runCatching { it.close() } }
        if (needsApproval) log("info", "Pairing request — compare the code and accept", hello.name)
        publish()
    }

    private fun onClip(socket: WebSocket, clip: Msg.Clip) {
        val (key, device) = synchronized(lock) {
            val c = conns[socket] ?: return
            if (!c.localTrust) return
            (c.key ?: return) to (c.peerName ?: "?")
        }
        val payload = try {
            ClipPayload.parse(String(Crypto.open(key, clip.nonce, clip.ct), Charsets.UTF_8)) ?: return
        } catch (e: Exception) {
            Log.w(TAG, "decrypt failed", e); return
        }
        synchronized(lock) {
            if (payload.id in seenClips) return
            seenClips.addLast(payload.id)
            if (seenClips.size > 200) seenClips.removeFirst()
        }
        lastSyncedText = payload.text
        // Writing the clipboard from the background is allowed (only reads are restricted).
        main.post {
            val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Clipward", payload.text))
        }
        log("in", payload.text, device)
        Analytics.clipReceived()
        publish()
    }

    // ---------------- actions (called from UI / tile / share) ----------------

    /** Encrypts and sends [text] to every ready peer. Returns how many peers it went to. */
    fun broadcast(text: String, source: String = "app", onDone: ((Int) -> Unit)? = null) {
        if (text.isEmpty()) { onDone?.invoke(0); return }
        lastSyncedText = text
        io.execute {
            val payload = ClipPayload(UUID.randomUUID().toString(), text, System.currentTimeMillis())
            val plain = payload.toJson().toByteArray(Charsets.UTF_8)
            val targets = synchronized(lock) {
                seenClips.addLast(payload.id)
                conns.values.filter { it.status == ConnStatus.READY }
            }
            targets.forEach { c ->
                val (nonce, ct) = Crypto.seal(c.key!!, plain)
                c.send(Msg.Clip(nonce, ct))
            }
            if (targets.isNotEmpty()) {
                log("out", text, targets.joinToString { it.peerName ?: "?" })
                Analytics.clipSent(source, targets.size)
            }
            publish()
            main.post { onDone?.invoke(targets.size) }
        }
    }

    fun acceptPair(connKey: Int) {
        var readyName: String? = null
        synchronized(lock) {
            val c = conns.values.firstOrNull { System.identityHashCode(it.socket) == connKey } ?: return
            val id = c.peerId ?: return
            store.addTrusted(TrustedPeer(id, c.peerName ?: "?", c.peerPlatform ?: "?", c.peerPub!!))
            Analytics.pairSuccess(c.peerPlatform ?: "unknown")
            c.localTrust = true
            c.send(Msg.PairAccept)
            if (c.remoteAccept) readyName = c.peerName
        }
        readyName?.let { log("info", "Paired and connected", it) }
        publish()
    }

    /** Pair with an unknown device found on the network. */
    fun pair(peerId: String) = maybeConnect(peerId, manual = true)

    /** Reconnect a known device the user disconnected. */
    fun connect(peerId: String) {
        setPaused(peerId, false)
        publish()
        maybeConnect(peerId)
    }

    /** Close the connection to a known device and keep it closed until [connect]. */
    fun disconnect(peerId: String) {
        setPaused(peerId, true)
        val closed = synchronized(lock) {
            conns.values.filter { it.peerId == peerId }.onEach { conns.remove(it.socket) }
        }
        closed.forEach { runCatching { it.socket.close() } }
        closed.firstOrNull { it.status == ConnStatus.READY }?.let { log("info", "Disconnected by you", it.peerName ?: "?") }
        Notices.clear(appContext, peerId)
        publish()
    }

    private fun setPaused(peerId: String, value: Boolean) {
        synchronized(lock) { paused = if (value) paused + peerId else paused - peerId }
        store.setPaused(peerId, value)
    }

    fun rejectPair(connKey: Int) {
        val c = synchronized(lock) {
            conns.values.firstOrNull { System.identityHashCode(it.socket) == connKey }?.also { conns.remove(it.socket) }
        } ?: return
        c.send(Msg.PairReject)
        Analytics.pairRejected()
        runCatching { c.socket.close() }
        publish()
    }

    fun forget(peerId: String) {
        val name = store.trusted().firstOrNull { it.id == peerId }?.name
        store.removeTrusted(peerId)
        setPaused(peerId, false)
        Notices.clear(appContext, peerId)
        name?.let { log("info", "Forgotten", it) }
        Analytics.deviceForgotten()
        val toClose = synchronized(lock) {
            conns.values.filter { it.peerId == peerId }.onEach { conns.remove(it.socket) }
        }
        toClose.forEach { runCatching { it.socket.close() } }
        publish()
    }

    fun readyPeerCount(): Int = synchronized(lock) { conns.values.count { it.status == ConnStatus.READY } }

    // ---------------- state ----------------

    private fun log(direction: String, text: String, device: String) {
        val preview = if (text.length > 200) text.take(200) + "…" else text
        val now = System.currentTimeMillis()
        val item = HistoryItem(direction, preview, device, now)
        if (direction == "info") {
            // Connection log: persisted, kept for a day, capped so a flapping link can't grow it forever.
            val snapshot = synchronized(lock) {
                events.addFirst(item)
                events.removeAll { now - it.ts >= EVENT_TTL_MS }
                while (events.size > MAX_EVENTS) events.removeLast()
                events.toList()
            }
            if (::store.isInitialized) io.execute { store.saveEvents(snapshot) }
        } else {
            // Clips keep their full text: the history is searchable and copyable.
            val clip = item.copy(text = text)
            synchronized(lock) {
                history.addFirst(clip)
                while (history.size > ClipDb.MAX_CLIPS) history.removeLast()
            }
            if (::clipDb.isInitialized) io.execute { runCatching { clipDb.insert(clip) } }
        }
    }

    private fun publish() {
        if (!::store.isInitialized) return
        val snapshot = synchronized(lock) {
            UiState(
                myId = store.id,
                myName = store.name,
                running = server != null,
                connections = conns.values.map {
                    UiConn(
                        key = System.identityHashCode(it.socket),
                        addr = it.addr,
                        peerId = it.peerId,
                        name = it.peerName,
                        platform = it.peerPlatform,
                        status = it.status,
                        code = if (it.localTrust) null else it.code,
                    )
                },
                discovered = discovered.values.toList(),
                trusted = store.trusted(),
                paused = paused,
                history = history.toList(),
                events = System.currentTimeMillis().let { now -> events.filter { now - it.ts < EVENT_TTL_MS } },
                retentionDays = store.retentionDays,
            )
        }
        _state.value = snapshot
    }
}
