"""Vela's opt-in Windows updater. No HTTP listener, cloud pairing or remote Python code."""
import argparse
from contextlib import contextmanager
from datetime import datetime
import ipaddress
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile
from xml.etree import ElementTree
from zipfile import BadZipFile, ZipFile, ZIP_STORED, ZIP_DEFLATED

ROOT = Path(__file__).resolve().parent
# Isolated mode deliberately omits the working directory. Load the local
# modules only from the copy provisioned by this user, never from a release.
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))
import package
import update_feed as feed
import update_task as task

PRIVATE = tuple(map(ipaddress.IPv4Network, ("10.0.0.0/8", "172.16.0.0/12", "192.168.0.0/16")))
MODULES = ("updater.py", "update_feed.py", "update_task.py", "auto_start.py", "package.py", "web/config.xml")
SYSTEM = os.environ.get("LOCALAPPDATA")
HOME = Path(SYSTEM) / "VelaSamsung" if SYSTEM else Path.home() / ".vela-samsung"
MAX_UNPACKED = 96 * 1024 * 1024
VELA_APP_ID = "VelaTVQ80B.Vela"
PROFILE = re.compile(r"[A-Za-z0-9_][A-Za-z0-9_ .-]{0,80}")


class UpdateError(RuntimeError):
    """User-facing diagnostic with no TV addresses, certificate paths or process output."""


class TVOffline(UpdateError):
    """The configured SDB endpoint is absent, rather than misconfigured or unauthorized."""


def message(text):
    if sys.stdout is not None:
        print(text)


def save(path, data):
    path.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(dir=path.parent, delete=False, mode="w", encoding="utf-8") as file:
        json.dump(data, file, ensure_ascii=False)
    tmp = Path(file.name)
    try:
        tmp.replace(path)
    finally:
        tmp.unlink(missing_ok=True)


def report(text):
    save(HOME / "status.json", {"time": datetime.now().astimezone().isoformat(timespec="seconds"),
                                "result": text})
    message(text)


@contextmanager
def lock():
    HOME.mkdir(parents=True, exist_ok=True)
    with (HOME / "active.lock").open("a+b") as handle:
        handle.seek(0)
        try:
            if os.name == "nt":
                import msvcrt
                msvcrt.locking(handle.fileno(), msvcrt.LK_NBLCK, 1)
            else:
                import fcntl
                fcntl.flock(handle, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except OSError as exc:
            raise UpdateError("Hay otra comprobación en curso.") from exc
        yield


def baseline():
    return ElementTree.parse(ROOT / "web/config.xml").getroot().get("version")


def validate_manifest(raw, version):
    # The entire permission set, security policy, widget identity and TV profile
    # must match the installed helper. A policy change requires a new manual kit.
    if len(raw) > 32768 or b"<!" in re.sub(rb"<!--.*?-->", b"", raw, flags=re.S) or b"\0" in raw:
        raise UpdateError("Manifiesto no admitido.")
    old = ElementTree.parse(ROOT / "web/config.xml").getroot()
    try:
        new = ElementTree.fromstring(raw.decode("utf-8"))
    except (UnicodeError, ElementTree.ParseError) as exc:
        raise UpdateError("Manifiesto inválido.") from exc
    old.set("version", version)
    if ElementTree.tostring(new) != ElementTree.tostring(old):
        raise UpdateError("El paquete cambia la identidad, versión o permisos de Vela. Revisa el kit.")


def unpack(widget, directory, version):
    """Read a limited web-only WGT into an empty temp dir. Never unpack the source ZIP."""
    output = {}
    seen = set()
    total = 0
    with ZipFile(widget) as archive:
        if len(archive.infolist()) > 256:
            raise UpdateError("Demasiados recursos en el paquete.")
        for entry in archive.infolist():
            name = entry.filename
            lower = name.casefold()
            allowed = (name in package.FILES or name in package.NOTICES or
                       re.fullmatch(r"[a-zA-Z0-9_-]+\.(js|css)", name) or
                       (re.fullmatch(r"media/[a-zA-Z0-9_-]+\.[a-zA-Z0-9]+", name)
                        and Path(name).suffix.lower() in package.MEDIA))
            total += entry.file_size
            if (not allowed or len(name) > 100 or entry.orig_filename != name or lower in seen or
                    entry.compress_type not in (ZIP_STORED, ZIP_DEFLATED) or
                    ((entry.external_attr >> 16) & 0o170000) not in (0, 0o100000) or
                    entry.flag_bits & 1 or total > MAX_UNPACKED or
                    re.fullmatch(r"(?:CON|PRN|AUX|NUL|COM[1-9]|LPT[1-9])", Path(name).stem, re.I)):
                raise UpdateError("El WGT contiene un recurso no permitido.")
            seen.add(lower)
            output[name] = directory / name
        if not {"config.xml", "index.html", "icon.png", "app.js"}.issubset(output):
            raise UpdateError("El WGT está incompleto.")
        if archive.getinfo("config.xml").file_size > 32768:
            raise UpdateError("Manifiesto demasiado grande.")
        validate_manifest(archive.read("config.xml"), version)
        for name, target in output.items():
            target.parent.mkdir(parents=True, exist_ok=True)
            with archive.open(name) as source, target.open("xb") as dest:
                shutil.copyfileobj(source, dest, length=65536)
    return output


def check_ip(value):
    try:
        host = ipaddress.IPv4Address(value)
        if any(host in network and host not in (network.network_address, network.broadcast_address)
               for network in PRIVATE):
            return str(host)
    except ValueError:
        pass
    raise UpdateError("Introduce la IPv4 privada de la Samsung en tu red doméstica.")


def sdk_path(explicit, name, relative):
    # Never resolve an executable out of the downloaded archive or the current directory.
    candidates = [Path(explicit)] if explicit else []
    if not explicit:
        candidates.extend(p / relative for p in (Path.home() / "tizen-studio",
                          Path(os.environ.get("SystemDrive", Path.home().drive) + os.sep) / "tizen-studio"))
        found = shutil.which(name)
        if found and Path(found).is_absolute():
            candidates.append(Path(found))
    for path in candidates:
        if (path.is_absolute() and path.is_file() and path.stem.lower() == name
                and path.suffix.lower() in (".bat", ".exe", "")):
            return str(path.resolve())
    raise UpdateError("Instala Tizen Studio e indica la ruta absoluta de " + name + ".")


def command(args, *, cwd=None, timeout=20):
    options = dict(stdin=subprocess.DEVNULL, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                   creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))
    result = subprocess.run(args, cwd=cwd, timeout=timeout, check=True, **options)
    return result.stdout.decode("utf-8", "replace")


