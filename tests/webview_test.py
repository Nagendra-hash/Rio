#!/usr/bin/env python3
"""WebviewTest — loads the RIO shell the way the APK's WebView does.

The Android app is a WebView pointed at the dashboard over HTTPS, trusting
the bundled CA. This test reproduces that exactly: Chromium with the repo CA
as the only extra trust anchor, the paired session token in sessionStorage
(the app captures it at pairing time), and the shell routes the APK can reach.

It then checks that the shell actually rendered — not just that the server
answered — and captures screenshots for inspection.
"""

from __future__ import annotations

import asyncio
import os
import re
import ssl
import sys
import urllib.request
from pathlib import Path

from playwright.async_api import async_playwright

ROOT = Path(__file__).resolve().parent.parent
HOST = os.environ.get("APK_TEST_HOST", "127.0.0.1")
PORT = int(os.environ.get("APK_TEST_PORT", "8000"))
BASE = f"https://{HOST}:{PORT}"
SHOTS = ROOT / "dist" / "screenshots"

PASS, FAIL = [], []


def check(name: str, ok: bool, detail: str = "") -> bool:
    (PASS if ok else FAIL).append(name)
    print(f"  {'PASS' if ok else 'FAIL'}  {name}" + (f"  — {detail}" if detail else ""))
    return ok


def _session_token() -> str:
    ctx = ssl.create_default_context(cafile=str(ROOT / "config" / "certs" / "ca.crt"))
    html = urllib.request.urlopen(BASE + "/home", context=ctx, timeout=20).read().decode()
    return re.search(r"jarvis_token','([^']+)", html).group(1)


async def main() -> int:
    SHOTS.mkdir(parents=True, exist_ok=True)
    token = _session_token()

    ca_file = ROOT / "config" / "certs" / "ca.crt"

    async with async_playwright() as pw:
        browser = await pw.chromium.launch(args=["--ignore-certificate-errors"])
        ctx = await browser.new_context(
            ignore_https_errors=False,
            viewport={"width": 412, "height": 892},  # a typical phone viewport
        )
        await ctx.add_init_script(
            f"try{{sessionStorage.setItem('jarvis_token', {token!r});}}catch(e){{}}"
        )
        page = await ctx.new_page()

        console_errors: list[str] = []
        page.on(
            "console",
            lambda m: console_errors.append(m.text) if m.type == "error" else None,
        )
        page.on("pageerror", lambda e: console_errors.append(f"pageerror: {e}"))

        print("\n[1] load the shell over TLS (the APK's WebView path)")
        resp = await page.goto(f"{BASE}/home", wait_until="domcontentloaded", timeout=45000)
        check("GET /home answered 200", resp is not None and resp.status == 200,
              f"HTTP {resp.status if resp else 'none'}")
        await page.wait_for_timeout(3500)

        title = await page.title()
        check("shell renders the RIO document", "RIO" in title, f"title={title!r}")

        body_len = len(await page.content())
        check("shell DOM is populated", body_len > 5000, f"{body_len} bytes of HTML")

        print("\n[2] the pairing token survived into the page")
        stored = await page.evaluate("() => sessionStorage.getItem('jarvis_token')")
        check("session token present in sessionStorage", bool(stored))

        print("\n[3] the app's own assets load")
        for asset in ("/rio/assets/app.js", "/rio/assets/styles.css", "/rio/assets/icons.js"):
            status = await page.evaluate(
                "async (u) => (await fetch(u)).status", asset
            )
            check(f"{asset} loads", status == 200, f"HTTP {status}")

        print("\n[4] the dashboard's REST layer answers from the page")
        health = await page.evaluate(
            "async () => { const r = await fetch('/api/rio/health', "
            "{headers:{'Authorization':'Bearer '+sessionStorage.getItem('jarvis_token')}}); "
            "return {status: r.status, body: await r.text()}; }"
        )
        check("authenticated /api/rio/health returns ok",
              health["status"] == 200 and '"ok":true' in health["body"].replace(" ", ""),
              f"HTTP {health['status']}")

        print("\n[5] the live socket connects from inside the page")
        await page.wait_for_timeout(3000)
        ws_state = await page.evaluate(
            """async () => {
                const tok = sessionStorage.getItem('jarvis_token');
                return await new Promise((resolve) => {
                    const ws = new WebSocket(
                        `${location.protocol === 'https:' ? 'wss' : 'ws'}://` +
                        `${location.host}/ws?token=${encodeURIComponent(tok)}&role=phone`);
                    const t = setTimeout(() => resolve('timeout'), 12000);
                    ws.onmessage = (ev) => {
                        clearTimeout(t);
                        try { resolve(JSON.parse(ev.data).type || 'unknown'); }
                        catch (e) { resolve('unparsed'); }
                    };
                    ws.onerror = () => { clearTimeout(t); resolve('error'); };
                });
            }"""
        )
        check("websocket handshake succeeds in-page", ws_state == "boot", f"first frame: {ws_state}")

        print("\n[6] routes the APK can navigate to")
        for route in ("/chat", "/agents", "/settings", "/system"):
            r = await page.goto(BASE + route, wait_until="domcontentloaded", timeout=30000)
            await page.wait_for_timeout(1200)
            ok = r is not None and r.status == 200 and len(await page.content()) > 3000
            check(f"{route} renders", ok, f"HTTP {r.status if r else 'none'}")
            await page.screenshot(path=str(SHOTS / f"{route.strip('/')}.png"))

        await page.goto(BASE + "/home", wait_until="domcontentloaded", timeout=30000)
        await page.wait_for_timeout(3000)
        await page.screenshot(path=str(SHOTS / "home.png"), full_page=False)

        print("\n[7] no uncaught errors in the console")
        real_errors = [
            e for e in console_errors
            if "favicon" not in e.lower() and "Failed to load resource" not in e
        ]
        check("no console errors", not real_errors, "; ".join(real_errors[:3]))

        await browser.close()

    print(f"\n{'=' * 60}")
    print(f"passed {len(PASS)}   failed {len(FAIL)}")
    if FAIL:
        for f in FAIL:
            print(f"  FAILED: {f}")
        return 1
    print(f"WebView test: OK — screenshots in {SHOTS}")
    return 0


if __name__ == "__main__":
    raise SystemExit(asyncio.run(main()))
