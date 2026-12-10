//! Anonymous usage analytics for the desktop app, sent to Google Analytics 4
//! (the same GA property as the Firebase mobile apps) with the Measurement Protocol.
//!
//! Why not Firebase directly: Firebase has no native SDK for a Rust/Tauri app, and the
//! Firebase JS SDK's Analytics needs cookies on an http(s) origin, which the
//! `tauri://localhost` webview isn't. The Measurement Protocol is a plain HTTPS POST,
//! works the same on macOS, Windows and Linux, and needs no extra webview permissions.
//!
//! Privacy rules, shared with the Android and iOS apps:
//! - Only event names and small enum-like values are sent (e.g. source = "auto",
//!   peer_platform = "android"). Never clipboard text, device names, peer ids or IPs.
//!   (GA itself sees the sender's IP to derive coarse location, and drops it; GA4
//!   doesn't log or store IP addresses.)
//! - `client_id` is a random UUID created on first run (and replaced on opt-out), unrelated to the sync identity.
//! - The user can turn analytics off in the app; then nothing is sent at all.
//!
//! Failure handling: analytics must never break the app. Bad or missing config, an
//! unreadable prefs file, no network, a failed thread spawn or even a panic inside this
//! module all end the same way: analytics is off and the app carries on.
//!
//! Config is baked in at compile time from `CLIPWARD_GA_MEASUREMENT_ID` and
//! `CLIPWARD_GA_API_SECRET` (CI sets both from GitHub secrets). If either is missing,
//! every call here is a no-op, so local builds never report anything.

use std::path::PathBuf;
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::mpsc::{self, Sender};
use std::sync::{Mutex, OnceLock};
use std::time::{Duration, SystemTime, UNIX_EPOCH};

use serde::{Deserialize, Serialize};
use serde_json::{json, Map, Value};

const MEASUREMENT_ID: Option<&str> = option_env!("CLIPWARD_GA_MEASUREMENT_ID");
const API_SECRET: Option<&str> = option_env!("CLIPWARD_GA_API_SECRET");

static GLOBAL: OnceLock<Analytics> = OnceLock::new();

/// Loads prefs and sends app_open. Call once at startup. Never panics: if setup fails,
/// [get] returns None and every analytics call is skipped.
pub fn init(data_dir: PathBuf) {
    match std::panic::catch_unwind(|| Analytics::load(data_dir)) {
        Ok(a) => {
            if GLOBAL.set(a).is_ok() {
                install_panic_hook();
            }
        }
        Err(_) => eprintln!("[clipit] analytics failed to start; analytics off"),
    }
}

/// Reports Rust panics as an `app_panic` event (Crashlytics has no Rust/Tauri SDK).
/// Only the panic's file name and line are sent, never the message (it could contain
/// clipboard text) or full paths (they contain the build machine's user name). Native
/// crashes (e.g. in the webview) aren't caught here. The previous hook still runs, so
/// panics behave exactly as before.
fn install_panic_hook() {
    let previous = std::panic::take_hook();
    std::panic::set_hook(Box::new(move |info| {
        // Never panic inside the panic hook.
        let _ = std::panic::catch_unwind(std::panic::AssertUnwindSafe(|| {
            if let Some(a) = get() {
                let location = info
                    .location()
                    .map(|l| {
                        let file = l.file().rsplit(['/', '\\']).next().unwrap_or("?");
                        format!("{file}:{}", l.line())
                    })
                    .unwrap_or_else(|| "unknown".into());
                let main = std::thread::current().name() == Some("main");
                a.send_now(
                    "app_panic",
                    &[("location", json!(location)), ("main_thread", json!(main))],
                );
            }
        }));
        previous(info);
    }));
}

/// Locks without panicking if another thread panicked while holding the lock.
fn lock<T>(m: &Mutex<T>) -> std::sync::MutexGuard<'_, T> {
    m.lock().unwrap_or_else(|e| e.into_inner())
}

/// Accepts only ids shaped like a GA4 measurement id (G-XXXXXXX) and a plausible secret,
/// so a bad CI value just turns analytics off instead of producing a broken URL.
fn valid_config(id: &str, secret: &str) -> bool {
    id.len() > 2
        && id.starts_with("G-")
        && id[2..].chars().all(|c| c.is_ascii_alphanumeric())
        && !secret.is_empty()
        && secret.chars().all(|c| c.is_ascii_alphanumeric() || c == '-' || c == '_')
}

