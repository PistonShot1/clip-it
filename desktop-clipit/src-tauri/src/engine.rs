//! Sync engine: WebSocket server + clients, mDNS discovery, pairing and
//! encrypted clip exchange. UI-facing state is pushed to the webview through
//! the "state" event.

use std::{
    collections::{HashMap, HashSet, VecDeque},
    net::IpAddr,
    sync::{
        atomic::{AtomicBool, Ordering},
        mpsc::Sender,
        Arc, Mutex,
    },
    time::{Duration, SystemTime, UNIX_EPOCH},
};

use futures_util::{SinkExt, StreamExt};
use mdns_sd::{ServiceDaemon, ServiceEvent, ServiceInfo};
use serde::Serialize;
use tauri::{AppHandle, Emitter};
use tokio::{
    io::{AsyncRead, AsyncWrite},
    net::TcpListener,
    sync::mpsc,
};
use tokio_tungstenite::{tungstenite::Message as WsMsg, WebSocketStream};

use crate::{
    analytics,
    clipboard::ClipCmd,
    clipdb::{ClipDb, MAX_CLIPS},
    crypto::{self, Identity},
    protocol::{ClipPayload, Msg, PORT, PROTOCOL_VERSION, SERVICE_TYPE},
    store::{Store, StoredEvent, TrustedPeer},
};

const PLATFORM: &str = "desktop";
const MAX_EVENTS: usize = 100;
/// Connection log entries expire after a day.
const EVENT_TTL_MS: i64 = 24 * 60 * 60 * 1000;

// ---------- UI snapshot types ----------

#[derive(Serialize, Clone)]
#[serde(rename_all = "camelCase")]
pub struct Me {
    pub id: String,
    pub name: String,
    pub port: u16,
}

#[derive(Serialize, Clone)]
#[serde(rename_all = "camelCase")]
pub struct UiConn {
    conn_id: u64,
    addr: String,
    peer_id: Option<String>,
    name: Option<String>,
    platform: Option<String>,
    status: &'static str,
    code: Option<String>,
}

#[derive(Serialize, Clone)]
#[serde(rename_all = "camelCase")]
pub struct UiDiscovered {
    id: String,
    name: String,
    platform: String,
    addrs: Vec<String>,
}

#[derive(Serialize, Clone)]
#[serde(rename_all = "camelCase")]
pub struct HistoryItem {
    pub id: String,
    pub direction: &'static str, // "in" | "out" | "info"
    pub text: String,
    pub device: String,
    pub ts: i64,
}

impl HistoryItem {
    pub fn new(id: String, direction: &'static str, text: String, device: String, ts: i64) -> Self {
        Self { id, direction, text, device, ts }
    }
}

#[derive(Serialize, Clone)]
#[serde(rename_all = "camelCase")]
pub struct UiState {
    me: Me,
    auto_send: bool,
    connections: Vec<UiConn>,
    discovered: Vec<UiDiscovered>,
    trusted: Vec<TrustedPeer>,
    /// Known devices the user disconnected.
    paused: Vec<String>,
    /// Clips sent and received (in memory).
    history: Vec<HistoryItem>,
    /// Connection log, newest first, at most a day old.
    events: Vec<HistoryItem>,
    /// Clips older than this many days are deleted.
    retention_days: u32,
}

// ---------- internal state ----------

struct PeerHello {
    id: String,
    name: String,
    platform: String,
    pub_key: String,
}

struct Conn {
    tx: mpsc::UnboundedSender<WsMsg>,
    initiator: bool,
    addr: String,
    peer: Option<PeerHello>,
    key: Option<[u8; 32]>,
    code: Option<String>,
    local_trust: bool,
    remote_accept: bool,
}

impl Conn {
    fn status(&self) -> &'static str {
        match (&self.peer, self.local_trust, self.remote_accept) {
            (None, _, _) => "handshaking",
            (Some(_), false, _) => "needs_approval",
            (Some(_), true, false) => "waiting_for_peer",
            (Some(_), true, true) => "ready",
        }
    }

    fn send(&self, msg: &Msg) {
        if let Ok(json) = serde_json::to_string(msg) {
            let _ = self.tx.send(WsMsg::Text(json));
        }
    }

    fn close(&self) {
        let _ = self.tx.send(WsMsg::Close(None));
    }
}

