"""Read Vela's public Samsung releases and download only the unsigned widget."""
from dataclasses import dataclass
import hashlib
from http.client import HTTPException
import json
from pathlib import Path
import re
import tempfile
import time
from urllib.error import HTTPError
from urllib.parse import urlsplit
from urllib.request import build_opener, HTTPRedirectHandler, Request

API = "https://api.github.com/repos/LucasLG92/vela-tv/releases?per_page=100"
DOWNLOAD = "https://github.com/LucasLG92/vela-tv/releases/download"
CDNS = {"release-assets.githubusercontent.com", "objects.githubusercontent.com"}
MAX_WIDGET = 64 * 1024 * 1024
MAX_FEED = 2 * 1024 * 1024
MAX_SUMS = 16 * 1024
NUMBER = r"(?:0|[1-9][0-9]{0,5})"
VERSION = rf"{NUMBER}\.{NUMBER}\.{NUMBER}"
TAG = re.compile(rf"tizen-v({VERSION})-beta\.1")


class FeedError(RuntimeError):
    """Public message suitable for an unattended update log."""


def version_key(value: str) -> tuple[int, int, int]:
    if not isinstance(value, str) or not re.fullmatch(rf"{VERSION}(?:-beta\.1)?", value):
        raise FeedError("Versión de Vela para Samsung no válida.")
    return tuple(map(int, value.split("-")[0].split(".")))


@dataclass(frozen=True)
class Release:
    version: str
    size: int
    digest: str

    @property
    def tag(self):
        return f"tizen-v{self.version}-beta.1"

    @property
    def name(self):
        return f"Vela-Tizen-{self.version}-unsigned.wgt"


class _ReleaseRedirect(HTTPRedirectHandler):
    # Do not let urllib automatically follow a redirect outside GitHub's HTTPS CDN.
    max_redirections = 3

    def redirect_request(self, req, fp, code, msg, headers, newurl):
        target = urlsplit(newurl)
        if req.full_url == API or target.scheme != "https" or target.netloc not in CDNS:
            raise FeedError("Redirección de descarga no válida.")
        return super().redirect_request(req, fp, code, msg, headers, newurl)


_client = build_opener(_ReleaseRedirect())


def _chunks(url, limit, exact=False):
    start = time.monotonic()
    request = Request(url, headers={"User-Agent": "Vela-Samsung-Updater", "Accept-Encoding": "identity"})
    try:
        with _client.open(request, timeout=12) as response:
            if response.status != 200:
                raise FeedError("GitHub no devolvió el archivo completo.")
            length = response.getheader("Content-Length")
            if length is not None and not 0 <= int(length) <= limit:
                raise FeedError("Tamaño de descarga no válido.")
            count = 0
            while chunk := response.read1(min(65536, limit - count + 1)):
                count += len(chunk)
                if count > limit or time.monotonic() - start > 90:
                    raise FeedError("La descarga excede el límite de tamaño o tiempo.")
                yield chunk
            if (exact and count != limit) or (length is not None and count != int(length)):
                raise FeedError("Descarga incompleta.")
    except HTTPError as exc:
        exc.close()
        raise FeedError(f"GitHub no está disponible (HTTP {exc.code}).") from None
    except (OSError, HTTPException, ValueError):
        raise FeedError("No se pudo completar la conexión con GitHub.") from None


def _asset(assets, tag, name, limit):
    matches = [a for a in assets if isinstance(a, dict) and a.get("name") == name]
    if len(matches) != 1:
        raise FeedError("La publicación de Samsung aún no está completa.")
    asset = matches[0]
    url = f"{DOWNLOAD}/{tag}/{name}"
    size = asset.get("size")
    if (asset.get("state") != "uploaded" or asset.get("browser_download_url") != url or
            type(size) is not int or not 0 < size <= limit):
        raise FeedError("El archivo publicado no coincide con la versión de Samsung.")
    digest = asset.get("digest")
    if digest is not None:
        if not isinstance(digest, str) or not re.fullmatch("sha256:[0-9a-fA-F]{64}", digest):
            raise FeedError("El resumen SHA-256 de GitHub no es válido.")
        digest = digest[7:].lower()
    return url, size, digest


def _checksum(assets, tag, name):
    # Only for releases whose widget has no API digest. Never retry a failed hash
    # using a second source of truth.
    url, size, digest = _asset(assets, tag, "SHA256SUMS", MAX_SUMS)
    raw = b"".join(_chunks(url, size, exact=True))
    if digest and hashlib.sha256(raw).hexdigest() != digest:
        raise FeedError("El archivo SHA256SUMS no coincide con el publicado.")
    matches = re.findall(rb"^([a-fA-F0-9]{64}) [ *]" + re.escape(name.encode()) + rb"\r?$", raw, re.M)
    if len(matches) != 1:
        raise FeedError("No hay un resumen SHA-256 único para el archivo de Samsung.")
    return matches[0].decode("ascii").lower()


def latest(current: str = "0.0.0") -> Release | None:
    """Find a newer published beta. Android owns the repository's /latest route."""
    installed = version_key(current)
    try:
        releases = json.loads(b"".join(_chunks(API, MAX_FEED)))
    except (ValueError, RecursionError):
        raise FeedError("La lista de versiones de GitHub no es válida.") from None
    if not isinstance(releases, list):
        raise FeedError("La lista de versiones de GitHub no es válida.")
    candidates = {}
    for entry in releases:
        if (not isinstance(entry, dict) or entry.get("draft") is not False
                or not entry.get("published_at") or entry.get("prerelease") is not True):
            continue
        match = TAG.fullmatch(str(entry.get("tag_name")))
        if match and version_key(match[1]) > installed:
            candidates[match[1]] = entry
    if not candidates:
        return None
    version = max(candidates, key=version_key)
    tag = candidates[version]["tag_name"]
    name = f"Vela-Tizen-{version}-unsigned.wgt"
    assets = candidates[version].get("assets")
    if not isinstance(assets, list):
        raise FeedError("La publicación de Samsung aún no está completa.")
    _, size, digest = _asset(assets, tag, name, MAX_WIDGET)
    return Release(version, size, digest or _checksum(assets, tag, name))


def download(release: Release, destination: Path) -> Path:
    """Stream to disk and atomically replace the destination only on an exact match."""
    if (not TAG.fullmatch(release.tag) or type(release.size) is not int
            or not 0 < release.size <= MAX_WIDGET or not re.fullmatch("[0-9a-f]{64}", release.digest)):
        raise FeedError("Metadatos del paquete de Samsung no válidos.")
    target = Path(destination)
    url = f"{DOWNLOAD}/{release.tag}/{release.name}"
    try:
        target.parent.mkdir(parents=True, exist_ok=True)
        with tempfile.TemporaryDirectory(dir=target.parent) as tmp:
            path = Path(tmp) / release.name
            digest = hashlib.sha256()
            with path.open("wb") as stream:
                for block in _chunks(url, release.size, exact=True):
                    stream.write(block)
                    digest.update(block)
            if digest.hexdigest() != release.digest:
                raise FeedError("El SHA-256 del archivo de Samsung no coincide. Se cancela la actualización.")
            return path.replace(target)
    except OSError:
        raise FeedError("No se pudo guardar la actualización de Samsung.") from None