/// The shared instance; None before [init].
pub fn get() -> Option<&'static Analytics> {
    GLOBAL.get()
}

#[derive(Serialize, Deserialize)]
struct Prefs {
    client_id: String,
    enabled: bool,
}

pub struct Analytics {
    path: PathBuf,
    client_id: Mutex<String>,
    enabled: AtomicBool,
    session_id: u64,
    /// None when analytics isn't configured in this build.
    tx: Option<Sender<Value>>,
    /// Measurement Protocol URL, for synchronous sends from the panic hook.
    url: Option<String>,
}

impl Analytics {
    fn load(data_dir: PathBuf) -> Self {
        let path = data_dir.join("analytics.json");
        let loaded: Option<Prefs> = std::fs::read(&path)
            .ok()
            .and_then(|b| serde_json::from_slice(&b).ok());
        let first_run = loaded.is_none();
        let prefs = loaded.unwrap_or_else(|| Prefs {
            client_id: uuid::Uuid::new_v4().to_string(),
            enabled: true,
        });

        let url = match (MEASUREMENT_ID, API_SECRET) {
            (Some(id), Some(secret)) if valid_config(id, secret) => Some(collect_url(id, secret)),
            _ => None,
        };
        if url.is_none() && MEASUREMENT_ID.is_some() && API_SECRET.is_some() {
            eprintln!("[clipit] analytics config looks invalid; analytics off");
        }
        let tx = url.clone().and_then(spawn_sender);
        let me = Self {
            path,
            client_id: Mutex::new(prefs.client_id),
            enabled: AtomicBool::new(prefs.enabled),
            session_id: SystemTime::now()
                .duration_since(UNIX_EPOCH)
                .map(|d| d.as_secs())
                .unwrap_or(0),
            tx,
            url,
        };
        if first_run {
            me.save();
            me.event("first_open", &[]);
        }
        me.event("app_open", &[]);
        me
    }

    pub fn is_enabled(&self) -> bool {
        self.enabled.load(Ordering::Relaxed)
    }

    pub fn set_enabled(&self, enabled: bool) {
        self.enabled.store(enabled, Ordering::Relaxed);
        if !enabled {
            // Like resetAnalyticsData() on mobile: a later opt-in starts as a new user.
            *lock(&self.client_id) = uuid::Uuid::new_v4().to_string();
        }
        self.save();
    }

    fn save(&self) {
        let prefs = Prefs {
            client_id: lock(&self.client_id).clone(),
            enabled: self.is_enabled(),
        };
        if let Some(dir) = self.path.parent() {
            let _ = std::fs::create_dir_all(dir);
        }
        if let Ok(b) = serde_json::to_vec_pretty(&prefs) {
            let _ = std::fs::write(&self.path, b);
        }
    }

    // ---- events (keep names and params identical across platforms) ----

    /// `source`: "auto" (copied with auto-send on) or "app" (Send now button).
    pub fn clip_sent(&self, source: &str, peer_count: usize) {
        self.event(
            "clip_sent",
            &[("source", json!(source)), ("peer_count", json!(peer_count))],
        );
    }

    pub fn clip_received(&self) {
        self.event("clip_received", &[]);
    }

    /// `peer_platform` is the protocol's platform tag ("android", "ios", ...).
    pub fn pair_success(&self, peer_platform: &str) {
        let p: String = peer_platform.chars().take(16).collect();
        self.event("pair_success", &[("peer_platform", json!(p))]);
    }

    pub fn pair_rejected(&self) {
        self.event("pair_rejected", &[]);
    }

    pub fn device_forgotten(&self) {
        self.event("device_forgotten", &[]);
    }

    pub fn auto_send_changed(&self, enabled: bool) {
        self.event(
            "auto_send_toggled",
            &[("enabled", json!(if enabled { "on" } else { "off" }))],
        );
    }

    fn event(&self, name: &str, params: &[(&str, Value)]) {
        let Some(tx) = &self.tx else { return };
        if let Some(body) = self.body(name, params) {
            let _ = tx.send(body);
        }
    }

