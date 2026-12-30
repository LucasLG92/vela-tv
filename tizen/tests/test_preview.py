"""Loopback-only checks. The LAN selector consumes mock interface descriptions."""
import http.client
from pathlib import Path
import subprocess
import sys
import tempfile
import threading
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import preview


class PreviewTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        temp = tempfile.TemporaryDirectory()
        cls.addClassCleanup(temp.cleanup)
        root = Path(temp.name).resolve() / "web"
        (root / "media").mkdir(parents=True)
        (root / "index.html").write_bytes(b"<head>" + preview.WEBAPIS + b"</head>")
        (root / "app.css").write_bytes(b"body{}")
        (root / "media/test-1.jpg").write_bytes(b"picture")
        (root / "media/demo.mp4").write_bytes(b"0123456789")
        (root / "config.xml").write_bytes(b"config")
        (root / "key.js").write_bytes(b"unlisted")
        (root / "media/demo.html").write_bytes(b"unlisted")
        (root.parent / "secret").write_bytes(b"outside")
        cls.enterClassContext(patch.object(preview, "ROOT", root))
        cls.server = cls.enterClassContext(preview.PreviewServer())
        thread = threading.Thread(target=cls.server.serve_forever, args=(0.05,), daemon=True)
        thread.start()
        cls.addClassCleanup(thread.join, 2)
        cls.addClassCleanup(cls.server.shutdown)

    def request(self, name="", method="GET", byte_range=None, prefix=True):
        conn = http.client.HTTPConnection(*self.server.server_address, timeout=3)
        path = (self.server.prefix if prefix else "") + name
        try:
            conn.request(method, path, headers={"Range": byte_range} if byte_range else {})
            reply = conn.getresponse()
            return reply.status, reply.headers, reply.read()
        finally:
            conn.close()

    def test_preview_omits_sdk_and_does_not_change_source(self):
        self.assertRegex(self.server.url, r"^http://127\.0\.0\.1:[0-9]+/[0-9a-f]{6}/$")
        status, headers, body = self.request()
        self.assertEqual((status, body), (200, b"<head></head>"))
        self.assertIn(preview.WEBAPIS, (preview.ROOT / "index.html").read_bytes())
        self.assertEqual(int(headers["Content-Length"]), len(body))
        self.assertEqual(self.request("index.html")[2], body)
        self.assertEqual(self.request("app.css?v=1")[2], b"body{}")
        self.assertEqual(self.request("media/test-1.jpg")[2], b"picture")
        self.assertEqual(self.request("media/test-1.jpg", "HEAD")[2], b"")

    def test_tv_keyboard_can_omit_trailing_slash(self):
        status, headers, body = self.request(self.server.prefix[:-1], prefix=False)
        self.assertEqual((status, headers['Location'], body), (302, self.server.prefix, b""))

    def test_read_only_and_listed_files_only(self):
        for path in ["/", "/index.html", "/invalid/app.css"]:
            self.assertEqual(self.request(path, prefix=False)[0], 404)
        for name in ["config.xml", "key.js", "media/", "media/demo.html", "../secret",
                     "media/../config.xml", "%2e%2e/secret", "icon.png"]:
            self.assertEqual(self.request(name)[0], 404, name)
        self.assertEqual(self.request(method="POST")[0], 501)

    def test_media_range(self):
        for header, status, content_range, data in [
            (None, 200, None, b"0123456789"),
            ("bytes=0-1", 206, "bytes 0-1/10", b"01"),
            ("bytes=5-", 206, "bytes 5-9/10", b"56789"),
            ("bytes=8-99", 206, "bytes 8-9/10", b"89"),
            ("bytes=-3", 206, "bytes 7-9/10", b"789"),
            ("bytes=10-", 416, "bytes */10", b""),
            ("bytes=5-3", 416, "bytes */10", b""),
            ("bytes=1-2,7-9", 416, "bytes */10", b""),
        ]:
            for method in ["GET", "HEAD"]:
                code, headers, body = self.request("media/demo.mp4", method, header)
                self.assertEqual(code, status)
                self.assertEqual(body, data if method == "GET" else b"")
                self.assertEqual(headers.get("Content-Range"), content_range)
                self.assertEqual(int(headers["Content-Length"]), len(data))
                if status < 400:
                    self.assertEqual(headers["Accept-Ranges"], "bytes")
                    self.assertEqual(headers["Content-Type"], "video/mp4")

    def test_loopback_and_local_address_selection(self):
        self.assertTrue(self.server.verify_request(None, ("127.0.0.1", 1234)))
        self.assertFalse(self.server.verify_request(None, ("203.0.113.1", 1234)))
        local = preview.PRIVATE[0].network_address + 7
        with patch.dict(preview.os.environ, SystemRoot="Windows"), patch.object(subprocess, "run") as run:
            run.return_value.stdout = b"127.0.0.1/8\n203.0.113.1/24\n0.0.0.0/0\n"
            with self.assertRaises(OSError):
                preview.lan_interface()
            run.return_value.stdout += f"{local}/24\r\n".encode()
            self.assertEqual(preview.lan_interface().ip, local)

    def test_expiration(self):
        with preview.PreviewServer() as server, patch.object(server, "handle_request") as handle:
            with patch.object(preview.time, "monotonic", side_effect=[100, 1899.9, 1900]):
                server.serve_for()
            self.assertEqual(handle.call_count, 1)
            self.assertAlmostEqual(server.timeout, 0.1)


if __name__ == "__main__":
    unittest.main()
