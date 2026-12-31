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
const empty = (msg) => `<p class="note">${msg}</p>`;
const icon = (name, cls = "") => `<svg class="${cls}" aria-hidden="true"><use href="#i-${name}"/></svg>`;

const PLATFORMS = {
  ios: ["phone", "iPhone or iPad"], android: ["phone", "Android"], macos: ["laptop", "Mac"], mac: ["laptop", "Mac"],
  windows: ["desktop", "Windows"], linux: ["desktop", "Linux"], desktop: ["desktop", "Computer"],
};
const platformOf = (p) => PLATFORMS[(p ?? "").toLowerCase()] ?? ["desktop", p ?? ""];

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

function render(s) {
  state = s;
  const ready = s.connections.filter((c) => c.status === "ready").map((c) => c.name ?? c.addr);
  $("me").textContent = ready.length ? `Connected to ${ready.join(", ")}` : "No device connected";
  $("me-dot").className = ready.length ? "dot ok" : "dot";
  $("auto").checked = s.autoSend;

  const known = knownRows(s);
  setHtml("known", known.length
    ? `<div class="group">${known.map((k) => `
      <div class="row" data-device="${esc(k.id)}">
        ${icon(platformOf(k.platform)[0], "device-icon")}
        <div class="grow"><div class="name ellipsis">${esc(k.name)}</div><small>${KNOWN_LABEL[k.status]}</small></div>
        ${k.status === "disconnected" ? `<button data-connect="${esc(k.id)}">Connect</button>` : ""}
        <button class="icon" data-device-menu="${esc(k.id)}" title="More" aria-label="More for ${esc(k.name)}" aria-haspopup="menu">${icon("more")}</button>
      </div>`).join("")}</div>`
    : empty("Devices you pair with show up here and reconnect on their own."));

  const unknown = unknownRows(s);
  setHtml("unknown", (unknown.length
    ? `<div class="group">${unknown.map((u) => {
      const c = u.conn;
      const pairing = c?.status === "needs_approval";
      const right = !c ? `<button class="primary" data-pair="${esc(u.id)}">Pair</button>`
        : pairing ? "" : `<small>${STATUS_LABEL[c.status] ?? c.status}</small>`;
      return `
      <div>
        <div class="row">
          ${icon(platformOf(u.platform)[0], "device-icon")}
          <div class="grow"><div class="name ellipsis">${esc(u.name)}</div><small>${pairing ? `Does this code match the one on ${esc(u.name)}?` : esc(platformOf(u.platform)[1])}</small></div>
          ${right}
        </div>
        ${pairing ? `<div class="pairing">
          <div class="code" aria-label="${esc([...String(c.code)].join(" "))}">${esc(String(c.code).replace(/^(\d{3})(\d{3})$/, "$1 $2"))}</div>
          <div class="actions"><button data-reject="${c.connId}">Cancel</button><button class="primary" data-accept="${c.connId}">Pair</button></div>
        </div>` : ""}
      </div>`;
    }).join("")}</div>` : "") + empty("Looking for devices on this Wi-Fi. Open Clipward on another device to pair it."));

  renderHistory();

  $("events-count").textContent = `Last 24 hours, ${s.events.length} ${s.events.length === 1 ? "event" : "events"}`;
  renderEvents();
  renderRetention();

  // Pairing needs the user's attention even while they're looking at clips.
  const pending = s.connections.filter((c) => c.status === "needs_approval").length;
  const badge = $("devices-badge");
  badge.hidden = pending === 0;
  badge.textContent = pending;
  if (pending > lastPending) {
    showView("devices");
    // The panel hides when it loses focus; bring it back so the code can be confirmed.
    invoke("show_panel");
  }
  lastPending = pending;
}

let state = null;

const rendered = new Map();
/** Only touches the page when something changed, so focus and scrolling survive state updates. */
function setHtml(id, html) {
  const el = $(id);
  if (rendered.get(id) === html) return;
  rendered.set(id, html);
  // Rebuilding the list drops keyboard focus: put it back on the same button.
  const f = el.contains(document.activeElement) ? Object.entries(document.activeElement.dataset)[0] : null;
  el.innerHTML = html;
  if (f) [...el.querySelectorAll("button")].find((b) => b.dataset[f[0]] === f[1])?.focus();
}