    /// Posts right away on the calling thread (2 s timeout): used when the process may be
    /// about to exit, so the background sender might never get to it.
    fn send_now(&self, name: &str, params: &[(&str, Value)]) {
        let (Some(url), Some(body)) = (&self.url, self.body(name, params)) else { return };
        let _ = agent(Duration::from_secs(2))
            .post(url)
            .header("Content-Type", "application/json")
            .send(body.to_string());
    }

    /// The Measurement Protocol payload, or None if the user turned analytics off.
    fn body(&self, name: &str, params: &[(&str, Value)]) -> Option<Value> {
        if !self.is_enabled() {
            return None;
        }
        let mut p = Map::new();
        for (k, v) in params {
            p.insert((*k).into(), v.clone());
        }
        // Needed for GA to count sessions and active users.
        p.insert("session_id".into(), json!(self.session_id.to_string()));
        p.insert("engagement_time_msec".into(), json!(1));
        p.insert("os".into(), json!(std::env::consts::OS));
        p.insert("app_version".into(), json!(env!("CARGO_PKG_VERSION")));
        Some(json!({
            "client_id": *lock(&self.client_id),
            "non_personalized_ads": true,
            "events": [{ "name": name, "params": p }],
        }))
    }
}

fn collect_url(measurement_id: &str, api_secret: &str) -> String {
    format!("https://www.google-analytics.com/mp/collect?measurement_id={measurement_id}&api_secret={api_secret}")
}

fn agent(timeout: Duration) -> ureq::Agent {
    let tls = ureq::tls::TlsConfig::builder().provider(ureq::tls::TlsProvider::NativeTls).build();
    ureq::Agent::config_builder()
        .tls_config(tls)
        .timeout_global(Some(timeout))
        .build()
        .into()
}

/// One background thread posts events so the UI and sync never wait on the network.
/// Failures (offline, blocked) are dropped silently: analytics must never get in the way.
fn spawn_sender(url: String) -> Option<Sender<Value>> {
    let (tx, rx) = mpsc::channel::<Value>();
    // If the thread can't start, or later dies (a panic there stays in that thread), sends
    // just fail and are ignored.
    let spawned = std::thread::Builder::new()
        .name("analytics".into())
        .spawn(move || {
            let agent = agent(Duration::from_secs(10));
            while let Ok(body) = rx.recv() {
                let _ = agent
                    .post(&url)
                    .header("Content-Type", "application/json")
                    .send(body.to_string());
            }
        });
    match spawned {
        Ok(_) => Some(tx),
        Err(e) => {
            eprintln!("[clipit] analytics thread failed to start ({e}); analytics off");
            None
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn config_validation() {
        assert!(valid_config("G-ABC123XYZ", "aB3_x-9"));
        assert!(!valid_config("", "secret"));
        assert!(!valid_config("G-", "secret"));
        assert!(!valid_config("UA-1234-1", "secret"));
        assert!(!valid_config("G-ABC 123", "secret"));
        assert!(!valid_config("G-ABC123", ""));
        assert!(!valid_config("G-ABC123", "se&cret"));
    }

    fn temp_dir(name: &str) -> PathBuf {
        let d = std::env::temp_dir().join(format!("clipit-analytics-{name}-{}", uuid::Uuid::new_v4()));
        std::fs::create_dir_all(&d).unwrap();
        d
    }

    #[test]
    fn corrupt_prefs_file_does_not_panic() {
        let d = temp_dir("corrupt");
        std::fs::write(d.join("analytics.json"), b"{not json").unwrap();
        let a = Analytics::load(d.clone());
        assert!(a.is_enabled());
        a.clip_received(); // no-op without config, must not panic
        let _ = std::fs::remove_dir_all(d);
    }

    #[test]
    fn unwritable_data_dir_does_not_panic() {
        // A path under a regular file can't be created as a directory.
        let d = temp_dir("unwritable");
        let file = d.join("file");
        std::fs::write(&file, b"x").unwrap();
        let a = Analytics::load(file.join("sub"));
        a.set_enabled(false);
        assert!(!a.is_enabled());
        let _ = std::fs::remove_dir_all(d);
    }

    #[test]
    fn opt_out_is_remembered() {
        let d = temp_dir("optout");
        Analytics::load(d.clone()).set_enabled(false);
        assert!(!Analytics::load(d.clone()).is_enabled());
        let _ = std::fs::remove_dir_all(d);
    }
}
