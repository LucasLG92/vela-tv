"""Package only Vela's TV web assets. Without --profile the WGT is for inspection."""
import argparse
from pathlib import Path
import re
import shutil
import struct
import subprocess
from tempfile import TemporaryDirectory
from xml.etree import ElementTree
from zipfile import ZIP_DEFLATED, ZIP_STORED, BadZipFile, ZipFile, ZipInfo

ROOT = Path(__file__).resolve().parent
FILES = ("config.xml", "index.html", "icon.png", "app.css", "data.js", "player.js", "vault.js",
         "locales.js", "live.js", "library.js", "device.js", "playback.js", "editor.js", "updates.js", "hub.js", "live.css", "library.css", "device.css", "shell.css", "playback.css", "app.js")
MEDIA = {".png", ".jpg", ".jpeg", ".webp", ".mp4", ".woff2", ".ttf"}
NOTICES = {"media/OFL.txt", "media/credits.txt"}
SIGNATURES = {"author-signature.xml", "signature1.xml"}


def project(web):
    """Pick only reviewed source files and static media. Never archive a working directory."""
    assets = {name: web / name for name in FILES}
    for path in (web / "media").rglob("*"):
        relative = path.relative_to(web)
        allowed = path.suffix.lower() in MEDIA or relative.as_posix() in NOTICES
        if path.is_file() and allowed and not any(
                part.startswith(".") for part in relative.parts):
            assets[relative.as_posix()] = path
    for name, path in assets.items():
        if not path.is_file() or path.resolve() != web.resolve() / name:
            raise ValueError(f"Missing or linked TV asset: {name}")
    version = ElementTree.parse(assets["config.xml"]).getroot().get("version", "")
    if not re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+", version):
        raise ValueError("Invalid version in config.xml")
    with assets["icon.png"].open("rb") as icon:
        if icon.read(24) != b"\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR" + struct.pack(">II", 117, 117):
            raise ValueError("Expected a 117 x 117 PNG test icon")
    return version, assets


def unsigned(assets, target):
    # Omit system timestamps, file owners and absolute paths from the archive.
    with ZipFile(target, "w") as archive:
        for name, path in sorted(assets.items()):
            entry = ZipInfo(name)
            entry.create_system = 3
            entry.external_attr = 0o100644 << 16
            entry.compress_type = ZIP_STORED if path.suffix.lower() in MEDIA else ZIP_DEFLATED
            with path.open("rb") as src, archive.open(entry, "w") as dst:
                shutil.copyfileobj(src, dst)


def signed(assets, target, profile, cli, *, unattended=False):
    # The CLI (a .bat file on Windows) owns the certificate profile and passwords.
    if not re.fullmatch(r"[A-Za-z0-9_][A-Za-z0-9_ .-]*", profile):
        raise ValueError("Use a profile name with letters, digits, spaces, dots, '_' or '-'")
    executable = shutil.which(cli)
    if not executable:
        raise ValueError("Tizen CLI missing. Install the TV tools and set --tizen to the CLI path.")
    with TemporaryDirectory() as work:
        stage = Path(work)
        for name, path in assets.items():
            (stage / name).parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(path, stage / name)
        # All files are already static web resources. No source transpilation is necessary.
        options = {}
        if unattended:
            options = dict(stdin=subprocess.DEVNULL, stdout=subprocess.DEVNULL,
                           stderr=subprocess.DEVNULL, timeout=100,
                           creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))
        subprocess.run([executable, "package", "-t", "wgt", "-s", profile, "--", "."],
                       cwd=work, check=True, **options)
        packages = list(stage.glob("*.wgt"))
        if len(packages) != 1:
            raise ValueError("Tizen CLI did not produce exactly one WGT")
        with ZipFile(packages[0]) as archive:
            names = [entry.filename for entry in archive.infolist() if not entry.is_dir()]
            if sorted(names) != sorted(set(assets) | SIGNATURES) or archive.testzip():
                raise ValueError("Unexpected WGT contents or missing author/distributor signature")
        # Preserve the exact bytes signed by the CLI. The TV verifies signature trust at install.
        shutil.copyfile(packages[0], target)


def build(web, out, profile=None, cli="tizen"):
    version, assets = project(web)
    out.mkdir(parents=True, exist_ok=True)
    name = f"Vela-Tizen-{version}{'' if profile else '-unsigned'}.wgt"
    with TemporaryDirectory(dir=out) as work:
        target = Path(work) / name
        if profile:
            signed(assets, target, profile, cli)
        else:
            unsigned(assets, target)
        return target.replace(out / name)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--out", type=Path, default=ROOT / "out")
    parser.add_argument("--profile", help="Existing Samsung TV signing profile for the test TV")
    parser.add_argument("--tizen", default="tizen", help="Tizen CLI command or absolute path")
    args = parser.parse_args()
    try:
        path = build(ROOT / "web", args.out, args.profile, args.tizen)
    except (OSError, ValueError, BadZipFile, ElementTree.ParseError, subprocess.CalledProcessError) as err:
        parser.error(str(err))
    print(path)
    if not args.profile:
        print("Inspection only. To install on a TV, rebuild with --profile and a Samsung TV certificate.")


if __name__ == "__main__":
    main()
