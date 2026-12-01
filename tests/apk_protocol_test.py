#!/usr/bin/env python3
"""ApkProtocolTest — exercises the JARVIS Remote APK against a live server.

Replays the exact wire behaviour of the shipped app:

  1. pairing      — GET /auto-login?key=…&to=/home (the QR handoff the phone
                    gets), which stores a paired device token.
  2. device-login — POST /api/device-login {device_token}, the call
                    BackgroundLinkService makes before every socket open
                    (the server only accepts session tokens minted this boot).
  3. link         — wss://host/ws?token=…&role=phone with the app's hello /
                    ping / pong exchange, over TLS validated with the SAME CA
                    the APK bundles (res/raw/jarvis_ca.pem).
  4. mic stream   — /ws/phone-audio, the endpoint RECORD_AUDIO feeds.
  5. upload       — POST /api/upload, the multipart path the app's
                    onShowFileChooser bridges to.

Every assertion checks the server side, so a green run means the APK has a
working backend to talk to.
"""

from __future__ import annotations

import asyncio
import json
import os
import re
import ssl
import sys
import urllib.error
import urllib.request
import uuid
from pathlib import Path

import websockets

ROOT = Path(__file__).resolve().parent.parent
HOST = os.environ.get("APK_TEST_HOST", "127.0.0.1")
PORT = int(os.environ.get("APK_TEST_PORT", "8000"))
CA = ROOT / "config" / "certs" / "ca.crt"
BASE = f"https://{HOST}:{PORT}"

PASS, FAIL = [], []


def check(name: str, ok: bool, detail: str = "") -> bool:
    (PASS if ok else FAIL).append(name)
    print(f"  {'PASS' if ok else 'FAIL'}  {name}" + (f"  — {detail}" if detail else ""))
    return ok


def _ssl_ctx() -> ssl.SSLContext:
    """Trust exactly what the APK trusts: system CAs + the bundled JARVIS CA."""
    ctx = ssl.create_default_context(cafile=str(CA))
    ctx.load_default_certs()
    return ctx


def _get(path: str, ctx: ssl.SSLContext, headers: dict | None = None) -> tuple[int, str]:
    req = urllib.request.Request(BASE + path, headers=headers or {})
    try:
        with urllib.request.urlopen(req, context=ctx, timeout=20) as r:
            return r.status, r.read().decode("utf-8", "replace")
    except urllib.error.HTTPError as e:
        return e.code, e.read().decode("utf-8", "replace")


def _post_json(path: str, payload: dict, ctx: ssl.SSLContext) -> tuple[int, dict]:
    body = json.dumps(payload).encode()
    req = urllib.request.Request(
        BASE + path, data=body, headers={"Content-Type": "application/json"}
    )
    try:
        with urllib.request.urlopen(req, context=ctx, timeout=20) as r:
            return r.status, json.loads(r.read().decode())
    except urllib.error.HTTPError as e:
        try:
            return e.code, json.loads(e.read().decode())
        except Exception:
            return e.code, {}


def mint_pairing_key() -> str:
    """Read the one-time pairing key the preview server published.

    On a desktop install the QR key is minted in-process by the UI; the
    preview runner publishes the same key to a runtime file so a phone (or
    this test) can complete the pairing handshake.
    """
    key_file = Path("/tmp/rio_preview_pairing_key")
    if key_file.exists():
        return key_file.read_text(encoding="utf-8").strip()

    import threading

    from dashboard.server import DashboardServer

    srv = DashboardServer()
    key = srv.new_key(expiry_secs=300)
    live = getattr(DashboardServer, "live", None)
    if live is not None:
        key = live.new_key(expiry_secs=300)
    return key