struct Discovered {
    id: String,
    name: String,
    platform: String,
    addrs: Vec<IpAddr>,
}

#[derive(Default)]
struct Inner {
    next_id: u64,
    conns: HashMap<u64, Conn>,
    discovered: HashMap<String, Discovered>, // key: mDNS fullname
    connecting: HashSet<String>,             // peer ids we're dialing
    seen_clips: VecDeque<String>,
    history: VecDeque<HistoryItem>,
    events: VecDeque<HistoryItem>,
    paused: HashSet<String>,
}

pub struct Engine {
    app: AppHandle,
    identity: Identity,
    me: Me,
    my_pub: String,
    store: Mutex<Store>,
    clip_db: Mutex<ClipDb>,
    inner: Mutex<Inner>,
    clip_tx: Sender<ClipCmd>,
    pub auto_send: AtomicBool,
}

fn now_ms() -> i64 {
    SystemTime::now().duration_since(UNIX_EPOCH).map(|d| d.as_millis() as i64).unwrap_or(0)
}

fn preview(s: &str) -> String {
    let p: String = s.chars().take(200).collect();
    if p.len() < s.len() { format!("{p}…") } else { p }
}

impl Engine {
    pub fn new(app: AppHandle, store: Store, clip_db: ClipDb, identity: Identity, clip_tx: Sender<ClipCmd>) -> Arc<Self> {
        let me = Me { id: store.id().to_string(), name: store.name().to_string(), port: PORT };
        let my_pub = identity.public_b64();
        let auto_send = store.auto_send();
        let now = now_ms();
        let inner = Inner {
            events: store
                .events()
                .into_iter()
                .filter(|e| now - e.ts < EVENT_TTL_MS)
                .map(|e| HistoryItem::new(String::new(), "info", e.text, e.device, e.ts))
                .collect(),
            history: clip_db.all().into(),
            paused: store.paused().into_iter().collect(),
            ..Default::default()
        };
        Arc::new(Self {
            app,
            identity,
            me,
            my_pub,
            store: Mutex::new(store),
            clip_db: Mutex::new(clip_db),
            inner: Mutex::new(inner),
            clip_tx,
            auto_send: AtomicBool::new(auto_send),
        })
    }

    // ---------- state for the UI ----------

    pub fn snapshot(&self) -> UiState {
        Self::build_state(&self.me, self.auto_send.load(Ordering::Relaxed), &self.store, &self.inner)
    }

    /// Separate from [Self::snapshot] so it can be tested without a Tauri `AppHandle`.
    fn build_state(me: &Me, auto_send: bool, store: &Mutex<Store>, inner: &Mutex<Inner>) -> UiState {
        let inner = inner.lock().unwrap();
        let mut connections: Vec<UiConn> = inner
            .conns
            .iter()
            .map(|(id, c)| UiConn {
                conn_id: *id,
                addr: c.addr.clone(),
                peer_id: c.peer.as_ref().map(|p| p.id.clone()),
                name: c.peer.as_ref().map(|p| p.name.clone()),
                platform: c.peer.as_ref().map(|p| p.platform.clone()),
                status: c.status(),
                code: if c.local_trust { None } else { c.code.clone() },
            })
            .collect();
        connections.sort_by_key(|c| c.conn_id);
        let discovered = inner
            .discovered
            .values()
            .map(|d| UiDiscovered {
                id: d.id.clone(),
                name: d.name.clone(),
                platform: d.platform.clone(),
                addrs: d.addrs.iter().map(|a| a.to_string()).collect(),
            })
            .collect();
        // Lock once: a guard taken inside the struct literal lives until the whole literal is
        // built, so a second `store.lock()` in there would deadlock.
        let (trusted, retention_days) = {
            let store = store.lock().unwrap();
            (store.trusted(), store.retention_days())
        };
        UiState {
            me: me.clone(),
            auto_send,
            connections,
            discovered,
            trusted,
            paused: inner.paused.iter().cloned().collect(),
            history: inner.history.iter().cloned().collect(),
            events: {
                let now = now_ms();
                inner.events.iter().filter(|e| now - e.ts < EVENT_TTL_MS).cloned().collect()
            },
            retention_days,
        }
    }

