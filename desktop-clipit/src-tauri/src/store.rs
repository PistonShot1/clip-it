//! Persists this device's identity and the list of paired (trusted) devices
//! as JSON in the app data directory.

use std::{fs, path::PathBuf};

use base64::{engine::general_purpose::STANDARD as B64, Engine};
use serde::{Deserialize, Serialize};

use crate::crypto::Identity;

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
    secret: String,
    #[serde(default)]
    trusted: Vec<TrustedPeer>,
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

        if let Some(data) = existing {
            if let Some(identity) = B64.decode(&data.secret).ok().and_then(|b| Identity::from_bytes(&b).ok()) {
                return (Self { path, data }, identity);
            }
        }

        let identity = Identity::generate();
        let data = StoreFile {
            id: uuid::Uuid::new_v4().to_string().to_lowercase(),
            name: default_device_name(),
            secret: B64.encode(identity.to_bytes()),
            trusted: vec![],
        };
        let store = Self { path, data };
        store.save();
        (store, identity)
    }

    fn save(&self) {
        if let Ok(json) = serde_json::to_string_pretty(&self.data) {
            let _ = fs::write(&self.path, json);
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
}

fn default_device_name() -> String {
    hostname::get()
        .ok()
        .and_then(|h| h.into_string().ok())
        .map(|h| h.split('.').next().unwrap_or("").to_string())
        .filter(|h| !h.is_empty())
        .unwrap_or_else(|| "Desktop".to_string())
}