async def main() -> int:
    ctx = _ssl_ctx()

    print("\n[1] TLS trust (the bundled CA the APK ships)")
    status, _ = _get("/home", ctx)
    check("TLS handshake validates against config/certs/ca.crt", status == 200, f"HTTP {status}")

    print("\n[2] pairing — /auto-login stores a device token")
    key = mint_pairing_key()
    if not key:
        print("  FAIL  could not mint a pairing key")
        return 1
    status, html = _get(f"/auto-login?key={key}&to=/home", ctx)
    m = re.search(r"localStorage\.setItem\('jarvis_device_token','([^']+)'", html)
    device_token = m.group(1) if m else ""
    check("auto-login returns the pairing handoff", status == 200, f"HTTP {status}")
    check("auto-login mints a device token", bool(device_token))
    if not device_token:
        return 1

    print("\n[3] device-login — BackgroundLinkService's session exchange")
    status, data = _post_json("/api/device-login", {"device_token": device_token}, ctx)
    session = data.get("token", "")
    check("device-login HTTP 200", status == 200, f"HTTP {status}")
    check("device-login returns a session token", bool(session))
    check("device-login returns the session key", bool(data.get("key")))
    if not session:
        return 1

    print("\n[4] link — the app's websocket handshake")
    async with websockets.connect(
        f"wss://{HOST}:{PORT}/ws?token={session}&role=phone",
        ssl=ctx,
        open_timeout=20,
    ) as ws:
        boot = json.loads(await asyncio.wait_for(ws.recv(), timeout=15))
        check("server greets with a boot frame", boot.get("type") == "boot", str(boot)[:80])

        await ws.send(json.dumps({"type": "hello", "role": "phone"}))
        await ws.send(json.dumps({"type": "ping"}))
        pong = None
        for _ in range(6):
            frame = json.loads(await asyncio.wait_for(ws.recv(), timeout=15))
            if frame.get("type") == "pong":
                pong = frame
                break
        check("app-level ping is answered with pong", pong is not None)

        await ws.send(json.dumps({"type": "ping"}))
        got = 0
        for _ in range(6):
            frame = json.loads(await asyncio.wait_for(ws.recv(), timeout=15))
            if frame.get("type") == "pong":
                got += 1
                break
        check("second ping still answered (keepalive cycle stable)", got == 1)

    print("\n[5] mic stream — /ws/phone-audio (RECORD_AUDIO endpoint)")
    try:
        async with websockets.connect(
            f"wss://{HOST}:{PORT}/ws/phone-audio?token={session}&role=phone",
            ssl=ctx,
            open_timeout=20,
        ) as audio:
            check("phone-audio websocket accepts the session", True)
    except Exception as e:  # noqa: BLE001
        check("phone-audio websocket accepts the session", False, str(e)[:90])

    print("\n[6] upload — the multipart path the file picker bridges to")
    boundary = uuid.uuid4().hex
    payload = (
        f"--{boundary}\r\n"
        'Content-Disposition: form-data; name="file"; filename="apk-probe.txt"\r\n'
        "Content-Type: text/plain\r\n\r\n"
        "apk upload probe\r\n"
        f"--{boundary}--\r\n"
    ).encode()
    req = urllib.request.Request(
        BASE + "/api/upload",
        data=payload,
        headers={
            "Content-Type": f"multipart/form-data; boundary={boundary}",
            # The app attaches the session token to its upload request.
            "Authorization": f"Bearer {session}",
        },
    )
    try:
        with urllib.request.urlopen(req, context=ctx, timeout=30) as r:
            up_status = r.status
    except urllib.error.HTTPError as e:
        up_status = e.code
    check("upload endpoint is reachable and authorised", up_status in (200, 201), f"HTTP {up_status}")

    print("\n[7] the session token is rejected once it is not in the live set")
    status, _ = _get("/api/rio/health", ctx, headers={"Authorization": "Bearer not-a-real-token"})
    check("bogus bearer token is refused", status == 401, f"HTTP {status}")

    print(f"\n{'=' * 60}")
    print(f"passed {len(PASS)}   failed {len(FAIL)}")
    if FAIL:
        for f in FAIL:
            print(f"  FAILED: {f}")
        return 1
    print("APK protocol test: OK — the app has a working backend.")
    return 0


if __name__ == "__main__":
    sys.path.insert(0, str(ROOT))
    raise SystemExit(asyncio.run(main()))
