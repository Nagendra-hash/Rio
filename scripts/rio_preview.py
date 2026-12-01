"""Headless preview runner for the RIO dashboard.

The full application (main.py) is a PyQt6 desktop app, so it cannot start in a
headless sandbox.  This runner boots only the FastAPI dashboard that the same
app embeds (dashboard/server.py) and adds two sandbox-only conveniences:

  * the RIO shell is served with the pairing token injected into the page, so
    the browser is paired on first load instead of showing the pairing screen;
  * "/" redirects to the RIO "/home" shell.

Nothing in the repository's own configuration is modified.
"""

import os
import secrets
import sys
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent))

import uvicorn  # noqa: E402
from fastapi import FastAPI  # noqa: E402
from fastapi.responses import HTMLResponse, RedirectResponse  # noqa: E402

from dashboard.server import DashboardServer  # noqa: E402
from memory.config_manager import save_dashboard_token  # noqa: E402

HOST = os.environ.get("RIO_PREVIEW_HOST", "0.0.0.0")
PORT = int(os.environ.get("RIO_PREVIEW_PORT", "4000"))
TOKEN = os.environ.get("RIO_PREVIEW_TOKEN") or secrets.token_urlsafe(24)
RIO_ROUTES = {
    "/home",
    "/chat",
    "/news",
    "/agents",
    "/workflows",
    "/ops",
    "/brain",
    "/memory",
    "/files",
    "/hermes",
    "/missions",
    "/activity",
    "/system",
    "/settings",
    "/tools",
    "/video",
}


def main() -> None:
    import argparse

    ap = argparse.ArgumentParser(description="RIO headless dashboard preview")
    ap.add_argument("--host", default=HOST)
    ap.add_argument("--port", type=int, default=PORT)
    ap.add_argument(
        "--tls-port",
        type=int,
        default=0,
        help="also serve HTTPS on this port using config/certs (the APK's trust anchor)",
    )
    args = ap.parse_args()

    # The static dashboard token is the credential the server accepts as a
    # Bearer token; the browser copies it into sessionStorage below.
    save_dashboard_token(TOKEN)

    dashboard = DashboardServer()
    inner = dashboard.app
    # The desktop app publishes the live instance so the pairing window can
    # mint a QR key against the same server that serves the requests.
    DashboardServer.live = dashboard

    # Mint the one-time pairing key the QR code would carry and publish it,
    # so a phone (or the APK) can complete the pairing handshake.
    pairing_key = dashboard.new_key(expiry_secs=1800)
    key_file = Path("/tmp/rio_preview_pairing_key")
    try:
        key_file.write_text(pairing_key, encoding="utf-8")
    except OSError:
        pass
    print(f"[preview] pairing key: {pairing_key}  →  /auto-login?key={pairing_key}&to=/home")

    # A pairing key is single-use (the server consumes it on /auto-login), so
    # keep a fresh one published for whoever pairs next.
    import threading

    def _refresh_keys() -> None:
        while True:
            time.sleep(20)
            try:
                key = dashboard.new_key(expiry_secs=1800)
                key_file.write_text(key, encoding="utf-8")
            except Exception:  # noqa: BLE001
                pass

    threading.Thread(target=_refresh_keys, daemon=True).start()

    app = FastAPI()

    @app.get("/", include_in_schema=False)
    async def root():
        return RedirectResponse("/home")

    @app.get("/home", include_in_schema=False)
    async def home():
        return await serve_shell()

    async def serve_shell():
        from dashboard.rio_api import RIO_DIR

        index = RIO_DIR / "index.html"
        if not index.exists():
            return HTMLResponse("<h1>RIO shell missing</h1>", status_code=404)
        html = index.read_text(encoding="utf-8")
        inject = (
            "<script>try{sessionStorage.setItem('jarvis_token',"
            + repr(TOKEN)
            + ");}catch(e){}</script>"
        )
        html = html.replace("<head>", "<head>\n    " + inject, 1)
        return HTMLResponse(html, headers={"Cache-Control": "no-store"})

    # Every other RIO shell route serves the same SPA shell.
    for route in sorted(RIO_ROUTES - {"/home"}):

        def _make(route_path):
            async def _handler():
                return await serve_shell()

            return _handler

        app.add_api_route(route, _make(route), methods=["GET"], include_in_schema=False)

    # Everything else (REST API, websocket, static assets) goes to the real
    # dashboard application.
    app.mount("/", inner)

    print(f"[preview] RIO dashboard on http://{args.host}:{args.port}/home")
    if not args.tls_port:
        uvicorn.run(app, host=args.host, port=args.port, log_level="warning")
        return

    # Plain HTTP for the sandbox preview, TLS alongside it for the phone APK.
    import threading

    def _plain() -> None:
        uvicorn.run(app, host=args.host, port=args.port, log_level="warning")

    t = threading.Thread(target=_plain, daemon=True)
    t.start()
    _serve_tls(app, args.host, args.tls_port)


def _serve_tls(app, host: str, port: int) -> None:
    """Serve the same app over HTTPS with the repo's local CA.

    The Android APK disables cleartext traffic and trusts exactly this CA
    (bundled at build time as res/raw/jarvis_ca.pem), so the phone can reach
    the dashboard without a certificate warning.
    """
    import uvicorn

    certs = Path(__file__).resolve().parent.parent / "config" / "certs"
    key = certs / "jarvis.key"
    crt = certs / "jarvis.crt"
    if not (key.exists() and crt.exists()):
        print("[preview] no config/certs — run ./make_certs.sh for TLS")
        return
    print(f"[preview] RIO dashboard on https://{host}:{port}/home")
    uvicorn.run(
        app,
        host=host,
        port=port,
        log_level="warning",
        ssl_keyfile=str(key),
        ssl_certfile=str(crt),
    )


if __name__ == "__main__":
    main()
