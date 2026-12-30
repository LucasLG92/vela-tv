"""Verify Windows scheduling without changing any tasks or connecting to a TV."""
from datetime import datetime, timedelta
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
import unittest
from unittest.mock import patch
from xml.etree import ElementTree

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
import update_task


class UpdateTaskTest(unittest.TestCase):
    def setUp(self):
        temporary = tempfile.TemporaryDirectory()
        self.addCleanup(temporary.cleanup)
        folder = Path(temporary.name).resolve() / "Vela & Salón 'TV'"
        folder.mkdir()
        self.python = folder / 'python.exe'
        self.runner = folder / 'pythonw.exe'
        self.script = folder / 'update.py'
        for path in (self.python, self.runner, self.script):
            path.touch()
        self.run = self.enterContext(patch.object(subprocess, 'run'))
        self.enterContext(patch.object(sys, 'platform', 'win32'))
        self.enterContext(patch.dict(os.environ, {'SystemRoot': str(folder)}))

    def request(self):
        return json.loads(self.run.call_args.kwargs['input'])

    def test_interactive_network_timer_and_logon(self):
        self.run.return_value.stdout = b'on\r\n'
        now = datetime.now().replace(microsecond=0)
        update_task.enable(self.python, self.script)
        request = self.request()
        self.assertEqual(request['action'], 'enable')
        tree = ElementTree.fromstring(request['xml'])
        ns = {'': 'http://schemas.microsoft.com/windows/2004/02/mit/task'}
        def value(xpath):
            return tree.findtext(xpath, namespaces=ns)
        self.assertEqual(value('Triggers/LogonTrigger/UserId'), 'SELF')
        self.assertEqual(value('Triggers/LogonTrigger/Delay'), 'PT1M')
        self.assertEqual(value('Triggers/TimeTrigger/Repetition/Interval'), 'PT4H')
        start = datetime.fromisoformat(value('Triggers/TimeTrigger/StartBoundary'))
        self.assertLessEqual(now + timedelta(hours=4), start)
        self.assertLessEqual(start, datetime.now() + timedelta(hours=4))
        self.assertEqual(value('Principals/Principal/UserId'), 'SELF')
        self.assertEqual(value('Principals/Principal/LogonType'), 'InteractiveToken')
        self.assertEqual(value('Principals/Principal/RunLevel'), 'LeastPrivilege')
        self.assertEqual(value('Settings/RunOnlyIfNetworkAvailable'), 'true')
        self.assertEqual(value('Settings/WakeToRun'), 'false')
        self.assertEqual(value('Settings/MultipleInstancesPolicy'), 'IgnoreNew')
        self.assertEqual(value('Actions/Exec/Command'), str(self.runner))
        self.assertEqual(value('Actions/Exec/Arguments'), f'-I -B "{self.script}" run')
        self.assertEqual(value('Actions/Exec/WorkingDirectory'), str(self.script.parent))
        self.assertEqual(len(tree.findall('Actions/*', ns)), 1)
        command = self.run.call_args.args[0]
        self.assertNotIn(str(self.script), ' '.join(command))
        self.assertNotIn('-ExecutionPolicy', command)
        self.assertTrue(self.run.call_args.kwargs['check'])
        self.assertFalse(self.run.call_args.kwargs.get('shell', False))

    def test_status_and_disable_are_distinct_and_idempotent(self):
        self.run.return_value.stdout = b'off'
        self.assertFalse(update_task.status())
        self.assertEqual(self.request(), {'action': 'status', 'xml': ''})
        update_task.disable()
        self.assertEqual(self.request(), {'action': 'disable', 'xml': ''})
        self.run.return_value.stdout = b'on'
        self.assertTrue(update_task.status())
        with self.assertRaises(RuntimeError):
            update_task.disable()

    def test_conflicts_and_unconfirmed_changes_are_reported(self):
        for response in (b'foreign', b'?', b''):
            self.run.return_value.stdout = response
            with self.assertRaises(RuntimeError):
                update_task.enable(self.python, self.script)
            with self.assertRaises(RuntimeError):
                update_task.disable()
        self.run.return_value.stdout = b'off'
        with self.assertRaises(RuntimeError):
            update_task.enable(self.python, self.script)

    def test_missing_or_expandable_paths_do_not_register(self):
        for name in ('%TMP%.py', '$(Arg0).py', 'update.txt'):
            invalid = self.script.with_name(name)
            invalid.touch()
            with self.assertRaises(RuntimeError):
                update_task.enable(self.python, invalid)
        self.runner.unlink()
        with self.assertRaises(RuntimeError):
            update_task.enable(self.python, self.script)
        self.run.assert_not_called()

    def test_platform_and_scheduler_failures(self):
        with patch.object(sys, 'platform', 'linux'):
            with self.assertRaises(RuntimeError):
                update_task.status()
        self.run.assert_not_called()
        self.run.side_effect = subprocess.TimeoutExpired('powershell', 30)
        with self.assertRaises(RuntimeError):
            update_task.status()