    pub fn emit(&self) {
        let _ = self.app.emit("state", self.snapshot());
    }

    fn log(&self, inner: &mut Inner, direction: &'static str, text: &str, device: &str) {
        let now = now_ms();
        let item = HistoryItem::new(uuid::Uuid::new_v4().to_string(), direction, preview(text), device.to_string(), now);
        if direction == "info" {
            // Connection log: persisted, kept for a day, capped so a flapping
            // link can't grow it forever.
            inner.events.push_front(item);
            inner.events.retain(|e| now - e.ts < EVENT_TTL_MS);
            inner.events.truncate(MAX_EVENTS);
            let stored = inner
                .events
                .iter()
                .map(|e| StoredEvent { text: e.text.clone(), device: e.device.clone(), ts: e.ts })
                .collect();
            self.store.lock().unwrap().save_events(stored);
        } else {
            // Clips keep their full text: the history is searchable and copyable.
            let clip = HistoryItem { text: text.to_string(), ..item };
            self.clip_db.lock().unwrap().insert(&clip);
            inner.history.push_front(clip);
            inner.history.truncate(MAX_CLIPS);
        }
    }

    // ---------- clip retention ----------

    pub fn set_retention_days(&self, days: u32) {
        self.store.lock().unwrap().set_retention_days(days);
        self.prune_old_clips();
        self.emit();
    }

    /// Deletes clips older than the retention setting, on disk and in memory.
    pub fn prune_old_clips(&self) {
        let days = self.store.lock().unwrap().retention_days();
        let cutoff = now_ms() - i64::from(days) * 24 * 60 * 60 * 1000;
        self.clip_db.lock().unwrap().delete_older_than(cutoff);
        self.inner.lock().unwrap().history.retain(|h| h.ts >= cutoff);
    }

    pub fn delete_clip(&self, id: &str) {
        self.clip_db.lock().unwrap().delete(id);
        self.inner.lock().unwrap().history.retain(|h| h.id != id);
        self.emit();
    }

    pub fn clear_history(&self) {
        self.clip_db.lock().unwrap().delete_all();
        self.inner.lock().unwrap().history.clear();
        self.emit();
    }

    // ---------- auto-send ----------

    /// Saved, so turning it off still holds after a restart.
    pub fn set_auto_send(&self, enabled: bool) {
        self.auto_send.store(enabled, Ordering::Relaxed);
        self.store.lock().unwrap().set_auto_send(enabled);
        self.emit();
    }

    /// Short message for the panel, e.g. how many devices a send reached.
    pub fn notice(&self, text: &str) {
        let _ = self.app.emit("notice", text);
    }

    // ---------- startup ----------

    pub fn start(self: &Arc<Self>) {
        // Delete expired clips now, then hourly.
        let me = self.clone();
        tauri::async_runtime::spawn(async move {
            let mut tick = tokio::time::interval(Duration::from_secs(60 * 60));
            loop {
                tick.tick().await;
                me.prune_old_clips();
                me.emit();
            }
        });

        let me = self.clone();
        tauri::async_runtime::spawn(async move {
            if let Err(e) = me.clone().run_server().await {
                eprintln!("[clipit] server error: {e:#}");
                let mut inner = me.inner.lock().unwrap();
                me.log(&mut inner, "info", &format!("Server failed to start on port {PORT}: {e}"), "this device");
                drop(inner);
                me.emit();
            }
        });

        if let Err(e) = self.start_mdns() {
            eprintln!("[clipit] mDNS error: {e:#}");
        }

        // Retry discovered-but-unconnected peers every 5 s.
        let me = self.clone();
        tauri::async_runtime::spawn(async move {
            let mut tick = tokio::time::interval(Duration::from_secs(5));
            loop {
                tick.tick().await;
                let ids: Vec<String> = me.inner.lock().unwrap().discovered.values().map(|d| d.id.clone()).collect();
                for id in ids {
                    me.maybe_connect(&id);
                }
            }
        });
    }

