const { invoke } = window.__TAURI__.core;
const { listen } = window.__TAURI__.event;

const STATUS_LABEL = {
  handshaking: "Connecting…",
  needs_approval: "Confirm code",
  waiting_for_peer: "Waiting for other device",
  ready: "Connected",
};

const $ = (id) => document.getElementById(id);
const esc = (s) => String(s ?? "").replace(/[&<>"']/g, (c) => ({ "&": "&amp;", "<": "&lt;", ">": "&gt;", '"': "&quot;", "'": "&#39;" }[c]));
const empty = (msg) => `<div class="empty">${msg}</div>`;

const PLATFORM_BADGE = { ios: "iOS", android: "And", macos: "Mac", mac: "Mac", desktop: "PC", windows: "Win", linux: "Lnx" };
const badgeFor = (p) => `<div class="badge-icon">${PLATFORM_BADGE[(p ?? "").toLowerCase()] ?? "•"}</div>`;

function knownRows(s) {
  return s.trusted.map((t) => {
    const conn = s.connections.find((c) => c.peerId === t.id);
    const online = s.discovered.some((d) => d.id === t.id);
    const paused = s.paused.includes(t.id);
    const status = conn?.status === "ready" ? "connected" : paused ? "disconnected" : conn || online ? "connecting" : "offline";
    return { ...t, status };
  });
}

/** Devices on the network that aren't paired, plus any that dialed us to pair. */
function unknownRows(s) {
  const known = new Set(s.trusted.map((t) => t.id));
  const rows = new Map();
  for (const d of s.discovered) {
    if (known.has(d.id) || rows.has(d.id)) continue;
    rows.set(d.id, { id: d.id, name: d.name, platform: d.platform, detail: d.addrs[0] ?? "", conn: s.connections.find((c) => c.peerId === d.id) });
  }
  for (const c of s.connections) {
    if (!c.peerId || known.has(c.peerId) || rows.has(c.peerId)) continue;
    rows.set(c.peerId, { id: c.peerId, name: c.name ?? c.addr, platform: c.platform ?? "", detail: c.addr, conn: c });
  }
  return [...rows.values()];
}

const KNOWN_LABEL = { connected: "Connected", connecting: "Connecting…", disconnected: "Disconnected", offline: "Not on this Wi-Fi" };
const KNOWN_DOT = { connected: "ok", connecting: "warn", disconnected: "", offline: "" };

function render(s) {
  state = s;
  $("me").textContent = `${s.me.name} · ${s.connections.some((c) => c.status === "ready") ? "connected" : "online"}`;
  $("me-dot").className = "dot ok";
  $("auto").checked = s.autoSend;

  const known = knownRows(s);
  $("known").innerHTML = known.length
    ? known.map((k) => `
      <div class="card">
        <div class="row">
          ${badgeFor(k.platform)}
          <div class="grow">
            <div class="name">${esc(k.name)}</div>
            <div class="muted status"><span class="dot ${KNOWN_DOT[k.status]}"></span>${KNOWN_LABEL[k.status]}</div>
          </div>
        </div>
        <div class="actions">
          <button class="ghost-danger" data-forget="${esc(k.id)}">Forget</button>
          ${k.status === "connected" || k.status === "connecting" ? `<button class="outline" data-disconnect="${esc(k.id)}">Disconnect</button>` : ""}
          ${k.status === "disconnected" ? `<button class="primary small" data-connect="${esc(k.id)}">Connect</button>` : ""}
        </div>
      </div>`).join("")
    : empty("Devices you pair with show up here and reconnect on their own.");

  const unknown = unknownRows(s);
  $("unknown").innerHTML = unknown.length
    ? unknown.map((u) => {
      const c = u.conn;
      const right = !c ? `<button class="primary small" data-pair="${esc(u.id)}">Pair</button>`
        : c.status === "needs_approval" ? "" : `<span class="muted">${STATUS_LABEL[c.status] ?? c.status}</span>`;
      return `
      <div class="card">
        <div class="row">
          ${badgeFor(u.platform)}
          <div class="grow">
            <div class="name">${esc(u.name)}</div>
            <div class="muted">${esc([u.platform, u.detail].filter(Boolean).join(" · "))}</div>
          </div>
          ${right}
        </div>
        ${c?.status === "needs_approval" ? `
          <div class="muted" style="margin-top:10px">Check the same code shows on ${esc(u.name)}:</div>
          <div class="code">${esc(c.code)}</div>
          <div class="actions">
            <button class="outline" data-reject="${c.connId}">Reject</button>
            <button class="primary small" data-accept="${c.connId}">Accept</button>
          </div>` : ""}
      </div>`;
    }).join("")
    : empty("Searching this Wi-Fi… Open Clip It on another device to pair it.");

  renderHistory();

  $("events-count").textContent = s.events.length;
  $("events").innerHTML = s.events.length
    ? s.events.map((e) => `<div class="term-line"><span class="t">${clockOf(e.ts)}</span> <span class="d">${esc(e.device)}</span> <span class="${eventClass(e.text)}">${esc(e.text)}</span></div>`).join("")
    : `<div class="term-line prompt">$ waiting for devices…</div>`;

  // Pairing needs the user's attention even while they're looking at clips.
  const pending = s.connections.filter((c) => c.status === "needs_approval").length;
  const badge = $("devices-badge");
  badge.hidden = pending === 0;
  badge.textContent = pending;
  if (pending > lastPending) {
    showTab("devices");
    // The panel hides when it loses focus; bring it back so the code can be confirmed.
    invoke("show_panel");
  }
  lastPending = pending;
}

let state = null;

function eventClass(text) {
  if (text.startsWith("Disconnected") || text.startsWith("Forgotten")) return "bad";
  if (text.includes("onnected")) return "ok";
  if (text.startsWith("Pairing")) return "warn";
  return "";
}

const clockOf = (ts) => new Date(ts).toLocaleTimeString([], { hour: "2-digit", minute: "2-digit", second: "2-digit", hour12: false });

let lastPending = 0;

const timeOf = (ts) => new Date(ts).toLocaleTimeString([], { hour: "numeric", minute: "2-digit" });

function dayLabel(ts) {
  const d = new Date(ts), today = new Date();
  const yesterday = new Date(today); yesterday.setDate(today.getDate() - 1);
  if (d.toDateString() === today.toDateString()) return "Today";
  if (d.toDateString() === yesterday.toDateString()) return "Yesterday";
  return d.toLocaleDateString([], { weekday: "short", month: "short", day: "numeric" });
}

// ---------- clip history: search, filter, sort ----------

const filters = { dir: "all", device: "", sort: "new" };
const COPY_SVG = `<svg viewBox="0 0 24 24" aria-hidden="true"><path d="M16 1H4c-1.1 0-2 .9-2 2v14h2V3h12V1zm3 4H8c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h11c1.1 0 2-.9 2-2V7c0-1.1-.9-2-2-2zm0 16H8V7h11v14z"/></svg>`;

function shownClips() {
  const q = $("q").value.trim().toLowerCase();
  const out = (state?.history ?? []).filter((h) =>
    (filters.dir === "all" || h.direction === filters.dir) &&
    (!filters.device || h.device.split(", ").includes(filters.device)) &&
    (!q || h.text.toLowerCase().includes(q) || h.device.toLowerCase().includes(q)));
  return filters.sort === "new" ? out : out.reverse();
}

function renderHistory() {
  if (!state) return;
  const all = state.history;
  const filtering = filters.dir !== "all" || filters.device || filters.sort !== "new";
  const searching = filtering || $("q").value.trim();
  const shown = shownClips();
  $("filter-dot").hidden = !filtering;
  $("clear-filters").hidden = !searching;
  $("clips-head").textContent = searching ? `${shown.length} of ${all.length} clips` : "Recent";

  const devices = [...new Set(all.flatMap((h) => h.device.split(", ")))].sort();
  const sel = $("device-filter");
  const opts = `<option value="">Any device</option>` + devices.map((d) => `<option value="${esc(d)}">${esc(d)}</option>`).join("");
  if (sel.dataset.opts !== opts) { sel.innerHTML = opts; sel.dataset.opts = opts; sel.value = filters.device; }

  $("history").innerHTML = !all.length ? empty("Nothing yet. Type above, or copy something to send it to your paired devices.")
    : !shown.length ? empty("No clips match.")
    : renderClips(shown);
}

function renderClips(clips) {
  let out = "", day = null;
  for (const h of clips) {
    const label = dayLabel(h.ts);
    if (label !== day) { out += `<div class="day">${label}</div>`; day = label; }
    const incoming = h.direction === "in";
    out += `
      <article class="clip-card ${h.direction}">
        <div class="clip-meta">
          <span class="dir">${incoming ? "↓" : "↑"}</span>
          <span>${incoming ? "From" : "To"} <strong>${esc(h.device)}</strong></span>
          <span class="time">${timeOf(h.ts)}</span>
          <button class="icon" data-copy="${esc(h.id)}" title="Copy">${COPY_SVG}</button>
        </div>
        <div class="clip">${esc(h.text)}</div>
        ${h.text.length > 280 || h.text.split("\n").length > 6 ? `<button class="more" data-more>Show more</button>` : ""}
      </article>`;
  }
  return out;
}

function showTab(name) {
  $("title").textContent = name === "devices" ? "Devices" : "Clips";
  document.querySelectorAll(".bottom-nav [data-tab]").forEach((b) => b.classList.toggle("active", b.dataset.tab === name));
  document.querySelectorAll("main.tab").forEach((m) => (m.hidden = m.id !== `tab-${name}`));
}

document.addEventListener("click", (e) => {
  const t = e.target.closest("button");
  if (!t) return;
  if (t.dataset.tab) showTab(t.dataset.tab);
  if (t.dataset.accept) invoke("accept_pair", { connId: Number(t.dataset.accept) });
  if (t.dataset.reject) invoke("reject_pair", { connId: Number(t.dataset.reject) });
  if (t.dataset.pair) invoke("pair_device", { peerId: t.dataset.pair });
  if (t.dataset.connect) invoke("connect_device", { peerId: t.dataset.connect });
  if (t.dataset.disconnect) invoke("disconnect_device", { peerId: t.dataset.disconnect });
  if (t.dataset.forget) confirmForget(t.dataset.forget);
  if (t.id === "send") invoke("send_clipboard_now");
  if (t.id === "send-text") sendDraft();
  if (t.dataset.copy) {
    const h = state?.history.find((x) => x.id === t.dataset.copy);
    if (h) { invoke("copy_text", { text: h.text }); t.classList.add("done"); setTimeout(() => t.classList.remove("done"), 900); }
  }
  if (t.hasAttribute("data-more")) {
    const clip = t.previousElementSibling;
    clip.classList.toggle("open");
    t.textContent = clip.classList.contains("open") ? "Show less" : "Show more";
  }
  if (t.id === "filter-btn") $("filter-pop").hidden = !$("filter-pop").hidden;
  const seg = t.closest(".seg");
  if (seg) {
    seg.querySelectorAll("button").forEach((b) => b.classList.toggle("on", b === t));
    filters[seg.dataset.group] = t.dataset.val;
    renderHistory();
  }
  if (t.id === "clear-filters") {
    $("q").value = ""; filters.dir = "all"; filters.device = ""; filters.sort = "new"; $("device-filter").value = "";
    document.querySelectorAll(".seg").forEach((sg) => sg.querySelectorAll("button").forEach((b, i) => b.classList.toggle("on", i === 0)));
    renderHistory();
  }
});
function confirmForget(peerId) {
  const name = state?.trusted.find((p) => p.id === peerId)?.name ?? "this device";
  const dlg = $("forget-dialog");
  $("forget-title").textContent = `Forget ${name}?`;
  dlg.onclose = () => { if (dlg.returnValue === "forget") invoke("forget_device", { peerId }); };
  dlg.returnValue = "";
  dlg.showModal();
}

// Drop log lines as they pass 24 hours old, even if nothing else changes.
setInterval(() => { if (state) render({ ...state, events: state.events.filter((e) => Date.now() - e.ts < 86400000) }); }, 60000);

// Close the filter popover on any click outside it.
document.addEventListener("mousedown", (e) => {
  if (!e.target.closest(".filter-wrap")) $("filter-pop").hidden = true;
});
$("q").addEventListener("input", renderHistory);
$("device-filter").addEventListener("change", (e) => { filters.device = e.target.value; renderHistory(); });

function sendDraft() {
  const text = $("draft").value;
  if (!text) return;
  invoke("send_text", { text });
  $("draft").value = "";
  autosize();
}
function autosize() {
  const d = $("draft");
  d.style.height = "auto";
  d.style.height = Math.min(d.scrollHeight, 140) + "px";
  $("send-text").disabled = !d.value;
}
$("draft").addEventListener("input", autosize);
$("draft").addEventListener("keydown", (e) => {
  if (e.key === "Enter" && (e.metaKey || e.ctrlKey)) { e.preventDefault(); sendDraft(); }
});

$("auto").addEventListener("change", (e) => invoke("set_auto_send", { enabled: e.target.checked }));

// Anonymous usage stats opt-out (see src-tauri/src/analytics.rs).
invoke("get_analytics_enabled").then((on) => ($("analytics").checked = on));
$("analytics").addEventListener("change", (e) => invoke("set_analytics_enabled", { enabled: e.target.checked }));

// Menu bar / tray panel: Esc hides it (unless a popover or dialog is open, which Esc closes first).
document.documentElement.classList.add(navigator.userAgent.includes("Mac") ? "mac" : "win");
document.addEventListener("keydown", (e) => {
  if (e.key !== "Escape" || e.defaultPrevented) return;
  if (document.querySelector("dialog[open]")) return;
  if (!$("filter-pop").hidden) { $("filter-pop").hidden = true; return; }
  invoke("hide_panel");
});

listen("state", (e) => render(e.payload));
invoke("get_state").then(render);
