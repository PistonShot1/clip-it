//! Persists this device's identity and the list of paired (trusted) devices
//! as JSON in the app data directory. The private key itself lives in the OS
//! credential store (macOS Keychain, Windows Credential Manager, Linux Secret
//! Service) via the `keyring` crate. If that store isn't available (e.g. a Linux
//! session without a Secret Service), it falls back to the JSON file, readable
//! only by the current user.

use std::{fs, path::PathBuf};

use base64::{engine::general_purpose::STANDARD as B64, Engine};
use serde::{Deserialize, Serialize};

use crate::crypto::Identity;

/// Keyring service name; the account is the device id.
const KEYRING_SERVICE: &str = "co.quantyr.clipit";

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct TrustedPeer {
    pub id: String,
    pub name: String,
    pub platform: String,
    #[serde(rename = "pub")]
    pub pub_key: String,
}

#[derive(Serialize, Deserialize, Default)]
struct StoreFile {
    id: String,
    name: String,
    /// Base64 private key. Only present when the OS credential store is unavailable
    /// (or in files written by older versions, which are migrated on load).
    #[serde(default, skip_serializing_if = "Option::is_none")]
    secret: Option<String>,
    #[serde(default)]
    trusted: Vec<TrustedPeer>,
    /// Known devices the user disconnected: not dialed, and turned away if they dial us.
    #[serde(default)]
    paused: Vec<String>,
    /// Connection log, newest first; entries older than a day are dropped.
    #[serde(default)]
    events: Vec<StoredEvent>,
    /// Clips older than this many days are deleted.
    #[serde(default = "default_retention_days")]
    retention_days: u32,
    /// Send each new copy to paired devices without being asked.
    #[serde(default = "default_auto_send")]
    auto_send: bool,
}

pub const DEFAULT_RETENTION_DAYS: u32 = 1;
pub const MAX_RETENTION_DAYS: u32 = 3650;

fn default_retention_days() -> u32 {
    DEFAULT_RETENTION_DAYS
}

fn default_auto_send() -> bool {
    true
}

#[derive(Serialize, Deserialize, Clone, Debug)]
pub struct StoredEvent {
    pub text: String,
    pub device: String,
    pub ts: i64,
}

pub struct Store {
    path: PathBuf,
    data: StoreFile,
}

impl Store {
    /// Loads the store, creating a fresh identity on first run.
    pub fn load(dir: PathBuf) -> (Self, Identity) {
        let _ = fs::create_dir_all(&dir);
        let path = dir.join("clipit.json");
        let existing: Option<StoreFile> = fs::read_to_string(&path)
            .ok()
            .and_then(|s| serde_json::from_str(&s).ok());

        if let Some(mut data) = existing {
            let from_file = data
                .secret
                .as_deref()
                .and_then(|s| B64.decode(s).ok())
                .and_then(|b| Identity::from_bytes(&b).ok());

            match (keyring_get(&data.id), from_file) {
                // Key is in the OS credential store. Drop any leftover plaintext copy.
                (Ok(Some(identity)), _) => {
                    let had_plaintext = data.secret.take().is_some();
                    let store = Self { path, data };
                    if had_plaintext {
                        store.save();
                    }
                    return (store, identity);
                }
                // Key only in the file (older version, or no credential store):
                // move it into the credential store if we can.
                (Ok(None), Some(identity)) => {
                    if keyring_set(&data.id, &identity) {
                        data.secret = None;
                    }
                    let store = Self { path, data };
                    store.save();
                    return (store, identity);
                }
                // The credential store refused us (locked, access denied...): don't
                // overwrite anything. Use the file's key if there is one, otherwise a
                // throwaway key for this session only.
                (Err(()), from_file) => {
                    let identity = from_file.unwrap_or_else(|| {
                        eprintln!("[clipit] using a temporary key for this session");
                        Identity::generate()
                    });
                    return (Self { path, data }, identity);
                }
                // Key lost (e.g. keychain item deleted): start over below.
                (Ok(None), None) => eprintln!("[clipit] private key not found; creating a new identity"),
            }
        }

        let identity = Identity::generate();
        let id = uuid::Uuid::new_v4().to_string().to_lowercase();
        let secret = if keyring_set(&id, &identity) { None } else { Some(B64.encode(identity.to_bytes())) };
        let data = StoreFile {
            id,
            name: default_device_name(),
            secret,
            retention_days: DEFAULT_RETENTION_DAYS,
            auto_send: default_auto_send(),
            ..Default::default()
        };
        let store = Self { path, data };
        store.save();
        (store, identity)
    }

    /// An in-memory store that never touches the credential store. Don't call anything that saves.
    #[cfg(test)]
    pub fn empty_for_test() -> Self {
        Self { path: PathBuf::new(), data: StoreFile::default() }
    }