    async fn run_server(self: Arc<Self>) -> anyhow::Result<()> {
        let listener = TcpListener::bind(("0.0.0.0", PORT)).await?;
        loop {
            let (stream, addr) = listener.accept().await?;
            let me = self.clone();
            tauri::async_runtime::spawn(async move {
                match tokio_tungstenite::accept_async(stream).await {
                    Ok(ws) => me.run_conn(ws, false, addr.ip().to_string()).await,
                    Err(e) => eprintln!("[clipit] ws accept from {addr} failed: {e}"),
                }
            });
        }
    }

    fn start_mdns(self: &Arc<Self>) -> anyhow::Result<()> {
        let mdns = ServiceDaemon::new()?;
        let short = &self.me.id[..8];
        let instance = format!("{}-{}", self.me.name.replace('.', "-"), short);
        let host = format!("clipit-{short}.local.");
        let props = [
            ("id", self.me.id.as_str()),
            ("name", self.me.name.as_str()),
            ("platform", PLATFORM),
        ];
        let info = ServiceInfo::new(SERVICE_TYPE, &instance, &host, "", PORT, &props[..])?.enable_addr_auto();
        mdns.register(info)?;
        let events = mdns.browse(SERVICE_TYPE)?;

        let me = self.clone();
        tauri::async_runtime::spawn(async move {
            let _daemon = mdns; // keep the daemon alive for the app's lifetime
            while let Ok(event) = events.recv_async().await {
                match event {
                    ServiceEvent::ServiceResolved(info) => {
                        let id = info.get_property_val_str("id").unwrap_or_default().to_string();
                        if id.is_empty() || id == me.me.id {
                            continue;
                        }
                        let mut addrs: Vec<IpAddr> = info.get_addresses().iter().cloned().collect();
                        addrs.sort_by_key(|a| if a.is_ipv4() { 0 } else { 1 });
                        let d = Discovered {
                            id: id.clone(),
                            name: info.get_property_val_str("name").unwrap_or("Unknown").to_string(),
                            platform: info.get_property_val_str("platform").unwrap_or("?").to_string(),
                            addrs,
                        };
                        me.inner.lock().unwrap().discovered.insert(info.get_fullname().to_string(), d);
                        me.emit();
                        me.maybe_connect(&id);
                    }
                    ServiceEvent::ServiceRemoved(_, fullname) => {
                        me.inner.lock().unwrap().discovered.remove(&fullname);
                        me.emit();
                    }
                    _ => {}
                }
            }
        });
        Ok(())
    }

    // ---------- connections ----------

    /// Dials a discovered device. On its own (`manual` false) only known devices
    /// the user hasn't disconnected are dialed; unknown ones wait for Pair.
    fn maybe_connect(self: &Arc<Self>, peer_id: &str) {
        self.dial(peer_id, false)
    }

    fn dial(self: &Arc<Self>, peer_id: &str, manual: bool) {
        let known = self.store.lock().unwrap().trusted().iter().any(|t| t.id == peer_id);
        let addrs = {
            let mut inner = self.inner.lock().unwrap();
            if !manual && (!known || inner.paused.contains(peer_id)) {
                return;
            }
            let already = inner.connecting.contains(peer_id)
                || inner.conns.values().any(|c| c.peer.as_ref().is_some_and(|p| p.id == peer_id));
            if already {
                return;
            }
            let Some(d) = inner.discovered.values().find(|d| d.id == peer_id) else { return };
            let addrs = d.addrs.clone();
            inner.connecting.insert(peer_id.to_string());
            addrs
        };

        let me = self.clone();
        let peer_id = peer_id.to_string();
        tauri::async_runtime::spawn(async move {
            for ip in addrs {
                let url = match ip {
                    IpAddr::V4(v4) => format!("ws://{v4}:{PORT}/"),
                    IpAddr::V6(v6) => format!("ws://[{v6}]:{PORT}/"),
                };
                let attempt = tokio::time::timeout(Duration::from_secs(4), tokio_tungstenite::connect_async(url)).await;
                if let Ok(Ok((ws, _))) = attempt {
                    me.clone().run_conn(ws, true, ip.to_string()).await;
                    break;
                }
            }
            me.inner.lock().unwrap().connecting.remove(&peer_id);
        });
    }

