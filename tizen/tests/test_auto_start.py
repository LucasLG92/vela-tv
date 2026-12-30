"""Only virtual time, a simulated paired TV and a fake scheduler."""
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
import auto_start as auto


class ReconnectTest(unittest.TestCase):
    def setUp(self):
        self.home = Path(self.enterContext(tempfile.TemporaryDirectory()))
        self.enterContext(patch.object(auto.up, "HOME", self.home))
        self.config = {"target": "sample"}
        self.enterContext(patch.object(auto.up, "load", return_value=self.config))
        self.time = self.enterContext(patch.object(auto.time, "time", return_value=2000))
        self.open = self.enterContext(patch.object(auto.up, "launch", return_value="OK"))
        self.connect = self.enterContext(patch.object(auto.up, "connect_configured"))
        self.task = self.enterContext(patch.object(auto, "task"))
        self.folder = self.home / "assistant" / auto.up.baseline()

    def enable(self):
        for item in auto.up.MODULES:
            p = self.folder / item
            p.parent.mkdir(parents=True, exist_ok=True)
            p.touch()
        auto.enable()
        self.task.enable_start.assert_called_once_with(Path(sys.executable), self.folder / "updater.py")

    def tick(self, *, error=None, after=60):
        self.connect.side_effect = error
        self.time.return_value += after
        return auto.poll()

    def offline(self, count=2):
        for _ in range(count):
            self.tick(error=auto.up.TVOffline("offline"))

    def test_once_after_two_misses_never_at_setup_or_on_a_single_miss(self):
        self.enable()
        self.tick()
        self.offline(1)
        self.tick()
        self.open.assert_not_called()
        self.offline()
        self.assertEqual(self.tick(), "OK")
        for _ in range(6):
            self.tick()
        self.open.assert_called_once_with(self.config)
        self.offline()
        self.tick()
        self.assertEqual(self.open.call_count, 2)

    def test_sleep_repeated_poll_and_identity_failure_reset_or_suppress_triggers(self):
        self.enable()
        self.offline()
        self.tick(after=600)
        self.offline(1)
        self.tick(error=auto.up.TVOffline(), after=2)
        self.tick()
        self.offline()
        with self.assertRaises(auto.up.UpdateError):
            self.tick(error=auto.up.UpdateError("target changed"))
        self.tick()
        self.open.assert_not_called()

    def test_launch_timeout_does_not_repeat_and_disable_leaves_update_task_alone(self):
        self.enable()
        self.offline()
        self.open.side_effect = auto.up.UpdateError("timeout")
        with self.assertRaises(auto.up.UpdateError):
            self.tick()
        self.tick()
        self.open.assert_called_once()
        auto.disable()
        self.task.disable_start.assert_called_once()
        self.task.disable.assert_not_called()
        self.assertFalse(auto.state_path().exists())
        self.connect.reset_mock()
        self.tick()
        self.connect.assert_not_called()

    def test_only_a_provisioned_install_can_enable_without_persisting_device_info(self):
        self.tick()
        with self.assertRaises(auto.up.UpdateError):
            auto.enable()
        self.connect.assert_not_called()
        self.task.enable_start.assert_not_called()
        self.enable()
        self.assertNotIn("sample", auto.state_path().read_text(encoding="utf-8"))
