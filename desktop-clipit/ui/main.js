const { invoke } = window.__TAURI__.core;
const { listen } = window.__TAURI__.event;

const STATUS_LABEL = {
  handshaking: "Connecting…",
  needs_approval: "Confirm code",
  waiting_for_peer: "Waiting for other device",
  ready: "Connected",
};
const ARROW = { in: "↓ from", out: "↑ to", info: "•" };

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

  $("history").innerHTML = s.history.length
    ? s.history.map((h) => `<div class="card"><div class="muted">${ARROW[h.direction]} ${esc(h.device)} · ${new Date(h.ts).toLocaleTimeString()}</div>${h.direction === "info" ? `<div>${esc(h.text)}</div>` : `<div class="clip">${esc(h.text)}</div>`}</div>`).join("")
    : empty("Copy something to send it to your paired devices.");
}

document.addEventListener("click", (e) => {
  const t = e.target.closest("button");
  if (!t) return;
  if (t.dataset.accept) invoke("accept_pair", { connId: Number(t.dataset.accept) });
  if (t.dataset.reject) invoke("reject_pair", { connId: Number(t.dataset.reject) });
  if (t.dataset.forget) invoke("forget_device", { peerId: t.dataset.forget });
  if (t.id === "send") invoke("send_clipboard_now");
});
$("auto").addEventListener("change", (e) => invoke("set_auto_send", { enabled: e.target.checked }));

listen("state", (e) => render(e.payload));
invoke("get_state").then(render);