    async fn run_conn<S>(self: Arc<Self>, ws: WebSocketStream<S>, initiator: bool, addr: String)
    where
        S: AsyncRead + AsyncWrite + Unpin + Send + 'static,
    {
        let (mut sink, mut stream) = ws.split();
        let (tx, mut rx) = mpsc::unbounded_channel::<WsMsg>();

        let conn_id = {
            let mut inner = self.inner.lock().unwrap();
            inner.next_id += 1;
            let id = inner.next_id;
            inner.conns.insert(
                id,
                Conn {
                    tx: tx.clone(),
                    initiator,
                    addr,
                    peer: None,
                    key: None,
                    code: None,
                    local_trust: false,
                    remote_accept: false,
                },
            );
            id
        };
        self.emit();

        let writer = tokio::spawn(async move {
            while let Some(m) = rx.recv().await {
                let is_close = matches!(m, WsMsg::Close(_));
                if sink.send(m).await.is_err() || is_close {
                    break;
                }
            }
            let _ = sink.close().await;
        });

        let hello = Msg::Hello {
            v: PROTOCOL_VERSION,
            id: self.me.id.clone(),
            name: self.me.name.clone(),
            platform: PLATFORM.into(),
            pub_key: self.my_pub.clone(),
        };
        let _ = tx.send(WsMsg::Text(serde_json::to_string(&hello).unwrap()));

        while let Some(frame) = stream.next().await {
            match frame {
                Ok(WsMsg::Text(text)) => {
                    if let Ok(msg) = serde_json::from_str::<Msg>(&text) {
                        if !self.handle(conn_id, msg) {
                            break;
                        }
                    }
                }
                Ok(WsMsg::Close(_)) | Err(_) => break,
                _ => {}
            }
            if !self.inner.lock().unwrap().conns.contains_key(&conn_id) {
                break; // closed locally (dedupe / reject / forget)
            }
        }

        // Still in the map means the other side (or the network) closed it, not us.
        {
            let mut inner = self.inner.lock().unwrap();
            let lost = inner
                .conns
                .remove(&conn_id)
                .filter(|c| c.status() == "ready")
                .and_then(|c| c.peer.map(|p| p.name));
            if let Some(name) = &lost {
                self.log(&mut inner, "info", "Disconnected", name);
            }
        }
        // give the writer a moment to flush a close frame
        let _ = tokio::time::timeout(Duration::from_millis(300), writer).await;
        self.emit();
    }