// ---------- connection log: virtualized, only the lines in view are rendered ----------

const LINE_H = 20, LINE_OVERSCAN = 10;
let eventsKey = "";

function renderEvents() {
  const ev = state?.events ?? [];
  const inner = $("events-inner");
  if (!ev.length) {
    inner.style.height = "";
    inner.style.paddingTop = "";
    inner.innerHTML = `<div class="log-line"><span class="t">No events yet</span></div>`;
    eventsKey = "";
    return;
  }
  const body = $("events");
  const first = Math.max(0, Math.floor(body.scrollTop / LINE_H) - LINE_OVERSCAN);
  const last = Math.min(ev.length, Math.ceil((body.scrollTop + (body.clientHeight || LINE_H * 15)) / LINE_H) + LINE_OVERSCAN);
  const key = `${ev.length}:${ev[0].ts}:${first}:${last}`;
  if (key === eventsKey) return;
  eventsKey = key;
  inner.style.height = `${ev.length * LINE_H}px`;
  inner.style.paddingTop = `${first * LINE_H}px`;
  inner.style.boxSizing = "border-box";
  inner.innerHTML = ev.slice(first, last).map((e) =>
    `<div class="log-line"><span class="t">${clockOf(e.ts)}</span> <span>${esc(e.device)}</span> <span class="${eventClass(e.text)}">${esc(e.text)}</span></div>`).join("");
}
$("events").addEventListener("scroll", renderEvents, { passive: true });

// ---------- clip retention ----------

const RETENTION_PRESETS = [1, 7, 30];
let customRetention = false; // "Custom…" was picked and no number saved yet

function renderRetention() {
  const days = state?.retentionDays ?? 1;
  const custom = customRetention || !RETENTION_PRESETS.includes(days);
  $("retention").value = custom ? "custom" : String(days);
  $("retention-custom").hidden = !custom;
  if (document.activeElement !== $("retention-days")) $("retention-days").value = days;
}

function saveRetention(value) {
  const days = Math.round(Number(value));
  if (!Number.isFinite(days) || days < 1) { toast("Enter 1 to 3650 days"); renderRetention(); return; }
  invoke("set_retention_days", { days: Math.min(days, 3650) });
}
$("retention").addEventListener("change", (e) => {
  customRetention = e.target.value === "custom";
  if (customRetention) { renderRetention(); $("retention-days").select(); } else { $("retention-custom").hidden = true; saveRetention(e.target.value); }
});
$("retention-days").addEventListener("change", (e) => saveRetention(e.target.value));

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
// Clips are rendered a page at a time; more load as the list's end scrolls into view.
const PAGE = 10;
let pageCount = PAGE;
let listKey = "";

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
  $("result-head").hidden = !searching;
  $("clips-head").textContent = `${shown.length} of ${all.length} clips`;

  const devices = [...new Set(all.flatMap((h) => h.device.split(", ")))].sort();
  const sel = $("device-filter");
  const opts = `<option value="">Any device</option>` + devices.map((d) => `<option value="${esc(d)}">${esc(d)}</option>`).join("");
  if (sel.dataset.opts !== opts) { sel.innerHTML = opts; sel.dataset.opts = opts; sel.value = filters.device; }

  // A new search, filter or sort starts again from the first page.
  const key = `${$("q").value.trim()}|${filters.dir}|${filters.device}|${filters.sort}`;
  if (key !== listKey) { listKey = key; pageCount = PAGE; }
  const page = shown.slice(0, pageCount);

  setHtml("history", !all.length ? empty("Nothing yet. Type above, or copy something to send it to your paired devices.")
    : !shown.length ? empty("No clips match.")
    : renderClips(page));
  const more = $("history-more");
  more.hidden = shown.length <= page.length;
  more.textContent = `Showing ${page.length} of ${shown.length}. Scroll for more.`;
  // Re-observe so a page that doesn't fill the view still pulls in the next one.
  moreObserver.unobserve(more);
  moreObserver.observe(more);
}

