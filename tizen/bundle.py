"""Build the public Samsung preview kit, unsigned widget and checksums from reviewed inputs."""
import argparse
import hashlib
from pathlib import Path
from zipfile import ZipFile

import locales
import package

ROOT = package.ROOT
BETA = 1
INCLUDE = (
    "README.md", "LEEME.md", "PRIVILEGIOS.md", "BETA.md", "Probar-Samsung.cmd",
    "Actualizar-Samsung.cmd", "updater.py", "update_feed.py", "update_task.py", "auto_start.py",
    "bundle.py", "install.py", "package.py", "locales.py", "preview.py",
    "demo-locale.json", "device-extra-locale.json", "device-live-locale.json",
    "hub-locale.json", "library-locale.json", "shared-locale.json", "player-locale.json",
    "tests/device.test.js", "tests/interface.test.js", "tests/library.test.js",
    "tests/live.test.js", "tests/player.test.js", "tests/playback.test.js",
    "tests/vault.test.js", "tests/test_install.py", "tests/test_package.py",
    "tests/test_preview.py", "tests/test_bundle.py", "tests/updates.test.js",
    "tests/test_updater.py", "tests/test_update_feed.py", "tests/test_update_task.py", "tests/test_auto_start.py",
)


def build(out):
    web = ROOT / "web"
    version, assets = package.project(web)
    if locales.bundle() != assets["locales.js"].read_text(encoding="utf-8"):
        raise ValueError("Run locales.py before packaging")
    folder = f"Vela-Samsung-{version}-beta.{BETA}"
    files = {f"web/{k}": path for k, path in assets.items()}
    for name in INCLUDE:
        path = ROOT / name
        if not path.is_file() or path.resolve() != path:
            raise ValueError(f"Missing or linked entry: {name}")
        files[name] = path
    license_path = ROOT / "LICENSE"
    if not license_path.exists():
        license_path = ROOT.parent / "LICENSE"
    if not license_path.is_file() or license_path.is_symlink():
        raise ValueError("Missing or linked license")
    files["LICENSE"] = license_path
    out.mkdir(parents=True, exist_ok=True)
    kit = out / (folder + ".zip")
    package.unsigned({f"{folder}/{k}": path for k, path in files.items()}, kit)
    widget = package.build(web, out)
    lines = []
    for path in (kit, widget):
        with ZipFile(path) as archive:
            if archive.testzip():
                raise ValueError(f"Corrupt archive: {path.name}")
        with path.open("rb") as stream:
            digest = hashlib.file_digest(stream, "sha256").hexdigest()
        lines.append(f"{digest}  {path.name}\n")
    (out / "SHA256SUMS").write_bytes("".join(lines).encode("ascii"))
    return kit, widget


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out", type=Path, default=ROOT / "out" / "beta")
    args = parser.parse_args()
    for artifact in build(args.out):
        print(artifact.name)