    fn save(&self) {
        if let Ok(json) = serde_json::to_string_pretty(&self.data) {
            let _ = fs::write(&self.path, json);
            #[cfg(unix)]
            {
                use std::os::unix::fs::PermissionsExt;
                let _ = fs::set_permissions(&self.path, fs::Permissions::from_mode(0o600));
            }
        }
    }

    pub fn id(&self) -> &str {
        &self.data.id
    }

    pub fn name(&self) -> &str {
        &self.data.name
    }

    pub fn trusted(&self) -> Vec<TrustedPeer> {
        self.data.trusted.clone()
    }

    /// Trusted only if the id is known AND the public key matches the one we paired with.
    pub fn is_trusted(&self, id: &str, pub_key: &str) -> bool {
        self.data.trusted.iter().any(|p| p.id == id && p.pub_key == pub_key)
    }

    pub fn add_trusted(&mut self, peer: TrustedPeer) {
        self.data.trusted.retain(|p| p.id != peer.id);
        self.data.trusted.push(peer);
        self.save();
    }

    pub fn remove_trusted(&mut self, id: &str) {
        self.data.trusted.retain(|p| p.id != id);
        self.save();
    }

    pub fn paused(&self) -> Vec<String> {
        self.data.paused.clone()
    }

    pub fn set_paused(&mut self, id: &str, paused: bool) {
        self.data.paused.retain(|p| p != id);
        if paused {
            self.data.paused.push(id.to_string());
        }
        self.save();
    }

    pub fn events(&self) -> Vec<StoredEvent> {
        self.data.events.clone()
    }

    pub fn save_events(&mut self, events: Vec<StoredEvent>) {
        self.data.events = events;
        self.save();
    }

    /// Days a clip is kept, at least 1.
    pub fn retention_days(&self) -> u32 {
        self.data.retention_days.clamp(1, MAX_RETENTION_DAYS)
    }

    pub fn set_retention_days(&mut self, days: u32) {
        self.data.retention_days = days.clamp(1, MAX_RETENTION_DAYS);
        self.save();
    }

    pub fn auto_send(&self) -> bool {
        self.data.auto_send
    }

    pub fn set_auto_send(&mut self, enabled: bool) {
        self.data.auto_send = enabled;
        self.save();
    }
}

fn default_device_name() -> String {
    hostname::get()
        .ok()
        .and_then(|h| h.into_string().ok())
        .map(|h| h.split('.').next().unwrap_or("").to_string())
        .filter(|h| !h.is_empty())
        .unwrap_or_else(|| "Desktop".to_string())
}

/// Runs a keyring call on its own thread: the Linux Secret Service backend drives
/// its own async runtime, which must not be started from inside Tauri's.
fn on_keyring_thread<T: Send + 'static>(f: impl FnOnce() -> T + Send + 'static) -> Option<T> {
    std::thread::spawn(f).join().ok()
}

/// `Ok(None)`: no key stored (or no credential store on this system).
/// `Err(())`: a credential store exists but the read failed.
fn keyring_get(id: &str) -> Result<Option<Identity>, ()> {
    let id = id.to_string();
    match on_keyring_thread(move || keyring::Entry::new(KEYRING_SERVICE, &id)?.get_secret()) {
        Some(Ok(bytes)) => Ok(Identity::from_bytes(&bytes).ok()),
        Some(Err(keyring::Error::NoEntry)) => Ok(None),
        Some(Err(keyring::Error::PlatformFailure(e))) | Some(Err(keyring::Error::NoStorageAccess(e)))
            if cfg!(target_os = "linux") =>
        {
            // Typically: no Secret Service running. Fall back to the file.
            eprintln!("[clipit] credential store unavailable: {e}");
            Ok(None)
        }
        Some(Err(e)) => {
            eprintln!("[clipit] credential store read failed: {e}");
            Err(())
        }
        None => Err(()),
    }
}

/// Saves the key in the OS credential store. Returns false if that isn't possible.
fn keyring_set(id: &str, identity: &Identity) -> bool {
    let id = id.to_string();
    let bytes = identity.to_bytes();
    match on_keyring_thread(move || keyring::Entry::new(KEYRING_SERVICE, &id)?.set_secret(&bytes)) {
        Some(Ok(())) => true,
        Some(Err(e)) => {
            eprintln!("[clipit] credential store unavailable, keeping key in clipit.json: {e}");
            false
        }
        None => false,
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn auto_send_is_on_for_files_from_older_versions() {
        let data: StoreFile = serde_json::from_str(r#"{"id":"a","name":"Mac"}"#).unwrap();
        assert!(data.auto_send);
    }

    #[test]
    fn auto_send_off_survives_a_restart() {
        let path = std::env::temp_dir().join(format!("clipit-store-{}.json", uuid::Uuid::new_v4()));
        let mut store = Store { path: path.clone(), data: StoreFile::default() };
        store.set_auto_send(true);
        store.set_auto_send(false);
        let saved: StoreFile = serde_json::from_str(&fs::read_to_string(&path).unwrap()).unwrap();
        assert!(!saved.auto_send);
        let _ = fs::remove_file(&path);
    }
}