// Load the next page when the end of the list scrolls into view.
const moreObserver = new IntersectionObserver((entries) => {
  if (!entries.some((e) => e.isIntersecting) || !state) return;
  if (pageCount >= shownClips().length) return;
  pageCount += PAGE;
  renderHistory();
}, { root: $("view-clips"), rootMargin: "0px 0px 200px 0px" });

function renderClips(clips) {
  let out = "", day = null;
  for (const h of clips) {
    const label = dayLabel(h.ts);
    if (label !== day) { out += `${day ? "</div>" : ""}<h2>${label}</h2><div class="group">`; day = label; }
    const incoming = h.direction === "in";
    out += `
      <article class="clip-row" data-clip="${esc(h.id)}">
        <div class="clip-meta">
          ${icon(incoming ? "in" : "out")}
          <span class="ellipsis">${incoming ? "From" : "To"} <strong>${esc(h.device)}</strong></span>
          <span class="time">${timeOf(h.ts)}</span>
          <button class="icon" data-copy="${esc(h.id)}" title="Copy" aria-label="Copy">${icon("copy")}</button>
          <button class="icon" data-clip-menu="${esc(h.id)}" title="More" aria-label="More" aria-haspopup="menu">${icon("more")}</button>
        </div>
        <div class="clip">${esc(h.text)}</div>
        ${h.text.length > 280 || h.text.split("\n").length > 6 ? `<button class="link more" data-more>Show more</button>` : ""}
      </article>`;
  }
  return out + (day ? "</div>" : "");
}

// ---------- views: Clips and Devices are tabs; Settings and the log open over them ----------

let view = "clips", lastTab = "clips";

function showView(name) {
  if (name === "back") name = lastTab;
  view = name;
  const isTab = name === "clips" || name === "devices";
  if (isTab) lastTab = name;
  closePopovers();
  $("main-bar").hidden = !isTab;
  document.querySelectorAll("main.view").forEach((m) => (m.hidden = m.id !== `view-${name}`));
  document.querySelectorAll('[role="tab"]').forEach((b) => {
    b.setAttribute("aria-selected", b.dataset.view === name);
    b.tabIndex = b.dataset.view === name ? 0 : -1;
  });
  if (name === "log") { eventsKey = ""; renderEvents(); }
  if (name === "settings") { customRetention = false; renderRetention(); }
  if (!isTab) $(`${name}-title`).focus();
}

// Left and right arrows move between the tabs.
document.querySelector('[role="tablist"]').addEventListener("keydown", (e) => {
  if (e.key !== "ArrowLeft" && e.key !== "ArrowRight") return;
  showView(view === "clips" ? "devices" : "clips");
  $(`tab-btn-${view}`).focus();
});

// ---------- menus ----------

let menuOpener = null;

function setFilterOpen(open) {
  $("filter-pop").hidden = !open;
  $("filter-btn").setAttribute("aria-expanded", open);
}
function closePopovers() { setFilterOpen(false); closeMenu(); }
function closeMenu() { $("menu").hidden = true; menuOpener = null; }

/** `at` is the button that opened it, or a mouse event for a right click. */
function openMenu(at, items) {
  closePopovers();
  const menu = $("menu");
  menu.replaceChildren(...items.filter(Boolean).map(({ label, run, danger }) => {
    const b = document.createElement("button");
    b.type = "button";
    b.setAttribute("role", "menuitem");
    b.textContent = label;
    if (danger) b.className = "danger";
    b.addEventListener("click", (e) => { e.stopPropagation(); closeMenu(); run(); });
    return b;
  }));
  menu.hidden = false;
  const r = at instanceof Element ? at.getBoundingClientRect() : { right: at.clientX + menu.offsetWidth, top: at.clientY, bottom: at.clientY };
  menuOpener = at instanceof Element ? at : null;
  const below = r.bottom + 4;
  menu.style.left = `${Math.max(8, Math.min(r.right - menu.offsetWidth, innerWidth - menu.offsetWidth - 8))}px`;
  menu.style.top = `${below + menu.offsetHeight > innerHeight - 8 ? Math.max(8, r.top - menu.offsetHeight - 4) : below}px`;
  menu.firstElementChild.focus();
}
$("menu").addEventListener("keydown", (e) => {
  const step = { ArrowDown: 1, ArrowUp: -1 }[e.key];
  if (!step) return;
  e.preventDefault();
  const all = [...$("menu").children];
  all[(all.indexOf(document.activeElement) + step + all.length) % all.length].focus();
});

