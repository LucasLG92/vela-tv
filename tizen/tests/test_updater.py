"""Verify the complete Windows update flow without a signing key, TV or network."""
import hashlib
import json
from pathlib import Path
import re
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch
from zipfile import ZipFile, ZipInfo

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
import updater as up


class UpdaterTest(unittest.TestCase):
    def setUp(self):
        self.temp = Path(self.enterContext(tempfile.TemporaryDirectory())).resolve()
        self.home = self.temp / "local"
        self.enterContext(patch.object(up, "HOME", self.home))
        self.enterContext(patch.object(up, "SYSTEM", "test"))
        self.enterContext(patch.object(up, "message"))
        self.enable = self.enterContext(patch.object(up.task, "enable"))
        self.disable = self.enterContext(patch.object(up.task, "disable"))
        self.sdk = self.temp / "Tizen CLI"
        self.sdk.mkdir()
        self.cli, self.sdb = self.sdk / "tizen.bat", self.sdk / "sdb.exe"
        self.cli.touch()
        self.sdb.touch()
        self.ip = str(up.PRIVATE[0].network_address + 11)
        self.serial = self.ip + ":26101"
        self.cfg = {"ip": self.ip, "profile": "Test Profile", "cli": str(self.cli),
                    "sdb": str(self.sdb), "target": "Q80B", "installed": "0.5.0"}
        self.settings = self.home / "settings.json"
        up.save(self.settings, self.cfg)
        self.command = self.enterContext(patch.object(up, "command", side_effect=self.tv))
        self.sign = self.enterContext(patch.object(up.package, "signed", side_effect=self.fake_sign))
        self.manifest = (ROOT / "web/config.xml").read_bytes()
        self.widget = self.temp / "public.wgt"
        self.make_widget()
        self.latest = self.enterContext(patch.object(up.feed, "latest", return_value=self.release()))
        self.read = self.enterContext(patch.object(up.feed, "_chunks", return_value=[self.widget.read_bytes()]))

    def make_widget(self, extra=None, manifest=None):
        with ZipFile(self.widget, "w") as archive:
            archive.writestr("config.xml", manifest or self.manifest)
            for name in ("app.js", "index.html", "icon.png", "new-feature.js", "media/landscape.jpg"):
                archive.writestr(name, "sample")
            if extra:
                archive.writestr(extra, "hidden")

    def release(self):
        data = self.widget.read_bytes()
        return up.feed.Release(up.baseline(), len(data), hashlib.sha256(data).hexdigest())

    def tv(self, args, **kwargs):
        if args == [str(self.sdb), "devices"]:
            return f"List of devices attached\n{self.serial}\tdevice\tQ80B\n"
        self.assertEqual(args, [str(self.cli), "install", "-s", self.serial, "--name", "Vela.wgt", "--", "."])
        self.assertEqual((kwargs["cwd"] / "Vela.wgt").read_bytes(), b"signed")
        return "install completed"

    def fake_sign(self, assets, target, profile, cli, **kwargs):
        self.assertIn("index.html", assets)
        self.assertEqual(profile, self.cfg["profile"])
        self.assertEqual(cli, self.cfg["cli"])
        target.write_bytes(b"signed")

    def args(self, command):
        return [command, "--ip", self.ip, "--profile", "Test Profile", "--tizen", str(self.cli),
                "--sdb", str(self.sdb)]

    def test_identical_version_across_web_manifest_and_helper(self):
        self.assertEqual(re.search(r"const version='([^']+)'", (ROOT / "web/updates.js").read_text(
            encoding="utf-8"))[1], up.baseline() + "-beta.1")

    def test_install_newer_then_skip_equal_removes_download_and_does_not_launch(self):
        self.assertEqual(up.main(["run"]), 0)
        self.assertEqual(up.load()["installed"], up.baseline())
        self.assertTrue(self.sign.call_args.kwargs["unattended"])
        self.assertFalse(self.sign.call_args.args[1].parent.exists())
        self.assertEqual(sum(call.args[0][1] == "install" for call in self.command.call_args_list), 1)
        self.assertNotIn(self.ip, (self.home / "status.json").read_text())
        self.assertEqual(up.main(["run"]), 1)  # Guard inconsistent service response.
        self.sign.assert_called_once()
        self.command.reset_mock()
        self.latest.return_value = None
        self.assertEqual(up.main(["run"]), 0)
        self.command.assert_not_called()

    def test_offline_or_mismatched_target_never_downloads_or_signs(self):
        for result in ("", self.serial + " device Other", self.serial + " offline Q80B",
                       "another:26101 device Q80B"):
            self.command.side_effect = None
            self.command.return_value = result
            self.assertEqual(up.main(["run"]), 1)
            self.assertEqual(up.load(), self.cfg)
        self.sign.assert_not_called()
        self.read.assert_not_called()

    def test_invalid_widgets_never_signed(self):
        bad = ZipInfo("media/test.png")
        bad.external_attr = 0o120777 << 16
        for item in ("../escape.js", "/app.js", "APP.JS", "author-signature.xml", "worker.py",
                     "COM3.js", "media/X.wgt", "unapproved.cmd", "media\\bad.png", bad):
            if item == "media\\bad.png":
                # ZipFile on Windows converts backslashes on write. Preserve the raw entry.
                self.make_widget("media/bad.png")
                self.widget.write_bytes(self.widget.read_bytes().replace(b"media/bad.png", b"media\\bad.png"))
            else:
                self.make_widget(item)
            with self.assertRaises(up.UpdateError, msg=str(item)):
                up.unpack(self.widget, self.temp / "extracted", up.baseline())
        self.assertFalse((self.temp / "escape.js").exists())
        self.assertFalse((self.temp / "extracted").exists())

    def test_rejects_another_identity_permissions_and_version(self):
        for old, new in ((b"VelaTVQ80B", b"AnotherApp"), (b"internet", b"other"),
                         (up.baseline().encode(), b"99.9.9")):
            self.make_widget(manifest=self.manifest.replace(old, new))
            with self.assertRaises(up.UpdateError):
                up.unpack(self.widget, self.temp / "extracted", up.baseline())

    def test_tampering_and_sign_failure_leave_version_intact(self):
        self.read.return_value = [b"tampered"]
        self.assertEqual(up.main(["run"]), 1)
        self.sign.assert_not_called()
        self.read.return_value = [self.widget.read_bytes()]
        self.sign.side_effect = subprocess.TimeoutExpired("private", 1)
        self.assertEqual(up.main(["run"]), 1)
        self.assertEqual(up.load(), self.cfg)
        self.assertNotIn("private", (self.home / "status.json").read_text())
        self.assertTrue(all(call.args[0][1] == "devices" for call in self.command.call_args_list))

    def test_successful_process_exit_alone_is_not_confirmation(self):
        for result in ("", "install failed", "failure: install completed"):
            self.command.side_effect = lambda a, **kw: self.tv(a, **kw) if a[1] == "devices" else result
            self.assertEqual(up.main(["run"]), 1)
            self.assertEqual(up.load(), self.cfg)

    def test_verify_only_never_touches_tv_state_or_scheduler(self):
        self.settings.unlink()
        self.assertEqual(up.main(["verify"]), 0)
        self.assertFalse(self.settings.exists())
        self.sign.assert_not_called()
        self.command.assert_not_called()
        self.enable.assert_not_called()

    def test_setup_provisions_local_copy_after_confirmation_and_disable_forgets_device(self):
        with patch.object(sys, "platform", "win32"):
            self.assertEqual(up.main(self.args("setup")), 0)
        self.assertFalse(self.sign.call_args.kwargs["unattended"])
        self.enable.assert_called_once()
        folder = self.enable.call_args.args[1].parent
        modules = {p.relative_to(folder).as_posix() for p in folder.rglob("*") if p.is_file()}
        self.assertEqual(modules, set(up.MODULES))
        self.assertEqual(up.load()["installed"], up.baseline())
        self.assertEqual(up.main(["disable"]), 0)
        self.assertFalse(self.settings.exists())
        self.assertFalse((self.home / "status.json").exists())
        self.disable.assert_called_once()

    def test_enable_existing_installation_and_failure_rollback(self):
        with patch.object(sys, "platform", "win32"):
            self.enable.side_effect = RuntimeError("offline")
            self.assertEqual(up.main(self.args("enable") + ["--installed", "0.6.0"]), 1)
            self.assertEqual(up.load(), self.cfg)
            self.enable.side_effect = None
            self.assertEqual(up.main(self.args("enable") + ["--installed", "0.6.0-beta.1"]), 0)
            self.assertEqual(up.load()["installed"], "0.6.0")
        self.sign.assert_not_called()

    def test_bad_target_is_never_used(self):
        for address in ("127.0.0.1", "localhost", "0.0.0.0", "224.1.1.1", "8.8.8.8"):
            with self.assertRaises(up.UpdateError):
                up.check_ip(address)
        self.command.assert_not_called()
