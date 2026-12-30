"""Short-lived preview for the Samsung Internet app. No SDK or external service."""
import argparse
import io
import ipaddress
import os
from pathlib import Path
import re
import secrets
import subprocess
import time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer


ROOT = Path(__file__).resolve().parent / "web"
WEBAPIS = b'<script src="$WEBAPIS/webapis/webapis.js"></script>'
FILES = {"index.html", "app.css", "app.js", "data.js", "player.js", "vault.js",
         "locales.js", "live.js", "library.js", "device.js", "playback.js", "editor.js", "updates.js", "hub.js", "live.css", "library.css", "device.css", "shell.css", "playback.css", "icon.png"}
MEDIA = re.compile(r"media/[a-zA-Z0-9_-]+\.(?:png|jpg|webp|mp4|woff2|ttf)")
TYPES = {".html": "text/html; charset=utf-8", ".css": "text/css; charset=utf-8",
         ".js": "text/javascript; charset=utf-8", ".png": "image/png",
         ".jpg": "image/jpeg", ".webp": "image/webp", ".mp4": "video/mp4",
         ".woff2": "font/woff2", ".ttf": "font/ttf"}
LOOPBACK = ipaddress.IPv4Interface("127.0.0.1/32")
PRIVATE = tuple(map(ipaddress.IPv4Network, ("10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16")))


def lan_interface():
    """Only consider connected physical Windows adapters with a default gateway."""
    ps = Path(os.environ["SystemRoot"]) / "System32/WindowsPowerShell/v1.0/powershell.exe"
    command = """
        Get-NetIPConfiguration |
          Where-Object { $_.NetAdapter.HardwareInterface -and
                         $_.NetAdapter.Status -eq 'Up' -and $_.IPv4DefaultGateway } |
          Sort-Object { $_.NetIPv4Interface.InterfaceMetric } |
          ForEach-Object { $_.IPv4Address } |
          ForEach-Object { "$($_.IPAddress)/$($_.PrefixLength)" }
    """
    result = subprocess.run([str(ps), "-NoProfile", "-NonInteractive", "-Command", command],
                            capture_output=True, check=True, timeout=15)
    for candidate in result.stdout.decode("ascii", errors="ignore").splitlines():
        try:
            interface = ipaddress.IPv4Interface(candidate.strip())
        except ValueError:
            continue
        if (interface.network.prefixlen < 32 and
                any(interface.network.subnet_of(net) for net in PRIVATE)):
            return interface
    raise OSError("No private network adapter")


def byte_range(header, size):
    """Return the inclusive endpoints of a single valid HTTP byte range."""
    match = re.fullmatch(r"bytes=([0-9]{0,18})-([0-9]{0,18})", header.strip())
    if not match or not size:
        raise ValueError
    left, right = match.groups()
    if not left:
        if not right or int(right) == 0:
            raise ValueError
        return max(0, size - int(right)), size - 1
    start = int(left)
    end = min(size - 1, int(right)) if right else size - 1
    if end < start:
        raise ValueError
    return start, end


class PreviewHandler(BaseHTTPRequestHandler):
    timeout = 12

    def log_message(self, *args):
        pass

    def empty(self, status, content_range=None):
        self.send_response_only(status)
        if content_range:
            self.send_header("Content-Range", content_range)
        self.send_header("Content-Length", "0")
        self.end_headers()

    def do_GET(self):
        path = self.path.partition("?")[0]
        # A TV keyboard makes it easy to leave off the final slash.
        if path == self.server.prefix[:-1]:
            self.send_response_only(302)
            self.send_header("Location", self.server.prefix)
            self.send_header("Content-Length", "0")
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            return
        if not path.startswith(self.server.prefix):
            return self.empty(404)
        name = path[len(self.server.prefix):] or "index.html"
        if name not in FILES and not MEDIA.fullmatch(name):
            return self.empty(404)
        file = ROOT / name
        try:
            # Reject redirects through links and Windows junctions.
            if file.resolve(strict=True) != file or not file.is_file():
                return self.empty(404)
            if name == "index.html":
                source = io.BytesIO(file.read_bytes().replace(WEBAPIS, b""))
            else:
                source = file.open("rb")
        except (OSError, RuntimeError):
            return self.empty(404)

        with source:
            size = source.seek(0, io.SEEK_END)
            start, end = 0, size - 1
            header = self.headers.get("Range") if file.suffix == ".mp4" else None
            if header:
                try:
                    start, end = byte_range(header, size)
                except ValueError:
                    return self.empty(416, f"bytes */{size}")
            self.send_response_only(206 if header else 200)
            self.send_header("Content-Type", TYPES[file.suffix])
            self.send_header("Cache-Control", "no-store")
            self.send_header("X-Content-Type-Options", "nosniff")
            self.send_header("Referrer-Policy", "no-referrer")
            if file.suffix == ".mp4":
                self.send_header("Accept-Ranges", "bytes")
            if header:
                self.send_header("Content-Range", f"bytes {start}-{end}/{size}")
            remaining = end - start + 1
            self.send_header("Content-Length", str(remaining))
            self.end_headers()
            if self.command == "HEAD":
                return
            source.seek(start)
            while remaining:
                chunk = source.read(min(remaining, 64 * 1024))
                if not chunk:
                    break
                self.wfile.write(chunk)
                remaining -= len(chunk)

    do_HEAD = do_GET


class PreviewServer(ThreadingHTTPServer):
    allow_reuse_address = False

    def __init__(self, interface=LOOPBACK, port=0):
        self.network = interface.network
        self.prefix = "/" + secrets.token_hex(3) + "/"
        super().__init__((str(interface.ip), port), PreviewHandler)
        host, port = self.server_address
        self.url = f"http://{host}:{port}{self.prefix}"

    def verify_request(self, request, address):
        return ipaddress.IPv4Address(address[0]) in self.network

    def handle_error(self, request, client_address):
        # Seeking in a video can close a pending request mid-transfer.
        pass

    def serve_for(self, seconds=1800):
        deadline = time.monotonic() + seconds
        while (remaining := deadline - time.monotonic()) > 0:
            self.timeout = min(1.0, remaining)
            self.handle_request()


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--host", choices=["127.0.0.1"], default="127.0.0.1")
    mode.add_argument("--lan", action="store_true", help="Compartir solo en la red local de casa")
    parser.add_argument("--port", type=int, default=0)
    args = parser.parse_args()
    if not 0 <= args.port <= 65535:
        parser.error("Puerto fuera de rango.")
    if not (ROOT / "index.html").is_file():
        parser.exit(1, "Falta web/index.html. Extrae la carpeta completa antes de abrirla.\n")
    try:
        with PreviewServer(lan_interface() if args.lan else LOOPBACK, args.port) as server:
            print(server.url, flush=True)
            print("Vista previa durante 30 minutos. Ctrl+C para cerrar.", flush=True)
            server.serve_for()
    except KeyboardInterrupt:
        pass
    except (OSError, KeyError, subprocess.SubprocessError):
        parser.exit(1, "No se pudo iniciar. Comprueba la red local de Windows y el puerto.\n")


if __name__ == "__main__":
    main()
