"""Check the exact downloadable preview kit, including its offline media."""
import hashlib
from pathlib import Path
import sys
import tempfile
import unittest
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT))
import bundle
import package
import preview


class BundleTest(unittest.TestCase):
    def test_public_download_matches_widget_and_checksums(self):
        with tempfile.TemporaryDirectory() as folder:
            out = Path(folder)
            kit, widget = bundle.build(out)
            checksums = (out / "SHA256SUMS").read_text(encoding="ascii").splitlines()
            for item in (kit, widget):
                self.assertIn(f"{hashlib.sha256(item.read_bytes()).hexdigest()}  {item.name}", checksums)
            prefix = kit.stem + "/"
            with ZipFile(kit) as source, ZipFile(widget) as app:
                self.assertEqual(preview.FILES, set(package.FILES) - {"config.xml"})
                for name in app.namelist():
                    self.assertEqual(source.read(prefix + "web/" + name), app.read(name))
                self.assertEqual(set(source.namelist()),
                                 {prefix + "web/" + name for name in app.namelist()} |
                                 {prefix + name for name in (*bundle.INCLUDE, "LICENSE")})
                self.assertTrue(set(app.namelist()).isdisjoint(package.SIGNATURES))
                self.assertFalse(any(name.endswith((".p12", ".pem", ".key", ".crt", ".apk", ".log"))
                                     for name in source.namelist()))
            bundle.build(out)
            self.assertEqual((out / "SHA256SUMS").read_text(encoding="ascii").splitlines(), checksums)
