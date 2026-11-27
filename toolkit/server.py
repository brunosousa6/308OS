"""Interface web local do 308 OS Toolkit (http.server, somente 127.0.0.1)."""
from __future__ import annotations

import json
import threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, urlparse

from . import backup, firmware, inspector, recovery
from .device import BlockedCommand, DeviceManager, make_backend
from .vehicle import SimulatedProvider

WEB = Path(__file__).resolve().parent / "web"
ROOT = Path(__file__).resolve().parent.parent


class App:
    def __init__(self, simulate: bool, serial: str | None = None, vehicle=None) -> None:
        self.backend = make_backend(simulate, serial)
        self.dm = DeviceManager(self.backend)
        self.vehicle = vehicle if vehicle is not None else SimulatedProvider()   # vehicle = ElmObdProvider (--obd-replay/--obd-host)
        self.lock = threading.Lock()

    def status(self) -> dict:
        # qualquer fonte simulada (backend ADB ou veículo: SimulatedProvider/replay) liga a faixa SIMULADO
        transport = getattr(self.vehicle, "transport", None)
        vehicle_sim = getattr(transport, "simulated", True) if transport is not None else isinstance(self.vehicle, SimulatedProvider)
        return {"simulated": bool(self.backend.simulated or vehicle_sim), "device_simulated": self.backend.simulated,
                "vehicle_simulated": bool(vehicle_sim), "serial": self.backend.serial, "version": "0.1.0"}

    def route(self, method: str, path: str, query: dict, body: dict) -> tuple[int, dict | str]:
        b = self.backend
        if path == "/api/status":
            return 200, self.status()
        if path == "/api/devices":
            return 200, {"simulated": b.simulated, "devices": b.devices()}
        if path == "/api/connect" and method == "POST":
            return 200, b.connect(body.get("ip", ""), int(body.get("port", 5555)))
        if path == "/api/device":
            return 200, self.dm.identify()
        if path == "/api/inspect":
            part = query.get("part", ["full"])[0]
            fn = {"partitions": inspector.partitions, "kernel": inspector.kernel, "apps": inspector.apps,
                  "libraries": inspector.libraries, "security": inspector.security, "full": inspector.full}.get(part)
            if not fn:
                return 404, {"error": "parte desconhecida"}
            return 200, fn(b)
        if path == "/api/backups":
            return 200, {"backups": backup.catalog()}
        if path == "/api/backups/verify" and method == "POST":
            p = (backup.BACKUPS / body.get("name", "")).resolve()
            if not str(p).startswith(str(backup.BACKUPS.resolve())) or not p.is_dir():
                return 400, {"error": "backup inválido"}
            return 200, backup.verify(p)
        if path == "/api/firmware/identify":
            p = Path(query.get("path", [""])[0])
            if not p.exists():
                return 404, {"error": "arquivo não encontrado"}
            info = firmware.identify(p)
            info.pop("zip_entries", None)
            return 200, info
        if path == "/api/firmware/catalog":
            return 200, {"markdown": (ROOT / "docs" / "firmware" / "FIRMWARE_CATALOG.md").read_text(encoding="utf-8")}
        if path == "/api/recovery":
            return 200, {"markdown": recovery.instructions(), "procedures": recovery.PROCEDURES}
        if path == "/api/vehicle":
            with self.lock:
                return 200, self.vehicle.snapshot()
        return 404, {"error": "rota desconhecida"}


def make_handler(app: App):
    class H(BaseHTTPRequestHandler):
        def log_message(self, fmt, *args):  # silencioso
            pass

        def _send(self, code: int, payload, ctype="application/json; charset=utf-8"):
            data = payload if isinstance(payload, bytes) else (
                json.dumps(payload, ensure_ascii=False, default=str).encode() if not isinstance(payload, str) else payload.encode())
            self.send_response(code)
            self.send_header("Content-Type", ctype)
            self.send_header("Content-Length", str(len(data)))
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            self.wfile.write(data)

        def _handle(self, method: str):
            u = urlparse(self.path)
            if not u.path.startswith("/api/"):
                name = "index.html" if u.path in ("/", "") else u.path.lstrip("/")
                f = (WEB / name).resolve()
                if not str(f).startswith(str(WEB.resolve())) or not f.is_file():
                    return self._send(404, {"error": "não encontrado"})
                ctype = {"html": "text/html", "js": "text/javascript", "css": "text/css"}.get(f.suffix[1:], "application/octet-stream")
                return self._send(200, f.read_bytes(), ctype + "; charset=utf-8")
            body = {}
            if method == "POST":
                n = int(self.headers.get("Content-Length") or 0)
                if n:
                    body = json.loads(self.rfile.read(n) or b"{}")
            try:
                code, payload = app.route(method, u.path, parse_qs(u.query), body)
            except BlockedCommand as ex:
                code, payload = 403, {"error": str(ex)}
            except Exception as ex:  # noqa: BLE001
                code, payload = 500, {"error": f"{type(ex).__name__}: {ex}"}
            self._send(code, payload)

        def do_GET(self):
            self._handle("GET")

        def do_POST(self):
            self._handle("POST")
    return H


def serve(simulate: bool, port: int = 8308, serial: str | None = None, open_browser: bool = True, vehicle=None) -> None:
    app = App(simulate, serial, vehicle)
    httpd = ThreadingHTTPServer(("127.0.0.1", port), make_handler(app))
    url = f"http://127.0.0.1:{port}/"
    print(f"308 OS Toolkit em {url} ({'SIMULAÇÃO' if simulate else 'ADB real'}) — Ctrl+C para sair")
    if open_browser:
        import webbrowser
        webbrowser.open(url)
    try:
        httpd.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        httpd.server_close()
        if hasattr(app.vehicle, "close"):
            app.vehicle.close()
