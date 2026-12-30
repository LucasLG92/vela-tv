"""Exercise the CLI workflow without network calls, signing material or a television."""
import subprocess
import sys
import unittest
from pathlib import Path
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT))
import install
import locales


class InstallTest(unittest.TestCase):
    def test_bundle_is_current(self):
        self.assertEqual(locales.bundle(), (ROOT/'web/locales.js').read_text(encoding='utf-8'))

    def test_targeted_install_uses_signed_name_then_starts_app(self):
        widget = ROOT / 'out' / 'Vela-Tizen-0.3.0.wgt'
        with patch.object(install.shutil, 'which', return_value='tizen'), \
             patch.object(install.package, 'build', return_value=widget) as make, \
             patch.object(subprocess, 'run') as run:
            self.assertEqual(install.install('test_tv', 'developer'), widget)
            self.assertEqual(make.call_args.args[2], 'developer')
            self.assertEqual([x.args[0][1:] for x in run.call_args_list], [
                ['install','-t','test_tv','--name',widget.name,'--','.'],
                ['run','-t','test_tv','-p','VelaTVQ80B.Vela']])
            self.assertTrue(all(x.kwargs['check'] for x in run.call_args_list))

    def test_signed_build_failure_never_falls_back_to_an_old_package(self):
        with patch.object(install.shutil, 'which', return_value='tizen'), \
             patch.object(install.package, 'build', side_effect=ValueError()), \
             patch.object(subprocess, 'run') as run:
            with self.assertRaises(ValueError):
                install.install('tv', 'developer')
            run.assert_not_called()

    def test_requires_named_target_and_profile(self):
        for target, profile in [('', 'dev'), ('--help','dev'), ('tv','')]:
            with self.assertRaises(ValueError):
                install.install(target, profile)
