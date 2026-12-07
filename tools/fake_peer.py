"""A tiny command-line Clip It peer, for debugging any of the three apps.

    pip install websockets cryptography
    python fake_peer.py 192.168.1.20            # connect, pair, print received clips
    python fake_peer.py 192.168.1.20 --send "hi" # also send one clip once connected

On first run it creates ~/.clipit-fake-peer.json (its identity). Accept the pairing
code on the app; this script accepts automatically after printing the code.
"""
import argparse, asyncio, base64, hashlib, json, os, time, uuid
from pathlib import Path

import websockets
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
from cryptography.hazmat.primitives.kdf.hkdf import HKDF

PORT = 47823
AAD = b"clipit-v1"


def load_identity(path: Path):
    if path.exists():
        d = json.loads(path.read_text())
        key = ec.derive_private_key(int(d["priv"], 16), ec.SECP256R1())
        return d["id"], key
    key = ec.generate_private_key(ec.SECP256R1())
    pid = str(uuid.uuid4())
    path.write_text(json.dumps({"id": pid, "priv": format(key.private_numbers().private_value, "064x")}))
    return pid, key


def pub_b64(key):
    raw = key.public_key().public_bytes(serialization.Encoding.X962, serialization.PublicFormat.UncompressedPoint)
    return base64.b64encode(raw).decode()


def session_key(my_key, my_id, peer_id, peer_pub):
    peer = ec.EllipticCurvePublicKey.from_encoded_point(ec.SECP256R1(), base64.b64decode(peer_pub))
    shared = my_key.exchange(ec.ECDH(), peer)
    lo, hi = sorted([my_id, peer_id])
    return HKDF(hashes.SHA256(), 32, f"{lo}|{hi}".encode(), b"clipit-v1-session").derive(shared)


def pairing_code(my_id, my_pub, peer_id, peer_pub):
    a, b = (my_pub, peer_pub) if my_id < peer_id else (peer_pub, my_pub)
    h = hashlib.sha256(base64.b64decode(a) + base64.b64decode(b)).digest()
    return f"{int.from_bytes(h[:4], 'big') % 1_000_000:06d}"


async def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("host")
    ap.add_argument("--port", type=int, default=PORT)
    ap.add_argument("--send", help="text to send once the connection is ready")
    ap.add_argument("--identity", default=str(Path.home() / ".clipit-fake-peer.json"))
    ap.add_argument("--exit-after", type=float, default=0, help="seconds to stay connected (0 = forever)")
    args = ap.parse_args()

    my_id, my_key = load_identity(Path(args.identity))
    my_pub = pub_b64(my_key)
    print(f"[peer] my id {my_id}")

    async with websockets.connect(f"ws://{args.host}:{args.port}/") as ws:
        await ws.send(json.dumps({"type": "hello", "v": 1, "id": my_id, "name": "fake-peer", "platform": "desktop", "pub": my_pub}))
        key = None
        remote_accept = False
        sent = False
        deadline = time.time() + args.exit_after if args.exit_after else None
        while True:
            timeout = max(0.1, deadline - time.time()) if deadline else None
            try:
                raw = await asyncio.wait_for(ws.recv(), timeout)
            except asyncio.TimeoutError:
                break
            msg = json.loads(raw)
            t = msg.get("type")
            if t == "hello":
                key = session_key(my_key, my_id, msg["id"], msg["pub"])
                print(f"[peer] hello from {msg['name']} ({msg['platform']}) — pairing code {pairing_code(my_id, my_pub, msg['id'], msg['pub'])}")
                await ws.send(json.dumps({"type": "pair_accept"}))
            elif t == "pair_accept":
                remote_accept = True
                print("[peer] READY")
            elif t == "pair_reject":
                print("[peer] rejected"); return
            elif t == "clip" and key:
                plain = AESGCM(key).decrypt(base64.b64decode(msg["nonce"]), base64.b64decode(msg["ct"]), AAD)
                print(f"[peer] RECEIVED {json.loads(plain)['text']!r}")
            if remote_accept and key and args.send and not sent:
                nonce = os.urandom(12)
                body = json.dumps({"id": str(uuid.uuid4()), "text": args.send, "ts": int(time.time() * 1000)}).encode()
                ct = AESGCM(key).encrypt(nonce, body, AAD)
                await ws.send(json.dumps({"type": "clip", "nonce": base64.b64encode(nonce).decode(), "ct": base64.b64encode(ct).decode()}))
                print(f"[peer] SENT {args.send!r}")
                sent = True


if __name__ == "__main__":
    asyncio.run(main())
