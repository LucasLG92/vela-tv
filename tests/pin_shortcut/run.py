"""Public-UI pin shortcut regression. See README.md for SDK and AVD requirements."""
import argparse
from functools import lru_cache
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile
import uuid
import xml.etree.ElementTree as ET
import zipfile

HERE = Path(__file__).resolve().parent
EXPLORER = "tv.vela.fixture.pin"
DEVICES = {"emulator-5624": "VelaReviewFinal30", "emulator-5626": "VelaReviewFinal26",
           "emulator-5630": "VelaReview"}
XML = "/sdcard/vela-pin-test.xml"


def build(sdk, temp):
    bt = max((p for p in (sdk / "build-tools").iterdir() if re.fullmatch(r"[\d.]+", p.name)),
             key=lambda p: tuple(map(int, p.name.split("."))))
    jar = sdk / "platforms/android-36/android.jar"
    classes = temp / "classes"
    classes.mkdir()
    apk = temp / "provider.apk"
    unsigned = temp / "unsigned.apk"

    def run(*command):
        subprocess.run(list(map(str, command)), check=True)

    run(bt / "aapt2", "link", "-o", unsigned, "-I", jar, "--manifest", HERE / "AndroidManifest.xml")
    run("javac", "--release", "8", "-classpath", jar, "-d", classes, HERE / "Explorer.java")
    run(bt / "d8", "--min-api", "26", "--lib", jar, "--output", temp, *classes.rglob("*.class"))
    with zipfile.ZipFile(unsigned, "a") as archive:
        archive.write(temp / "classes.dex", "classes.dex")
    aligned = temp / "aligned.apk"
    run(bt / "zipalign", "4", unsigned, aligned)
    key = temp / "fixture.jks"
    run("keytool", "-genkeypair", "-alias", "fixture", "-keystore", key, "-keyalg", "RSA",
        "-keysize", "2048", "-validity", "2", "-dname", "CN=Vela QA fixture",
        "-storepass", "fixturetest", "-keypass", "fixturetest")
    run(bt / "apksigner", "sign", "--ks", key, "--ks-pass", "pass:fixturetest", "--out", apk, aligned)
    run(bt / "apksigner", "verify", "--min-sdk-version", "26", apk)
    return apk


TRANSLATIONS = [json.loads(path.read_text(encoding="utf-8"))
                for path in (HERE.parents[1] / "app/assets/i18n").glob("*.json")]


@lru_cache(maxsize=None)
def labels(english):
    return {english, *(dictionary.get(english, english) for dictionary in TRANSLATIONS)}


def title(n):
    return n.get("text", "").strip().split("\n", 1)[0].strip()


def row(label):
    return lambda n: (n.get("class") == "android.widget.TextView" and n.get("focusable") == "true"
                      and title(n).lstrip("✓ ").rstrip("✓ ") in labels(label))


def text(value):
    variants = {label.casefold() for label in labels(value)}
    return lambda n: n.get("text", "").casefold() in variants


def quick(n):
    return n.get("content-desc", "").split(", ", 1)[0] in labels("Quick access")


def card(label):
    return lambda n: quick(n) and n["content-desc"].split(", ")[1:2] == [label]


