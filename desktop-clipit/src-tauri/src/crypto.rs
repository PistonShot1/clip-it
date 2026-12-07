//! Crypto primitives for protocol v1 (see PROTOCOL.md).
//! P-256 ECDH -> HKDF-SHA256 -> AES-256-GCM, plus the 6-digit pairing code.
#![allow(deprecated)] // generic-array 0.14 helpers used by the RustCrypto 0.10 crates

use aes_gcm::{
    aead::{Aead, KeyInit, Payload},
    Aes256Gcm, Nonce,
};
use anyhow::{anyhow, Result};
use base64::{engine::general_purpose::STANDARD as B64, Engine};
use hkdf::Hkdf;
use p256::{ecdh::diffie_hellman, elliptic_curve::sec1::ToEncodedPoint, PublicKey, SecretKey};
use rand::RngCore;
use sha2::{Digest, Sha256};

pub const AAD: &[u8] = b"clipit-v1";
pub const HKDF_INFO: &[u8] = b"clipit-v1-session";

pub struct Identity {
    secret: SecretKey,
}

impl Identity {
    pub fn generate() -> Self {
        Self { secret: SecretKey::random(&mut rand::rngs::OsRng) }
    }

    pub fn from_bytes(bytes: &[u8]) -> Result<Self> {
        Ok(Self { secret: SecretKey::from_slice(bytes)? })
    }

    pub fn to_bytes(&self) -> Vec<u8> {
        self.secret.to_bytes().to_vec()
    }

    /// Uncompressed SEC1 public key, base64.
    pub fn public_b64(&self) -> String {
        B64.encode(self.secret.public_key().to_encoded_point(false).as_bytes())
    }
}

fn ordered<'a>(my_id: &'a str, a: &'a str, peer_id: &'a str, b: &'a str) -> (&'a str, &'a str, &'a str, &'a str) {
    if my_id < peer_id {
        (my_id, a, peer_id, b)
    } else {
        (peer_id, b, my_id, a)
    }
}

/// Symmetric session key shared with one peer.
pub fn derive_key(me: &Identity, my_id: &str, peer_id: &str, peer_pub_b64: &str) -> Result<[u8; 32]> {
    let peer_pub = PublicKey::from_sec1_bytes(&B64.decode(peer_pub_b64)?)?;
    let shared = diffie_hellman(me.secret.to_nonzero_scalar(), peer_pub.as_affine());
    let (lo, _, hi, _) = ordered(my_id, "", peer_id, "");
    let salt = format!("{lo}|{hi}");
    let hk = Hkdf::<Sha256>::new(Some(salt.as_bytes()), shared.raw_secret_bytes().as_slice());
    let mut okm = [0u8; 32];
    hk.expand(HKDF_INFO, &mut okm).map_err(|_| anyhow!("hkdf expand failed"))?;
    Ok(okm)
}

/// 6-digit short authentication string both users compare while pairing.
pub fn pairing_code(my_id: &str, my_pub_b64: &str, peer_id: &str, peer_pub_b64: &str) -> Result<String> {
    let (_, a, _, b) = ordered(my_id, my_pub_b64, peer_id, peer_pub_b64);
    let mut h = Sha256::new();
    h.update(B64.decode(a)?);
    h.update(B64.decode(b)?);
    let d = h.finalize();
    let n = u32::from_be_bytes([d[0], d[1], d[2], d[3]]) % 1_000_000;
    Ok(format!("{n:06}"))
}

/// Returns (nonce_b64, ciphertext_with_tag_b64).
pub fn seal(key: &[u8; 32], plaintext: &[u8]) -> Result<(String, String)> {
    let cipher = Aes256Gcm::new_from_slice(key)?;
    let mut nonce = [0u8; 12];
    rand::rngs::OsRng.fill_bytes(&mut nonce);
    let ct = cipher
        .encrypt(Nonce::from_slice(&nonce), Payload { msg: plaintext, aad: AAD })
        .map_err(|_| anyhow!("encrypt failed"))?;
    Ok((B64.encode(nonce), B64.encode(ct)))
}

pub fn open(key: &[u8; 32], nonce_b64: &str, ct_b64: &str) -> Result<Vec<u8>> {
    let cipher = Aes256Gcm::new_from_slice(key)?;
    let nonce = B64.decode(nonce_b64)?;
    if nonce.len() != 12 {
        return Err(anyhow!("bad nonce"));
    }
    let ct = B64.decode(ct_b64)?;
    cipher
        .decrypt(Nonce::from_slice(&nonce), Payload { msg: &ct, aad: AAD })
        .map_err(|_| anyhow!("decrypt failed"))
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn both_sides_agree() {
        let a = Identity::generate();
        let b = Identity::generate();
        let (ida, idb) = ("aaaa-1", "bbbb-2");
        let ka = derive_key(&a, ida, idb, &b.public_b64()).unwrap();
        let kb = derive_key(&b, idb, ida, &a.public_b64()).unwrap();
        assert_eq!(ka, kb);
        let ca = pairing_code(ida, &a.public_b64(), idb, &b.public_b64()).unwrap();
        let cb = pairing_code(idb, &b.public_b64(), ida, &a.public_b64()).unwrap();
        assert_eq!(ca, cb);
        let (n, c) = seal(&ka, b"hello").unwrap();
        assert_eq!(open(&kb, &n, &c).unwrap(), b"hello");
    }

    /// Fixed vectors from tools/test_vectors.py — the Kotlin and Swift tests use the same ones.
    #[test]
    fn matches_reference_vectors() {
        let hex = |s: &str| (0..s.len()).step_by(2).map(|i| u8::from_str_radix(&s[i..i + 2], 16).unwrap()).collect::<Vec<u8>>();
        let a_id = "11111111-aaaa-4aaa-8aaa-aaaaaaaaaaaa";
        let b_id = "22222222-bbbb-4bbb-8bbb-bbbbbbbbbbbb";
        let a = Identity::from_bytes(&hex("c9afa9d845ba75166b5c215767b1d6934e50c3db36e89b127b8a622b120f6721")).unwrap();
        let b = Identity::from_bytes(&hex("0f56db78ca460b055c500064824bed999a25aaf48ebb519ac201537b85479813")).unwrap();
        assert_eq!(a.public_b64(), "BGD+1LolWp0xyWHrdMY1bWjASbiSO2H6bOZpYi5g8p+2eQP+EAi4vJmkGunpVii8ZPLxsgwtfp9Rd6PClNRGIpk=");
        assert_eq!(b.public_b64(), "BOJm3f3BJmjbMNTKPo93SUMsQWBE8tK4wQvz1AEq7/qKv6hkBKLp/+Z9R8WH73qXp/RWuGO00Cz8aSiXOrWxyzk=");
        let key = derive_key(&b, b_id, a_id, &a.public_b64()).unwrap();
        assert_eq!(key.to_vec(), hex("6ed41c176ac8601354432d50b000327f761213401b1e3c5629fbcda7c08c7285"));
        assert_eq!(pairing_code(a_id, &a.public_b64(), b_id, &b.public_b64()).unwrap(), "409611");
        let plain = open(&key, "AAECAwQFBgcICQoL", "mlaXO+G9MMkF+4C+Cp5MEYFwrQl+0/75Wwu0F73NlGQLHRhPCd5k3m4edg5Uhm4v+7M4Yw1Xk4kuIrNpYhLMbcrQCmwfONFtnyIAi9d1").unwrap();
        assert_eq!(plain, br#"{"id":"clip-1","text":"hello from clip it","ts":1765080000000}"#.to_vec());
    }
}
