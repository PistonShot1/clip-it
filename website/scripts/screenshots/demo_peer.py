"""Fills a phone app with demo content for screenshots.

Connects to a Clip It / Clipward app as a peer named like a real desktop
(default "MacBook Pro"), pairs, and sends a few clips, so the app shows a
"Connected" row and a populated Recent list. Reuses the crypto from
tools/fake_peer.py, so it speaks the same protocol (PROTOCOL.md).

    pip install websockets cryptography
    python demo_peer.py 127.0.0.1 --port 47823 --clip "first" --clip "second" --hold 20

The first time, the app shows a 6-digit code: tap Accept on the device. The
identity is kept in ~/.clipward-demo-peer.json, so later runs are trusted and
need no tap, as long as the app's data isn't wiped.
"""
import argparse, asyncio, base64, json, os, sys, time, uuid
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[3] / "tools"))
from fake_peer import AAD, PORT, load_identity, pairing_code, pub_b64, session_key  # noqa: E402

import websockets  # noqa: E402
from cryptography.hazmat.primitives.ciphers.aead import AESGCM  # noqa: E402

DEFAULT_CLIPS = [
    "INV-2026-0412",
    "Meet at Level 3, room Orchid. Bring the HDMI adapter.",
    "git checkout -b landing-page",
]


async def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("host")
    ap.add_argument("--port", type=int, default=PORT)
    ap.add_argument("--name", default="MacBook Pro")
    ap.add_argument("--platform", default="macos")
    ap.add_argument("--clip", action="append", help="clip to send (repeatable, sent in order); default: three demo clips")
    ap.add_argument("--gap", type=float, default=1.0, help="seconds between clips")
    ap.add_argument("--follow", help="after the clips, also send each line appended to this file while holding")
    ap.add_argument("--hold", type=float, default=15, help="seconds to stay connected after the last clip")
    ap.add_argument("--pair-timeout", type=float, default=120, help="seconds to wait for Accept on the device")
    ap.add_argument("--identity", default=str(Path.home() / ".clipward-demo-peer.json"))
    args = ap.parse_args()
    clips = [] if args.follow and not args.clip else args.clip or DEFAULT_CLIPS

    my_id, my_key = load_identity(Path(args.identity))
    my_pub = pub_b64(my_key)

    async with websockets.connect(f"ws://{args.host}:{args.port}/") as ws:
        await ws.send(json.dumps({"type": "hello", "v": 1, "id": my_id, "name": args.name, "platform": args.platform, "pub": my_pub}))
        key, ready = None, False
        deadline = time.time() + args.pair_timeout
        while not ready:
            try:
                raw = await asyncio.wait_for(ws.recv(), max(0.1, deadline - time.time()))
            except asyncio.TimeoutError:
                sys.exit("demo_peer: nobody tapped Accept in time")
            msg = json.loads(raw)
            if msg.get("type") == "hello":
                key = session_key(my_key, my_id, msg["id"], msg["pub"])
                code = pairing_code(my_id, my_pub, msg["id"], msg["pub"])
                print(f"demo_peer: connected to {msg['name']}. If the app asks, the code is {code}: tap Accept.", flush=True)
                await ws.send(json.dumps({"type": "pair_accept"}))
            elif msg.get("type") == "pair_accept":
                ready = True
            elif msg.get("type") == "pair_reject":
                sys.exit("demo_peer: pairing rejected")
        print("demo_peer: paired", flush=True)

        async def send(text):
            nonce = os.urandom(12)
            body = json.dumps({"id": str(uuid.uuid4()), "text": text, "ts": int(time.time() * 1000)}).encode()
            ct = AESGCM(key).encrypt(nonce, body, AAD)
            await ws.send(json.dumps({"type": "clip", "nonce": base64.b64encode(nonce).decode(), "ct": base64.b64encode(ct).decode()}))
            print(f"demo_peer: sent {text!r}", flush=True)

        for text in clips:
            await asyncio.sleep(args.gap)
            await send(text)

        follow, seen = Path(args.follow) if args.follow else None, 0
        end = time.time() + args.hold
        while time.time() < end:
            if follow and follow.exists():
                lines = follow.read_text().splitlines()
                for text in lines[seen:]:
                    await send(text)
                seen = len(lines)
            try:
                await asyncio.wait_for(ws.recv(), max(0.1, min(0.5, end - time.time())))
            except asyncio.TimeoutError:
                pass


if __name__ == "__main__":
    asyncio.run(main())