class Device:
    def __init__(self, sdk, serial, avd, port, standalone):
        self.adb = [str(sdk / "platform-tools/adb"), "-P", str(port), "-s", serial]
        self.package = "tv.vela.launcher.lite" if standalone else "tv.vela.launcher"
        self.home_component = (self.package + "/tv.vela.launcher.LiteHomeActivity" if standalone
                               else self.package + "/.HomeActivity")
        name = self.run("emu", "avd", "name").splitlines()[0]
        if name != avd:
            raise RuntimeError(f"AVD mismatch: {serial} is {name}, expected {avd}")

    def run(self, *args):
        return subprocess.check_output(self.adb + list(map(str, args)), text=True, timeout=45).strip()

    def shell(self, *args):
        return self.run("shell", *args)

    def home(self):
        self.shell("am", "start", "-a", "android.intent.action.MAIN", "-c",
                   "android.intent.category.HOME", "-p", self.package)
        self.find(lambda n: n["package"] == self.package and n["content-desc"] in labels("Settings"), "Vela sidebar")

    def nodes(self):
        for _ in range(3):
            result = self.shell("uiautomator", "dump", XML)
            if "dumped" in result.lower():
                try:
                    return [e.attrib for e in ET.fromstring(self.run("exec-out", "cat", XML)).iter("node")]
                except ET.ParseError:
                    pass
        raise AssertionError("Android did not dump its active window")

    def find(self, predicate, description, tries=4):
        for _ in range(tries):
            nodes = self.nodes()
            match = next((node for node in nodes if predicate(node)), None)
            if match is not None:
                return match
        visible = [n.get("text") or n.get("content-desc") for n in nodes]
        raise AssertionError(f"Missing {description}. Visible: {list(filter(None, visible))}")

    def tap(self, n):
        x1, y1, x2, y2 = bounds(n)
        self.shell("input", "tap", (x1 + x2)//2, (y1 + y2)//2)

    def activate(self, control, result, description):
        self.tap(self.find(control, description))
        nodes = self.nodes()
        if any(result(n) for n in nodes):
            return
        if any(control(n) and n.get("focused") == "true" for n in nodes):
            self.shell("input", "keyevent", "DPAD_CENTER")
        self.find(result, description)

    def visible_row(self, predicate, description):
        # The profile editor is a scrollable panel beside a fixed category menu.
        for _ in range(8):
            nodes = self.nodes()
            if any(predicate(n) for n in nodes):
                return
            area = next((n for n in nodes if n["class"] == "android.widget.ScrollView"), None)
            if area is None:
                break
            left, top, right, bottom = bounds(area)
            x = (left + right) // 2
            self.shell("input", "swipe", x, bottom - 10, x, top + 10, 350)
        self.find(predicate, description, tries=1)

    def panel(self, page):
        # Both editions expose the same HOME entry; it forwards the settings page to Lite.
        self.shell("am", "start", "-n", self.home_component, "--ei", "velaTools", page)

    def widgets(self):
        self.panel(10)
        self.find(row("Quick access"), "widget settings")

    def profiles(self):
        self.panel(4)
        self.find(selected_profile, "selected profile row")

    def fixture(self, operation=None, folder=None):
        # NEW_TASK | CLEAR_TASK keeps consecutive publisher operations independent on API 26+.
        args = ["am", "start", "-n", EXPLORER + "/.Explorer", "-f", "0x10008000"]
        if operation:
            args.extend(["--es", "operation", operation, "--es", "folder", folder])
        else:
            args.extend(["-a", "android.intent.action.MAIN", "-c", "android.intent.category.LEANBACK_LAUNCHER"])
        self.shell(*args)

    def inspect(self, folder, accepted):
        self.fixture("inspect", folder)
        flag = str(accepted).lower()
        self.find(text(f"Pinned={flag} callback={flag}"), "publisher pin state and Android callback")

    def publish(self, folder, operation="pin"):
        self.fixture(operation, folder)
        expected = (text("Updated=true") if operation == "rename" else
                    lambda n: n.get("package") == self.package and
                    (text("Add to Home")(n) or text("Hide a widget before adding another.")(n)))
        self.activate(text("Publish folder"), expected, "native pin dialog or publisher update")

    def dismiss(self, control, label):
        self.tap(self.find(control, label))
        nodes = self.nodes()
        if any(control(n) and n.get("focused") == "true" for n in nodes):
            self.shell("input", "keyevent", "DPAD_CENTER")
        for _ in range(4):
            if not any(control(n) for n in self.nodes()):
                return
        raise AssertionError(f"{label} did not dismiss its panel")

    def choose(self, label):
        self.dismiss(lambda n: n["package"] == self.package and text(label)(n), label)

    def profile(self, name):
        self.visible_row(row(name), name)
        self.dismiss(row(name), f"select profile {name}")


def selected_profile(n):
    return n.get("focusable") == "true" and title(n).endswith("✓")


def bounds(n):
    return tuple(map(int, re.findall(r"-?\d+", n["bounds"])))


def run_flow(d, apk):
    if "package:" + EXPLORER in d.shell("pm", "list", "packages", EXPLORER).splitlines():
        raise RuntimeError("The fixture package is already installed. Finish the previous test cleanup.")
    home_query = ["cmd", "package", "resolve-activity", "--brief", "-a", "android.intent.action.MAIN",
                  "-c", "android.intent.category.HOME"]
    old_home = d.shell(*home_query).splitlines()[-1]
    if "/" not in old_home or old_home.startswith("android/"):
        raise RuntimeError("Select an existing default HOME before testing, so it can be restored.")
    test = "PinQA" + uuid.uuid4().hex[:8]
    installed = changed_home = created = False
    original = None
    try:
        if not old_home.startswith(d.package + "/"):
            d.shell("cmd", "package", "set-home-activity", d.home_component)
            changed_home = True
        assert d.shell(*home_query).splitlines()[-1].startswith(d.package + "/"), "Vela did not become default HOME"
        assert "Success" in d.run("install", str(apk)), "Provider installation failed"
        installed = True

        print("Creating an isolated Vela profile", flush=True)
        d.profiles()
        original = title(d.find(selected_profile, "original profile")).rstrip("✓ ")
        edit = lambda n: n.get("class") == "android.widget.EditText"
        d.visible_row(edit, "new profile name")
        d.tap(d.find(edit, "new profile name"))
        d.shell("input", "text", test)
        if re.search(r"mInputShown=true|mIsInputViewShown=true", d.shell("dumpsys", "input_method")):
            d.shell("input", "keyevent", "BACK")
        d.visible_row(row("Create profile"), "create profile")
        # Newly created profiles are at the top of the options list.
        d.activate(row("Create profile"), row(test), "create temporary profile")
        created = True
        d.profile(test)
        d.home()

        print("Checking the explorer entry and full widget bar", flush=True)
        d.fixture()
        d.find(text("Explorer root"), "regular TV app landing screen")
        d.widgets()
        for label in ("Clock", "Weather", "Date", "Next programme"):
            if not title(d.find(row(label), label)).startswith("✓"):
                d.activate(row(label), lambda n: row(label)(n) and title(n).startswith("✓"), "enable " + label)
        d.home()
        d.publish("full")
        d.find(text("Hide a widget before adding another."), "four-widget explanation")
        d.choose("Close")
        d.inspect("full", False)
        d.widgets()
        d.activate(row("Date"), lambda n: row("Date")(n) and not title(n).startswith("✓"), "free one slot")
        d.home()
        assert not any(quick(n) for n in d.nodes()), "Unexpected Quick access in a new profile"

        print("Checking Cancel, Add to Home and the exact folder", flush=True)
        d.publish("films")
        d.find(lambda n: "Shelf films" in n.get("text", ""), "published title in Vela confirmation")
        d.choose("Cancel")
        d.inspect("films", False)
        d.home()
        assert not any(quick(n) for n in d.nodes()), "Cancel added a card"
        d.publish("films")
        d.choose("Add to Home")
        d.inspect("films", True)

        def open_folder(label, folder):
            d.home()
            d.activate(card(label), text(f"Opened smb://files.invalid/share/{folder} with ticket ticket-{folder}"),
                       "exact folder URI and intent extra")

        open_folder("Shelf films", "films")
        print("Checking replacement, publisher rename and profile isolation", flush=True)
        d.publish("music")
        d.find(lambda n: "Shelf films" in n.get("text", ""), "replacement names the existing folder")
        d.choose("Cancel")
        d.inspect("music", False)
        open_folder("Shelf films", "films")
        d.publish("music")
        d.choose("Add to Home")
        d.inspect("music", True)
        open_folder("Shelf music", "music")
        d.publish("music", "rename")
        open_folder("Shelf music renamed", "music")
        d.profiles()
        d.profile(original)
        d.home()
        assert not any("Shelf music" in n.get("content-desc", "") for n in d.nodes()), "Shortcut crossed profiles"
        d.profiles()
        d.profile(test)
        open_folder("Shelf music renamed", "music")
    finally:
        try:
            if created:
                d.profiles()
                active = title(d.find(selected_profile, "active profile")).rstrip("✓ ")
                if active != test:
                    d.profile(test)
                    d.profiles()
                d.visible_row(row("Delete this profile"), "remove temporary profile")
                d.activate(row("Delete this profile"), row("Delete profile"), "confirm test profile removal")
                confirm = d.find(row("Delete profile"), "delete confirmation")
                assert test in confirm["text"], "Delete confirmation does not name this run's test profile"
                d.dismiss(row("Delete profile"), "delete temporary profile")
                if original not in labels("Main"):
                    d.profiles()
                    d.profile(original)
        finally:
            try:
                if installed:
                    assert d.run("uninstall", EXPLORER) == "Success", "Fixture removal failed"
            finally:
                d.shell("rm", "-f", XML)
                if changed_home:
                    d.shell("cmd", "package", "set-home-activity", old_home)
                    assert d.shell(*home_query).splitlines()[-1] == old_home, "Original HOME not restored"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--serial", help="emulator console serial, e.g. emulator-5554")
    parser.add_argument("--avd", help="expected AVD name, required outside the three release presets")
    parser.add_argument("--adb-port", type=int, help="ADB server port (5037, or 5041 for release presets)")
    parser.add_argument("--lite-standalone", action="store_true", help="use the legacy tv.vela.launcher.lite APK")
    mode.add_argument("--build-only", action="store_true", help="compile and verify the provider without ADB")
    args = parser.parse_args()
    if not __debug__:
        parser.error("run this test with Python assertions enabled")
    avd = args.avd or DEVICES.get(args.serial)
    if args.serial and (not re.fullmatch(r"emulator-\d+", args.serial) or not avd):
        parser.error("specify an emulator serial and its exact AVD name with --avd")
    port = args.adb_port if args.adb_port is not None else (5041 if args.serial in DEVICES else 5037)
    sdk = Path(os.environ["ANDROID_HOME"])
    with tempfile.TemporaryDirectory() as temp:
        apk = build(sdk, Path(temp))
        if args.serial:
            run_flow(Device(sdk, args.serial, avd, port, args.lite_standalone), apk)
            print(f"PASS {avd} pin, cancel, widget limit, replacement, rename, folder and profile")
        else:
            print("PASS standalone provider compiles and APK verifies for API 26+")


if __name__ == "__main__":
    main()