def connect(config, *, retry=True):
    serial = check_ip(config["ip"]) + ":26101"
    sdb = config["sdb"]
    offline = ("La Samsung no está disponible." +
               (" Se volverá a intentar." if retry else " Comprueba la red y vuelve a intentarlo."))
    def name():
        for line in command([sdb, "devices"]).splitlines():
            parts = line.split(maxsplit=2)
            if not parts or parts[0] != serial:
                continue
            if len(parts) >= 2 and parts[1] == "offline":
                continue
            if len(parts) != 3 or parts[1] != "device":
                raise UpdateError("Comprueba la autorización de la Samsung en Tizen Studio.")
            return parts[2].strip()
        return ""
    try:
        target = name()
        if not target:
            try:
                command([sdb, "connect", serial])
            except (subprocess.CalledProcessError, subprocess.TimeoutExpired) as exc:
                raise TVOffline(offline) from exc
            target = name()
    except (OSError, subprocess.SubprocessError) as exc:
        raise UpdateError("No se pudo conectar con la Samsung. Comprueba SDB y el modo desarrollador.") from exc
    if not target:
        raise TVOffline(offline)
    if config.get("target") and config["target"] != target:
        raise UpdateError("Ha cambiado el destino de Samsung. Vuelve a configurar el asistente.")
    config["target"] = target
    return serial


def install(config, assets, work, *, initial=False):
    serial = connect(config)
    if not PROFILE.fullmatch(config["profile"]):
        raise UpdateError("El perfil de certificados no es válido.")
    signed = work / "Vela.wgt"
    try:
        package.signed(assets, signed, config["profile"], config["cli"], unattended=not initial)
    except (OSError, ValueError, BadZipFile, subprocess.SubprocessError) as exc:
        raise UpdateError("No se pudo firmar. Comprueba el perfil Samsung y el certificado de autor.") from exc
    # Signing can take time. Reconfirm this specific target before sending anything.
    if connect(config) != serial:
        raise UpdateError("Ha cambiado el destino.")
    try:
        output = command([config["cli"], "install", "-s", serial, "--name", signed.name, "--", "."],
                         cwd=work, timeout=180)
    except (OSError, subprocess.SubprocessError) as exc:
        raise UpdateError("Instalación fallida. Comprueba permisos, certificado y conexión.") from exc
    if (re.search(r"\b(?:failed|failure|error|fail)\b", output, re.I) or
            not re.search(r"\b(?:successfully installed|installed successfully|install(?:ation)? completed|"
                          r"install(?:ation)? success(?:ful)?)\b", output, re.I)):
        raise UpdateError("La CLI no confirmó la instalación. Comprueba la versión en la TV.")
    # Do not launch, close or uninstall the user's app during a scheduled update.


