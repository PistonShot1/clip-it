// Test helper: runs JavaScript in the installed app's panel, or takes a picture of it, through
// WebView2's debugging port (test-msix.ps1 turns that on for the test machine only).
//   node panel.mjs eval "<expression>"     prints the result as JSON
//   node panel.mjs shot <file.png> [light|dark]
const [mode, arg, theme] = process.argv.slice(2);
const pages = await (await fetch("http://127.0.0.1:9222/json")).json();
const page = pages.find((p) => p.type === "page");
if (!page) throw new Error("the panel isn't open: " + JSON.stringify(pages));
const ws = new WebSocket(page.webSocketDebuggerUrl);
await new Promise((ok, bad) => { ws.onopen = ok; ws.onerror = bad; });
let id = 0;
const call = (method, params) => new Promise((ok, bad) => {
  const me = ++id;
  const timer = setTimeout(() => bad(new Error(`${method} timed out`)), 20000);
  ws.addEventListener("message", (e) => {
    const m = JSON.parse(e.data);
    if (m.id !== me) return;
    clearTimeout(timer);
    m.error ? bad(new Error(m.error.message)) : ok(m.result);
  });
  ws.send(JSON.stringify({ id: me, method, params }));
});
if (mode === "eval") {
  const r = await call("Runtime.evaluate", { expression: arg, awaitPromise: true, returnByValue: true });
  if (r.exceptionDetails) throw new Error(r.exceptionDetails.exception?.description ?? r.exceptionDetails.text);
  console.log(JSON.stringify(r.result.value ?? null));
} else {
  const { writeFileSync } = await import("node:fs");
  await call("Emulation.setEmulatedMedia", { features: [{ name: "prefers-color-scheme", value: theme ?? "light" }] });
  await call("Emulation.setDeviceMetricsOverride", { width: 400, height: 600, deviceScaleFactor: 3, mobile: false });
  await new Promise((r) => setTimeout(r, 400));
  const r = await call("Page.captureScreenshot", { format: "png" });
  await call("Emulation.clearDeviceMetricsOverride", {});
  writeFileSync(arg, Buffer.from(r.data, "base64"));
}
ws.close();
