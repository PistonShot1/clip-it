"""Reference implementation of the Clip It v1 crypto (see PROTOCOL.md).
Prints fixed test vectors that the Rust / Kotlin / Swift unit tests check against.
Requires: pip install cryptography
"""
import base64, hashlib, json
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.kdf.hkdf import HKDF
from cryptography.hazmat.primitives.ciphers.aead import AESGCM

A_ID, B_ID = "11111111-aaaa-4aaa-8aaa-aaaaaaaaaaaa", "22222222-bbbb-4bbb-8bbb-bbbbbbbbbbbb"
A_PRIV = bytes.fromhex("c9afa9d845ba75166b5c215767b1d6934e50c3db36e89b127b8a622b120f6721")
B_PRIV = bytes.fromhex("0f56db78ca460b055c500064824bed999a25aaf48ebb519ac201537b85479813")
NONCE = bytes.fromhex("000102030405060708090a0b")
PLAINTEXT = b'{"id":"clip-1","text":"hello from clip it","ts":1765080000000}'

def priv(b): return ec.derive_private_key(int.from_bytes(b, "big"), ec.SECP256R1())
def pub_b64(k): return base64.b64encode(k.public_key().public_bytes(serialization.Encoding.X962, serialization.PublicFormat.UncompressedPoint)).decode()

a, b = priv(A_PRIV), priv(B_PRIV)
shared = a.exchange(ec.ECDH(), b.public_key())
lo, hi = sorted([A_ID, B_ID])
key = HKDF(hashes.SHA256(), 32, f"{lo}|{hi}".encode(), b"clipit-v1-session").derive(shared)
pubs = {A_ID: pub_b64(a), B_ID: pub_b64(b)}
h = hashlib.sha256(base64.b64decode(pubs[lo]) + base64.b64decode(pubs[hi])).digest()
code = f"{int.from_bytes(h[:4], 'big') % 1_000_000:06d}"
ct = AESGCM(key).encrypt(NONCE, PLAINTEXT, b"clipit-v1")

print(json.dumps({
    "a_id": A_ID, "b_id": B_ID,
    "a_priv_hex": A_PRIV.hex(), "b_priv_hex": B_PRIV.hex(),
    "a_pub": pubs[A_ID], "b_pub": pubs[B_ID],
    "shared_hex": shared.hex(), "key_hex": key.hex(), "code": code,
    "nonce_b64": base64.b64encode(NONCE).decode(), "ct_b64": base64.b64encode(ct).decode(),
    "plaintext": PLAINTEXT.decode(),
}, indent=2))