function clipMenu(id) {
  const h = state?.history.find((x) => x.id === id);
  return h && [
    { label: "Copy", run: () => { invoke("copy_text", { text: h.text }); toast("Copied"); } },
    { label: "Send Again", run: () => invoke("send_text", { text: h.text }) },
    { label: "Delete", danger: true, run: () => invoke("delete_clip", { id }) },
  ];
}
function deviceMenu(id) {
  const k = state && knownRows(state).find((x) => x.id === id);
  return k && [
    (k.status === "connected" || k.status === "connecting") && { label: "Disconnect", run: () => invoke("disconnect_device", { peerId: id }) },
    k.status === "disconnected" && { label: "Connect", run: () => invoke("connect_device", { peerId: id }) },
    { label: "Forget…", danger: true, run: () => confirmForget(id) },
  ];
}
document.addEventListener("contextmenu", (e) => {
  // Text fields and selected text keep the system's own menu.
  if (e.target.closest("textarea, input") || String(getSelection())) return;
  e.preventDefault();
  const clip = e.target.closest("[data-clip]"), device = e.target.closest("[data-device]");
  const items = clip ? clipMenu(clip.dataset.clip) : device ? deviceMenu(device.dataset.device) : null;
  if (items) openMenu(e, items);
});

document.addEventListener("click", (e) => {
  const t = e.target.closest("button");
  if (!t) return;
  if (t.dataset.view) showView(t.dataset.view);
  if (t.dataset.accept) invoke("accept_pair", { connId: Number(t.dataset.accept) });
  if (t.dataset.reject) invoke("reject_pair", { connId: Number(t.dataset.reject) });
  if (t.dataset.pair) invoke("pair_device", { peerId: t.dataset.pair });
  if (t.dataset.connect) invoke("connect_device", { peerId: t.dataset.connect });
  if (t.dataset.disconnect) invoke("disconnect_device", { peerId: t.dataset.disconnect });
  const opener = t === menuOpener;
  if (opener) closeMenu();
  else if (t.dataset.deviceMenu) { const m = deviceMenu(t.dataset.deviceMenu); if (m) openMenu(t, m); }
  else if (t.dataset.clipMenu) { const m = clipMenu(t.dataset.clipMenu); if (m) openMenu(t, m); }
  if (t.id === "send") invoke("send_clipboard_now");
  if (t.id === "send-text") sendDraft();
  if (t.dataset.copy) {
    const h = state?.history.find((x) => x.id === t.dataset.copy);
    if (h) {
      invoke("copy_text", { text: h.text });
      t.classList.add("done");
      t.innerHTML = icon("check");
      setTimeout(() => { t.classList.remove("done"); t.innerHTML = icon("copy"); }, 1200);
    }
  }
  if (t.id === "clear-history") confirmClear();
  if (t.hasAttribute("data-more")) {
    const clip = t.previousElementSibling;
    clip.classList.toggle("open");
    t.textContent = clip.classList.contains("open") ? "Show less" : "Show more";
  }
  if (t.id === "filter-btn") setFilterOpen($("filter-pop").hidden);
  const seg = t.closest(".seg[data-group]");
  if (seg) {
    seg.querySelectorAll("button").forEach((b) => b.setAttribute("aria-pressed", b === t));
    filters[seg.dataset.group] = t.dataset.val;
    renderHistory();
  }
  if (t.id === "clear-filters") {
    $("q").value = ""; filters.dir = "all"; filters.device = ""; filters.sort = "new"; $("device-filter").value = "";
    document.querySelectorAll(".seg[data-group]").forEach((sg) => sg.querySelectorAll("button").forEach((b, i) => b.setAttribute("aria-pressed", i === 0)));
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

function confirmClear() {
  const dlg = $("clear-dialog");
  dlg.onclose = () => { if (dlg.returnValue === "clear") invoke("clear_history"); };
  dlg.returnValue = "";
  dlg.showModal();
}

let toastTimer;
function toast(text) {
  $("toast").textContent = text;
  $("toast").classList.add("on");
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => $("toast").classList.remove("on"), 4000);
}

// Drop log lines as they pass 24 hours old, even if nothing else changes.
setInterval(() => { if (state) render({ ...state, events: state.events.filter((e) => Date.now() - e.ts < 86400000) }); }, 60000);

// Close menus on any click outside them. A click on the button that opened one closes it above.
document.addEventListener("mousedown", (e) => {
  if (!e.target.closest(".filter-wrap")) setFilterOpen(false);
  if (!e.target.closest("#menu") && !(menuOpener && menuOpener.contains(e.target))) closeMenu();
});
$("view-clips").addEventListener("scroll", closeMenu, { passive: true });
$("q").addEventListener("input", renderHistory);
$("device-filter").addEventListener("change", (e) => { filters.device = e.target.value; renderHistory(); });

async function sendDraft() {
  const text = $("draft").value;
  if (!text) return;
  // Keep the draft when it reached no one, so it can be sent again.
  const sent = await invoke("send_text", { text });
  if (sent > 0 && $("draft").value === text) { $("draft").value = ""; autosize(); }
}
function autosize() {
  const d = $("draft");
  d.style.height = "auto";
  d.style.height = Math.min(d.scrollHeight, 140) + "px";
  // One button at a time: send the clipboard while the field is empty, or what's typed in it.
  $("send-text").hidden = !d.value;
  $("send").hidden = !!d.value;
}
$("draft").addEventListener("input", autosize);
$("draft").addEventListener("keydown", (e) => {
  // Enter sends; Shift+Enter adds a new line. Skip while an IME is composing (e.g. CJK input).
  if (e.key === "Enter" && !e.shiftKey && !e.isComposing && e.keyCode !== 229) { e.preventDefault(); sendDraft(); }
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
  if (!$("menu").hidden) { const o = menuOpener; closeMenu(); o?.focus(); return; }
  if (!$("filter-pop").hidden) { setFilterOpen(false); $("filter-btn").focus(); return; }
  if (view === "settings") return showView("back");
  if (view === "log") return showView("devices");
  invoke("hide_panel");
});

// ⌘, opens Settings and ⌘F searches, as in other Mac apps (Ctrl on Windows and Linux).
document.addEventListener("keydown", (e) => {
  if (!(e.metaKey || e.ctrlKey) || document.querySelector("dialog[open]")) return;
  if (e.key === ",") { e.preventDefault(); showView("settings"); }
  if (e.key === "f") { e.preventDefault(); showView("clips"); $("q").select(); }
});
listen("open-settings", () => showView("settings"));

// "Open at login": null where the system doesn't offer it, and the row stays hidden.
async function renderLogin() {
  const on = await invoke("get_open_at_login");
  $("login-group").hidden = on == null;
  $("login").checked = !!on;
}
renderLogin();
$("login").addEventListener("change", async (e) => {
  const ok = await invoke("set_open_at_login", { enabled: e.target.checked });
  if (!ok) {
    toast(navigator.userAgent.includes("Windows")
      ? "Couldn't change this. Check Settings > Apps > Startup."
      : "Couldn't change this. Check Login Items in System Settings.");
  }
  renderLogin();
});

listen("notice", (e) => toast(e.payload));
listen("state", (e) => render(e.payload));
invoke("get_state").then(render);