    /// Returns false when the connection should be dropped.
    fn handle(&self, conn_id: u64, msg: Msg) -> bool {
        match msg {
            Msg::Hello { id, name, platform, pub_key, .. } => {
                if id == self.me.id {
                    return false;
                }
                let Ok(key) = crypto::derive_key(&self.identity, &self.me.id, &id, &pub_key) else { return false };
                let code = crypto::pairing_code(&self.me.id, &self.my_pub, &id, &pub_key).ok();
                let trusted = self.store.lock().unwrap().is_trusted(&id, &pub_key);

                let mut inner = self.inner.lock().unwrap();
                if trusted && inner.paused.contains(&id) {
                    // The user disconnected this device; it keeps dialing us, so turn it away.
                    inner.conns.remove(&conn_id);
                    return false;
                }
                let Some(this_initiator) = inner.conns.get(&conn_id).map(|c| c.initiator) else { return false };

                // Duplicate-connection rule: keep the one dialed by the smaller id.
                let dupes: Vec<u64> = inner
                    .conns
                    .iter()
                    .filter(|(cid, c)| **cid != conn_id && c.peer.as_ref().is_some_and(|p| p.id == id))
                    .map(|(cid, _)| *cid)
                    .collect();
                if !dupes.is_empty() {
                    let keep_mine = self.me.id < id;
                    if this_initiator != keep_mine {
                        inner.conns.remove(&conn_id);
                        return false;
                    }
                    for d in dupes {
                        if let Some(c) = inner.conns.remove(&d) {
                            c.close();
                        }
                    }
                }

                let c = inner.conns.get_mut(&conn_id).unwrap();
                c.peer = Some(PeerHello { id, name: name.clone(), platform, pub_key });
                c.key = Some(key);
                c.code = code;
                c.local_trust = trusted;
                if trusted {
                    c.send(&Msg::PairAccept);
                } else {
                    self.log(&mut inner, "info", "Pairing request — compare the code and accept", &name);
                }
                drop(inner);
                self.emit();
                true
            }
            Msg::PairAccept => {
                let mut inner = self.inner.lock().unwrap();
                let mut connected_name = None;
                if let Some(c) = inner.conns.get_mut(&conn_id) {
                    c.remote_accept = true;
                    if c.local_trust {
                        connected_name = c.peer.as_ref().map(|p| p.name.clone());
                    }
                }
                if let Some(n) = connected_name {
                    self.log(&mut inner, "info", "Connected", &n);
                }
                drop(inner);
                self.emit();
                true
            }
            Msg::PairReject => false,
            Msg::Clip { nonce, ct } => {
                let mut inner = self.inner.lock().unwrap();
                let Some(c) = inner.conns.get(&conn_id) else { return false };
                if !c.local_trust {
                    return true;
                }
                let (Some(key), Some(peer)) = (c.key, c.peer.as_ref()) else { return true };
                let device = peer.name.clone();
                let Ok(plain) = crypto::open(&key, &nonce, &ct) else { return true };
                let Ok(payload) = serde_json::from_slice::<ClipPayload>(&plain) else { return true };
                if inner.seen_clips.contains(&payload.id) {
                    return true;
                }
                inner.seen_clips.push_back(payload.id.clone());
                if inner.seen_clips.len() > 200 {
                    inner.seen_clips.pop_front();
                }
                self.log(&mut inner, "in", &payload.text, &device);
                drop(inner);
                if let Some(a) = analytics::get() {
                    a.clip_received();
                }
                let _ = self.clip_tx.send(ClipCmd::Set(payload.text));
                self.emit();
                true
            }
        }
    }

    // ---------- actions ----------

    /// Encrypts and sends `text` to every ready peer. `source` ("auto" or "app") is
    /// only used for analytics.
    /// Returns how many connected devices it was sent to.
    pub fn broadcast(&self, text: String, source: &str) -> usize {
        if text.is_empty() {
            return 0;
        }
        let payload = ClipPayload { id: uuid::Uuid::new_v4().to_string(), text: text.clone(), ts: now_ms() };
        let Ok(plain) = serde_json::to_vec(&payload) else { return 0 };

        let mut inner = self.inner.lock().unwrap();
        inner.seen_clips.push_back(payload.id);
        let mut sent_to = vec![];
        for c in inner.conns.values() {
            if c.status() != "ready" {
                continue;
            }
            if let (Some(key), Some(peer)) = (c.key, &c.peer) {
                if let Ok((nonce, ct)) = crypto::seal(&key, &plain) {
                    c.send(&Msg::Clip { nonce, ct });
                    sent_to.push(peer.name.clone());
                }
            }
        }
        if !sent_to.is_empty() {
            let to = sent_to.join(", ");
            self.log(&mut inner, "out", &text, &to);
            if let Some(a) = analytics::get() {
                a.clip_sent(source, sent_to.len());
            }
        }
        drop(inner);
        self.emit();
        sent_to.len()
    }

    pub fn accept_pair(&self, conn_id: u64) {
        let mut inner = self.inner.lock().unwrap();
        let Some(c) = inner.conns.get_mut(&conn_id) else { return };
        let Some(p) = &c.peer else { return };
        let trusted = TrustedPeer {
            id: p.id.clone(),
            name: p.name.clone(),
            platform: p.platform.clone(),
            pub_key: p.pub_key.clone(),
        };
        c.local_trust = true;
        c.send(&Msg::PairAccept);
        let ready_name = if c.remote_accept { Some(p.name.clone()) } else { None };
        if let Some(a) = analytics::get() {
            a.pair_success(&trusted.platform);
        }
        self.store.lock().unwrap().add_trusted(trusted);
        if let Some(n) = ready_name {
            self.log(&mut inner, "info", "Paired and connected", &n);
        }
        drop(inner);
        self.emit();
    }

