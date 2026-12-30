"""Optional launch on reconnection of the one paired development TV.

This observes SDB reachability, not power. A reconnect is deliberately ignored
after PC sleep, one missed probe or an identity error. Never hold foreground.
"""
import json
from pathlib import Path
import sys
import time

import updater as up
import update_task as task


def state_path():
    return up.HOME / "reconnect.json"


def status():
    return task.start_status()


def enable():
    config = up.load()
    folder = up.HOME / "assistant" / up.baseline()
    if not all((folder / name).is_file() for name in up.MODULES):
        raise up.UpdateError("Registra la tele con la opción 2 de este kit antes de activar la apertura.")
    up.connect_configured(config, retry=False)
    # The task receives only a local script path. TV details stay in settings.json.
    task.enable_start(Path(sys.executable), folder / "updater.py")
    up.save(state_path(), {"at": int(time.time()), "misses": 0})
    return "Apertura al reconectar activada. La opción 9 la desactiva sin cambiar las actualizaciones."


def disable():
    task.disable_start()
    state_path().unlink(missing_ok=True)
    return "Apertura al reconectar desactivada."


def poll():
    path = state_path()
    if not path.is_file():
        return ""
    config = up.load()
    state = json.loads(path.read_text(encoding="utf-8"))
    now = int(time.time())
    elapsed = now - state["at"]
    # Do not treat a laptop waking up or a clock change as the TV turning on.
    misses = state["misses"] if 0 <= elapsed <= 150 else 0
    if 0 <= elapsed < 40:
        return ""
    try:
        up.connect_configured(config, retry=False)
    except up.TVOffline:
        up.save(path, {"at": now, "misses": min(misses + 1, 2)})
        return ""
    except up.UpdateError:
        up.save(path, {"at": now, "misses": 0})
        raise

    # Disarm before launching. Even if the CLI times out, never keep reopening
    # Vela while the user is watching a different app or HDMI.
    if state["misses"]:
        up.save(path, {"at": now, "misses": 0})
    if misses == 2:
        return up.launch(config)
    return ""
