"""Host checks. No TV, signing profile or SDK is needed."""
import importlib.util
from pathlib import Path
import shutil
import struct
import tempfile
import unittest
from unittest.mock import patch
from xml.etree import ElementTree
from zipfile import ZipFile

root = Path(__file__).resolve().parents[1]
spec = importlib.util.spec_from_file_location("vela_tizen_package", root / "package.py")
package = importlib.util.module_from_spec(spec)
spec.loader.exec_module(package)


class PackageTest(unittest.TestCase):
    def setUp(self):
        work = tempfile.TemporaryDirectory()
        self.addCleanup(work.cleanup)
        self.base = Path(work.name)
        self.web = self.base / "web"
        self.out = self.base / "out"
        (self.web / "media").mkdir(parents=True)
        for name in package.FILES:
            (self.web / name).write_bytes(b"fixture")
        shutil.copyfile(root / "web/config.xml", self.web / "config.xml")
        (self.web / "icon.png").write_bytes(
            b"\x89PNG\r\n\x1a\n\x00\x00\x00\rIHDR" + struct.pack(">II", 117, 117))
        media = {"media/demo.mp4", "media/InterVariable.ttf", "media/credits.txt", "media/OFL.txt"}
        for name in media:
            (self.web / name).write_bytes(b"demo")
        self.expected = set(package.FILES) | media

    def test_samsung_manifest(self):
        ns = {"w": "http://www.w3.org/ns/widgets", "t": "http://tizen.org/ns/widgets"}
        tree = ElementTree.parse(self.web / "config.xml")
        app = tree.find("t:application", ns)
        self.assertRegex(app.get("package"), r"^[A-Za-z0-9]{10}$")
        self.assertEqual(app.get("id"), app.get("package") + ".Vela")
        self.assertEqual(app.get("required_version"), "6.5")
        self.assertEqual(tree.find("t:profile", ns).get("name"), "tv-samsung")
        self.assertEqual(tree.find("w:content", ns).get("src"), "index.html")
        self.assertEqual(tree.find("w:icon", ns).get("src"), "icon.png")
        self.assertEqual({el.get("name") for el in tree.findall("t:privilege", ns)},
                         {"http://tizen.org/privilege/tv.inputdevice",
                          "http://tizen.org/privilege/internet",
                          "http://tizen.org/privilege/appmanager.launch",
                          "http://tizen.org/privilege/application.info",
                          "http://tizen.org/privilege/tv.window",
                          "http://tizen.org/privilege/filesystem.read",
                          "http://tizen.org/privilege/externalstorage",
                          "http://developer.samsung.com/privilege/voicecontrol"})
        policy = tree.findtext("t:content-security-policy", namespaces=ns)
        self.assertIn("media-src 'self' https:", policy)
        self.assertIn("connect-src 'self' https:", policy)
        self.assertIn("img-src 'self' data: blob: file: https:", policy)
        self.assertIn("script-src 'self' file:;", policy)
        self.assertNotIn("http:", policy)

    def test_unsigned_is_reproducible_and_scoped(self):
        for name in [".env", "extra.js", "media/other.xml", "media/playlist.m3u",
                     "media/.hidden.jpg", "media/private.p12", "media/private.txt"]:
            (self.web / name).write_bytes(b"exclude")
        file = package.build(self.web, self.out)
        data = file.read_bytes()
        self.assertTrue(file.name.endswith("-unsigned.wgt"))
        with ZipFile(file) as archive:
            self.assertEqual(set(archive.namelist()), self.expected)
            self.assertIsNone(archive.testzip())
            for name in archive.namelist():
                self.assertEqual(archive.read(name), (self.web / name).read_bytes())
        self.assertEqual(data, package.build(self.web, self.out).read_bytes())

    def test_missing_asset_and_invalid_icon(self):
        (self.web / "icon.png").write_bytes(b"invalid")
        with self.assertRaisesRegex(ValueError, "117"):
            package.build(self.web, self.out)
        (self.web / "index.html").unlink()
        with self.assertRaisesRegex(ValueError, "index.html"):
            package.build(self.web, self.out)

    def test_linked_media_is_rejected(self):
        outside = self.base / "outside.png"
        outside.write_bytes(b"exclude")
        try:
            (self.web / "media/linked.png").symlink_to(outside)
        except OSError:
            self.skipTest("Host does not allow symlinks")
        with self.assertRaisesRegex(ValueError, "linked"):
            package.build(self.web, self.out)

    def test_signing_requires_existing_cli_and_both_signatures(self):
        with patch.object(package.shutil, "which", return_value=None):
            with self.assertRaisesRegex(ValueError, "CLI missing"):
                package.build(self.web, self.out, "Test")
        with self.assertRaisesRegex(ValueError, "profile name"):
            package.build(self.web, self.out, "Test & invalid")

        def fake_cli(args, cwd, check):
            self.assertTrue(check)
            self.assertEqual(args, ["cli", "package", "-t", "wgt", "-s", "Test", "--", "."])
            with ZipFile(Path(cwd) / "Vela.wgt", "w") as archive:
                for name in self.expected:
                    archive.write(Path(cwd) / name, name)
                for name in signatures:
                    archive.writestr(name, "unit test")

        with patch.object(package.shutil, "which", return_value="cli"), \
                patch.object(package.subprocess, "run", side_effect=fake_cli):
            signatures = {"author-signature.xml"}
            with self.assertRaisesRegex(ValueError, "signature"):
                package.build(self.web, self.out, "Test")
            self.assertFalse(list(self.out.glob("*.wgt")))
            signatures.add("signature1.xml")
            result = package.build(self.web, self.out, "Test")
            self.assertNotIn("unsigned", result.name)
            with ZipFile(result) as signed:
                self.assertEqual(set(signed.namelist()), self.expected | signatures)


if __name__ == "__main__":
    unittest.main()
