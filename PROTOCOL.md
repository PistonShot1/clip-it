# Clip It — LAN protocol v1

All three apps (desktop/Tauri, Android/Kotlin, iOS/Swift) speak this protocol, so any
pair of them can sync. LAN only: no server, nothing leaves your network.

## 1. Discovery — mDNS / DNS-SD

| Field         | Value                                   |
|---------------|-----------------------------------------|
| Service type  | `_clipit._tcp` (`_clipit._tcp.local.`)  |
| Port          | `47823` (TCP)                           |
| TXT `id`      | device id — lowercase UUID v4           |
| TXT `name`    | human readable device name              |
| TXT `platform`| `desktop` \| `android` \| `ios`         |

Every device advertises itself **and** browses for others. A device ignores its own `id`.

## 2. Transport — WebSocket

Every device runs a WebSocket server on port `47823` (path `/`). When a device discovers
a peer it is not already connected to, it opens a client connection to `ws://<ip>:47823/`.
All application frames are **UTF-8 JSON text frames**.

### Duplicate connections

Two devices may dial each other at the same moment. After both `hello`s have been
exchanged, if a device holds two connections to the same peer it keeps **the connection
that was initiated by the device with the lexicographically smaller id** and closes the
other. Both sides apply the same rule, so they agree without negotiation.

Devices retry connecting to discovered-but-not-connected peers every 5 seconds.

## 3. Identity & crypto

* Each device has a long-term **P-256 (secp256r1)** key pair, created on first launch.
* Public keys are sent as **uncompressed SEC1** points (`0x04 || X || Y`, 65 bytes),
  base64 (standard alphabet, with padding).

### Session key (per device pair)

```
shared  = ECDH(my_private, peer_public)            // 32-byte X coordinate
lo, hi  = sort([my_id, peer_id])                    // plain string compare (ids are lowercase ASCII)
salt    = UTF8(lo + "|" + hi)
key     = HKDF-SHA256(ikm = shared, salt = salt, info = UTF8("clipit-v1-session"), L = 32)
```

### Encryption

* **AES-256-GCM**, random 12-byte nonce per message, 16-byte tag appended to the ciphertext.
* AAD = `UTF8("clipit-v1")`.

### Pairing code (short authentication string)

```
a, b  = public key bytes of the device with the smaller id, then the larger id
h     = SHA-256(a || b)
code  = (big-endian uint32 of h[0..4]) mod 1_000_000, zero-padded to 6 digits
```

Both screens show the same 6 digits. The user checks they match and taps **Accept** on
both devices. This stops a man-in-the-middle on the LAN from swapping keys.

## 4. Messages

```jsonc
// first frame both sides send
{"type":"hello","v":1,"id":"<uuid>","name":"Nanda's MacBook","platform":"desktop","pub":"<base64 SEC1>"}

// "I trust you" — sent automatically after hello if the peer is already paired
// (same id AND same public key), or after the user taps Accept
{"type":"pair_accept"}

// user tapped Reject — the sender closes the socket right after
{"type":"pair_reject"}

// a clipboard item
{"type":"clip","nonce":"<base64 12 bytes>","ct":"<base64 ciphertext||tag>"}
```

Decrypted `clip` plaintext (UTF-8 JSON):

```json
{"id":"<uuid of this clip>","text":"hello world","ts":1765080000000}
```

### Connection states

| State              | Meaning                                                    |
|--------------------|------------------------------------------------------------|
| `handshaking`      | socket open, no `hello` yet                                |
| `needs_approval`   | peer unknown to us — show the code, wait for Accept/Reject |
| `waiting_for_peer` | we trust them, they haven't sent `pair_accept` yet         |
| `ready`            | both sides trust each other → clips flow                   |

A device sends `clip` only on `ready` connections and accepts `clip` only from peers it
trusts. Received clip ids are remembered so an item is never applied twice.

### Echo prevention

When a device writes a received clip to its clipboard, it records that text as
"last seen", so its own clipboard watcher does not send it back out.

## 5. Known limits of v1

* Text only (no images/files yet).
* Long-term keys only (no forward secrecy). Fine for a LAN MVP; a v2 could add an
  ephemeral ECDH per connection.
* Same network only. Phones on mobile data won't see the desktop (relay = later).