def load():
    try:
        data = json.loads((HOME / "settings.json").read_text(encoding="utf-8"))
        if not isinstance(data, dict) or not all(isinstance(data.get(k), str) and data[k]
                 for k in ("profile", "cli", "sdb", "ip", "target", "installed")):
            raise ValueError()
        check_ip(data["ip"])
        feed.version_key(data["installed"])
        return data
    except (OSError, ValueError) as exc:
        raise UpdateError("Configura antes el asistente de Vela para Samsung.") from exc


def connect_configured(config, *, retry=True):
    config["cli"] = sdk_path(config["cli"], "tizen", "")
    config["sdb"] = sdk_path(config["sdb"], "sdb", "")
    return connect(config, retry=retry)


def launch(config):
    """Request foreground launch of Vela on the registered TV. Caller holds the lock."""
    serial = connect_configured(config, retry=False)
    try:
        output = command([config["cli"], "run", "-s", serial, "-p", VELA_APP_ID], timeout=45)
    except (OSError, subprocess.SubprocessError) as exc:
        raise UpdateError("No se pudo abrir Vela. Comprueba la instalación y la conexión.") from exc
    if re.search(r"\b(?:failed|failure|error|fail|not found|not installed)\b", output, re.I):
        raise UpdateError("Samsung no pudo abrir Vela. Comprueba que esté instalada en Apps.")
    return "Solicitud enviada. Comprueba que Vela se abra en la Samsung."


def run():
    config = load()
    current = config["installed"]
    release = feed.latest(current)
    if not release:
        return "Vela está al día. Versión " + current
    if feed.version_key(release.version) <= feed.version_key(current):
        raise UpdateError("La versión ofrecida no es posterior.")
    connect_configured(config)
    with tempfile.TemporaryDirectory() as tmp:
        work = Path(tmp)
        widget = feed.download(release, work / release.name)
        assets = unpack(widget, work / "web", release.version)
        install(config, assets, work)
    config["installed"] = release.version
    save(HOME / "settings.json", config)
    return "Vela actualizada a " + release.version


def setup(args):
    if sys.platform != "win32" or not SYSTEM:
        raise UpdateError("La instalación programada requiere Windows y una sesión de usuario local.")
    if not PROFILE.fullmatch(args.profile):
        raise UpdateError("Indica el nombre del perfil que creaste en Tizen Studio.")
    cli = sdk_path(args.tizen, "tizen", "tools/ide/bin/tizen.bat")
    pair = Path(cli).parent.parent.parent / "sdb.exe"
    sdb = sdk_path(args.sdb or (str(pair) if pair.is_file() else None), "sdb", "tools/sdb.exe")
    config = {"ip": check_ip(args.ip), "profile": args.profile, "cli": cli, "sdb": sdb}
    # With 'enable' the user explicitly supplies the version already installed.
    # 'setup' installs the extracted local kit before provisioning background checks.
    version = getattr(args, "installed", None)
    if version is not None:
        feed.version_key(version)
        version = version.split("-")[0]
        connect(config)
    else:
        version, assets = package.project(ROOT / "web")
        with tempfile.TemporaryDirectory() as tmp:
            install(config, assets, Path(tmp), initial=True)
        message("Instalación confirmada en la TV. Abre Vela Beta desde Apps.")
    config["installed"] = version
    # Keep a small, fixed local copy independent of the Downloads directory.
    # Automatic releases update ONLY TV assets. This helper never updates itself.
    folder = HOME / "assistant" / baseline()
    for name in MODULES:
        path = folder / name
        path.parent.mkdir(parents=True, exist_ok=True)
        if path.resolve() != (ROOT / name).resolve():
            shutil.copyfile(ROOT / name, path)
    settings = HOME / "settings.json"
    previous = json.loads(settings.read_text(encoding="utf-8")) if settings.exists() else None
    if previous is not None and not isinstance(previous, dict):
        raise UpdateError("Revisa la configuración anterior del asistente de Vela.")
    if previous is not None and any(previous.get(k) != config[k] for k in ("ip", "target")):
        # Consent to automatic launch belongs to the previously paired TV.
        import auto_start
        auto_start.disable()
    save(settings, config)
    try:
        task.enable(Path(sys.executable), folder / "updater.py")
    except (OSError, RuntimeError):
        if previous is None:
            settings.unlink(missing_ok=True)
        else:
            save(settings, previous)
        raise
    return "Actualizaciones activadas. Vela " + version + ". Comprobación cada 4 horas."


