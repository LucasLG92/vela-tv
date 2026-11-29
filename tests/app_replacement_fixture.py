"""Build two versions of a local launcher app whose TV activity alias changes."""
import os
from pathlib import Path
import subprocess
from tempfile import TemporaryDirectory

PACKAGE = "tv.vela.fixture.replacement"
DEVICE_DIR = "/data/local/tmp/vela-app-replacement"


def prepare(repo, bt, android, adb):
    def run(*args):
        subprocess.run([str(arg) for arg in args], check=True)

    run(*adb, "shell", "mkdir", "-p", DEVICE_DIR)
    with TemporaryDirectory() as temp:
        folder = Path(temp)
        for version, alias in enumerate(("Original", "Updated"), 1):
            manifest = folder / "AndroidManifest.xml"
            manifest.write_text(f'''<manifest xmlns:android="http://schemas.android.com/apk/res/android"
                package="{PACKAGE}" android:versionCode="{version}">
                <application android:hasCode="false" android:label="Vela fixture {alias}">
                    <activity android:name="android.app.Activity" android:exported="false"/>
                    <activity-alias android:name=".{alias}" android:targetActivity="android.app.Activity"
                        android:exported="true"><intent-filter>
                        <action android:name="android.intent.action.MAIN"/>
                        <category android:name="android.intent.category.LEANBACK_LAUNCHER"/>
                    </intent-filter></activity-alias>
                </application></manifest>''', encoding="utf-8")
            unsigned = folder / f"unsigned-{version}.apk"
            apk = folder / f"app-{version}.apk"
            suffix = ".exe" if os.name == "nt" else ""
            script = ".bat" if os.name == "nt" else ""
            run(bt / ("aapt2" + suffix), "link", "-o", unsigned, "-I", android, "--manifest", manifest,
                "--min-sdk-version", "26", "--target-sdk-version", "33")
            run(bt / ("apksigner" + script), "sign", "--ks", repo / "vela.keystore", "--ks-pass",
                "pass:vela-local", "--out", apk, unsigned)
            run(*adb, "push", apk, f"{DEVICE_DIR}/{apk.name}")