    pub fn reject_pair(&self, conn_id: u64) {
        if let Some(c) = self.inner.lock().unwrap().conns.remove(&conn_id) {
            c.send(&Msg::PairReject);
            c.close();
            if let Some(a) = analytics::get() {
                a.pair_rejected();
            }
        }
        self.emit();
    }

    /// Pair with an unknown device found on the network.
    pub fn pair_device(self: &Arc<Self>, peer_id: &str) {
        self.dial(peer_id, true);
    }

    /// Reconnect a known device the user disconnected.
    pub fn connect_device(self: &Arc<Self>, peer_id: &str) {
        self.store.lock().unwrap().set_paused(peer_id, false);
        self.inner.lock().unwrap().paused.remove(peer_id);
        self.emit();
        self.maybe_connect(peer_id);
    }

    /// Close the connection to a known device and keep it closed until `connect_device`.
    pub fn disconnect_device(&self, peer_id: &str) {
        self.store.lock().unwrap().set_paused(peer_id, true);
        let mut inner = self.inner.lock().unwrap();
        inner.paused.insert(peer_id.to_string());
        let ids: Vec<u64> = inner
            .conns
            .iter()
            .filter(|(_, c)| c.peer.as_ref().is_some_and(|p| p.id == peer_id))
            .map(|(id, _)| *id)
            .collect();
        let mut was_ready = None;
        for id in ids {
            if let Some(c) = inner.conns.remove(&id) {
                if c.status() == "ready" {
                    was_ready = c.peer.as_ref().map(|p| p.name.clone());
                }
                c.close();
            }
        }
        if let Some(name) = was_ready {
            self.log(&mut inner, "info", "Disconnected by you", &name);
        }
        drop(inner);
        self.emit();
    }

    pub fn forget_device(&self, peer_id: &str) {
        let name = self.store.lock().unwrap().trusted().into_iter().find(|t| t.id == peer_id).map(|t| t.name);
        self.store.lock().unwrap().remove_trusted(peer_id);
        self.store.lock().unwrap().set_paused(peer_id, false);
        if let Some(a) = analytics::get() {
            a.device_forgotten();
        }
        let mut inner = self.inner.lock().unwrap();
        inner.paused.remove(peer_id);
        if let Some(name) = name {
            self.log(&mut inner, "info", "Forgotten", &name);
        }
        let ids: Vec<u64> = inner
            .conns
            .iter()
            .filter(|(_, c)| c.peer.as_ref().is_some_and(|p| p.id == peer_id))
            .map(|(id, _)| *id)
            .collect();
        for id in ids {
            if let Some(c) = inner.conns.remove(&id) {
                c.close();
            }
        }
        drop(inner);
        self.emit();
    }

    /// Copy an old clip to this computer's clipboard without sending it again.
    pub fn copy_locally(&self, text: String) {
        let _ = self.clip_tx.send(ClipCmd::Set(text));
    }

    pub fn request_send_now(&self) {
        let _ = self.clip_tx.send(ClipCmd::SendNow);
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    /// Locking `store` twice while building the state once froze the app on launch (blank
    /// panel). Runs on its own thread so a deadlock fails the test instead of hanging it.
    #[test]
    fn build_state_does_not_deadlock() {
        let (tx, rx) = std::sync::mpsc::channel();
        std::thread::spawn(move || {
            let me = Me { id: "me".into(), name: "Mac".into(), port: PORT };
            let store = Mutex::new(Store::empty_for_test());
            let inner = Mutex::new(Inner::default());
            let state = Engine::build_state(&me, true, &store, &inner);
            let _ = tx.send(state.retention_days);
        });
        let days = rx.recv_timeout(Duration::from_secs(5)).expect("build_state deadlocked");
        assert_eq!(days, 1);
    }
}