def verify():
    release = feed.latest()
    if not release:
        raise UpdateError("No hay una versión pública disponible.")
    with tempfile.TemporaryDirectory() as tmp:
        dest = Path(tmp)
        widget = feed.download(release, dest / release.name)
        files = unpack(widget, dest / "web", release.version)
    return f"{release.tag} · SHA-256 correcto · {len(files)} recursos verificados. Sin conexión a la TV."


def status():
    message("Programador de Windows " + ("activo" if task.status() else "inactivo"))
    if (HOME / "settings.json").exists():
        message("Última versión registrada " + load()["installed"])
    if (HOME / "status.json").exists():
        data = json.loads((HOME / "status.json").read_text(encoding="utf-8"))
        message(data["time"] + " · " + data["result"])


def wizard():
    message("Vela para Samsung TV · GitHub")
    message("1. Instalar esta versión y activar actualizaciones")
    message("2. Activar si Vela ya está instalada")
    message("3. Buscar e instalar ahora")
    message("4. Consultar estado")
    message("5. Desactivar y olvidar la tele en este ordenador")
    message("6. Verificar descarga sin contactar con la tele")
    message("7. Abrir Vela en la Samsung configurada")
    message("8. Activar la apertura de Vela al reconectarse la TV")
    message("9. Desactivar la apertura al reconectarse la TV")
    option = input("Elige una opción o pulsa Intro para salir. ").strip()
    if option == "8":
        message("Esta opción requiere el PC conectado y la TV configurada con este kit.")
        message("Si se corta la red, Vela podría interrumpir otra aplicación al volver la conexión.")
        return ["auto-on"] if input("¿Activar la apertura automática? [S/N] ").strip().lower() == "s" else None
    if option in ("1", "2"):
        message("Necesitas la Samsung encendida, en modo desarrollador y con la actualización del sistema terminada.")
        message("Windows buscará betas al iniciar sesión y cada 4 horas. Una instalación puede interrumpir Vela.")
        ip = input("IP privada de la Samsung: ").strip()
        profile = input("Nombre del perfil de Tizen Studio (sin contraseña): ").strip()
        args = ["setup" if option == "1" else "enable", "--ip", ip, "--profile", profile]
        if option == "2":
            args.extend(["--installed", input("Versión instalada en la TV (ej. 0.6.1): ").strip()])
        if input("¿Continuar? [S/N] ").strip().lower() == "s":
            return args
    return {"3": ["run"], "4": ["status"], "5": ["disable"], "6": ["verify"],
            "7": ["launch"], "9": ["auto-off"]}.get(option)


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__)
    subs = parser.add_subparsers(dest="action", required=True)
    for action in ("setup", "enable"):
        sub = subs.add_parser(action)
        sub.add_argument("--ip", required=True)
        sub.add_argument("--profile", required=True)
        sub.add_argument("--tizen")
        sub.add_argument("--sdb")
        if action == "enable":
            sub.add_argument("--installed", required=True)
    for action in ("run", "status", "disable", "verify", "launch", "auto-on", "auto-off", "watch"):
        subs.add_parser(action)
    if argv is None:
        argv = sys.argv[1:] or wizard()
    if not argv:
        return 0
    args = parser.parse_args(argv)
    try:
        if args.action in ("status", "disable", "auto-on", "auto-off", "watch"):
            import auto_start
        if args.action == "verify":
            message(verify())
        elif args.action == "status":
            status()
            message("Apertura al reconectar la TV " + ("activa" if auto_start.status() else "inactiva"))
        else:
            with lock():
                if args.action == "disable":
                    auto_start.disable()
                    task.disable()
                    for name in ("settings.json", "status.json"):
                        (HOME / name).unlink(missing_ok=True)
                    message("Actualizaciones y apertura automática desactivadas. Vela sigue instalada en la TV.")
                elif args.action == "launch":
                    message(launch(load()))
                elif args.action in ("auto-on", "auto-off", "watch"):
                    operation = {"auto-on": auto_start.enable, "auto-off": auto_start.disable,
                                 "watch": auto_start.poll}[args.action]
                    result = operation()
                    if result:
                        message(result)
                else:
                    report(run() if args.action == "run" else setup(args))
        return 0
    except (OSError, RuntimeError, BadZipFile, ValueError, KeyError, ElementTree.ParseError,
            subprocess.SubprocessError) as exc:
        text = str(exc) if isinstance(exc, RuntimeError) else "Operación fallida. Revisa el kit y Tizen Studio."
        if args.action == "run":
            try:
                report(text)
            except OSError:
                message(text)
        else:
            message(text)
        return 1


if __name__ == "__main__":
    # auto_start imports this module. Share the same TVOffline type and helper state.
    sys.modules["updater"] = sys.modules[__name__]
    raise SystemExit(main())
