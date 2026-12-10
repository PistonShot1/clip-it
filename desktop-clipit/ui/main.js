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

function render(s) {
  $("me").textContent = `${s.me.name} · port ${s.me.port} · id ${s.me.id.slice(0, 8)}`;
  $("auto").checked = s.autoSend;

  $("connections").innerHTML = s.connections.length
    ? s.connections.map((c) => `
      <div class="card">
        <div class="row">
          <div><div class="name">${esc(c.name ?? c.addr)}</div><div class="muted">${esc(c.platform ?? "")} ${esc(c.addr)}</div></div>
          <span class="pill ${c.status}">${STATUS_LABEL[c.status] ?? c.status}</span>
        </div>
        ${c.status === "needs_approval" ? `
          <div class="muted">Make sure the same code shows on the other device:</div>
          <div class="code">${esc(c.code)}</div>
          <div class="actions">
            <button class="danger" data-reject="${c.connId}">Reject</button>
            <button class="primary" style="width:auto" data-accept="${c.connId}">Accept</button>
          </div>` : ""}
      </div>`).join("")
    : empty("No connections yet. Open Clip It on another device on the same Wi-Fi.");

  $("discovered").innerHTML = s.discovered.length
    ? s.discovered.map((d) => `<div class="card row"><div><div class="name">${esc(d.name)}</div><div class="muted">${esc(d.platform)} · ${esc(d.addrs.join(", "))}</div></div></div>`).join("")
    : empty("Searching…");

  $("trusted").innerHTML = s.trusted.length
    ? s.trusted.map((t) => `<div class="card row"><div><div class="name">${esc(t.name)}</div><div class="muted">${esc(t.platform)} · ${esc(t.id.slice(0, 8))}</div></div><button class="danger" data-forget="${esc(t.id)}">Forget</button></div>`).join("")
    : empty("None yet.");

  const clips = s.history.filter((h) => h.direction !== "info");
  const events = s.history.filter((h) => h.direction === "info");
  $("history").innerHTML = clips.length ? renderClips(clips) : empty("Nothing yet. Copy something to send it to your paired devices.");
  $("events").innerHTML = events.length
    ? events.map((h) => `<div class="event"><span class="event-text">${esc(h.text)}</span><span class="muted">${esc(h.device)} · ${timeOf(h.ts)}</span></div>`).join("")
    : empty("No connection events yet.");

  // Pairing needs the user's attention even while they're looking at clips.
  const pending = s.connections.filter((c) => c.status === "needs_approval").length;
  const badge = $("devices-badge");
  badge.hidden = pending === 0;
  badge.textContent = pending;
  if (pending > lastPending) showTab("devices");
  lastPending = pending;
}

let lastPending = 0;

const timeOf = (ts) => new Date(ts).toLocaleTimeString([], { hour: "numeric", minute: "2-digit" });

function dayLabel(ts) {
  const d = new Date(ts), today = new Date();
  const yesterday = new Date(today); yesterday.setDate(today.getDate() - 1);
  if (d.toDateString() === today.toDateString()) return "Today";
  if (d.toDateString() === yesterday.toDateString()) return "Yesterday";
  return d.toLocaleDateString([], { weekday: "short", month: "short", day: "numeric" });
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
        </div>
        <div class="clip">${esc(h.text)}</div>
      </article>`;
  }
  return out;
}

function showTab(name) {
  document.querySelectorAll(".tabs [data-tab]").forEach((b) => b.classList.toggle("active", b.dataset.tab === name));
  document.querySelectorAll("main.tab").forEach((m) => (m.hidden = m.id !== `tab-${name}`));
}

document.addEventListener("click", (e) => {
  const t = e.target.closest("button");
  if (!t) return;
  if (t.dataset.tab) showTab(t.dataset.tab);
  if (t.dataset.accept) invoke("accept_pair", { connId: Number(t.dataset.accept) });
  if (t.dataset.reject) invoke("reject_pair", { connId: Number(t.dataset.reject) });
  if (t.dataset.forget) invoke("forget_device", { peerId: t.dataset.forget });
  if (t.id === "send") invoke("send_clipboard_now");
});
$("auto").addEventListener("change", (e) => invoke("set_auto_send", { enabled: e.target.checked }));

listen("state", (e) => render(e.payload));
invoke("get_state").then(render);
