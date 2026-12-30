"""Offline tests for the Windows helper's public Samsung feed and downloads."""
import hashlib
import io
import json
from pathlib import Path
import sys
import tempfile
import unittest
from unittest.mock import patch
from urllib.request import Request

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import update_feed as feed


CONTENT = b"example widget"
HASH = hashlib.sha256(CONTENT).hexdigest()


class Reply(io.BytesIO):
    status = 200

    def getheader(self, name):
        return None


def published(version="0.6.1", **changes):
    tag = f"tizen-v{version}-beta.1"
    name = f"Vela-Tizen-{version}-unsigned.wgt"
    path = f"{feed.DOWNLOAD}/{tag}/"
    asset = dict(state="uploaded", name=name, size=len(CONTENT),
                 browser_download_url=path + name, digest="sha256:" + HASH)
    record = dict(tag_name=tag, draft=False, prerelease=True,
                  published_at="2026-01-01T10:00:00Z", assets=[asset])
    return {**record, **changes}


def fallback(record, repeat=1):
    asset = record["assets"][0]
    asset["digest"] = None
    raw = (f"{HASH}  sample.zip\n" + f"{HASH}  {asset['name']}\n" * repeat).encode()
    record["assets"].append(dict(name="SHA256SUMS", state="uploaded", size=len(raw),
                                 browser_download_url=f"{feed.DOWNLOAD}/{record['tag_name']}/SHA256SUMS",
                                 digest="sha256:" + hashlib.sha256(raw).hexdigest()))
    return raw


class UpdateFeedTests(unittest.TestCase):
    def setUp(self):
        client = patch.object(feed._client, "open")
        self.fetch = client.start()
        self.addCleanup(client.stop)
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.out = Path(tmp.name) / "updates" / "new.wgt"

    def respond(self, releases, *responses):
        self.fetch.side_effect = [Reply(json.dumps(releases).encode()), *responses]

    def test_select_latest_by_number_and_download_to_new_folder(self):
        self.respond([published("0.9.9"), published("0.11.0"), published("0.10.1")], Reply(CONTENT))
        update = feed.latest("0.9.9-beta.1")
        self.assertEqual(update.version, "0.11.0")
        self.assertEqual(update.digest, HASH)
        self.assertEqual(feed.download(update, self.out), self.out)
        self.assertEqual(self.out.read_bytes(), CONTENT)
        self.assertEqual([x.args[0].full_url for x in self.fetch.call_args_list],
                         [feed.API, f"{feed.DOWNLOAD}/{update.tag}/{update.name}"])

    def test_ignore_unpublished_android_wrong_tags_and_downgrades(self):
        self.respond([published("0.6.0"), published("0.6.1"), published("3.0.14", tag_name="v3.0.14"),
                      published("1.0.1", draft=True), published("1.0.2", published_at=None),
                      published("1.0.3", prerelease=False), published("1.0.4", tag_name="tizen-v1.0.4-beta.2"),
                      published("1.0.5", tag_name="tizen-v1.0.5-beta.1.bad"), published("00.12.0")])
        self.assertIsNone(feed.latest("0.6.1"))
        with self.assertRaises(feed.FeedError):
            feed.latest("0.6.1.other")
        self.assertEqual(self.fetch.call_count, 1)

    def test_bad_release_does_not_silently_select_an_older_release(self):
        for field, value in (("name", "a.wgt"), ("size", True), ("size", 0), ("state", "new"),
                             ("size", feed.MAX_WIDGET + 1), ("digest", "unknown:" + HASH),
                             ("browser_download_url", "https://github.com/another/repo/new.wgt")):
            data = published("0.7.0")
            data["assets"][0][field] = value
            self.respond([published(), data])
            with self.subTest(field=field, value=value), self.assertRaises(feed.FeedError):
                feed.latest()

    def test_allow_only_https_asset_redirects(self):
        redirect = feed._ReleaseRedirect()
        request = Request(feed.DOWNLOAD + "/release/widget.wgt")
        for url in ("http://release-assets.githubusercontent.com/file",
                    "https://release-assets.githubusercontent.com.example.org/file",
                    "https://release-assets.githubusercontent.com@example.org/file",
                    "https://objects.githubusercontent.com:443/file"):
            with self.subTest(url=url), self.assertRaises(feed.FeedError):
                redirect.redirect_request(request, None, 302, "", {}, url)
        url = "https://release-assets.githubusercontent.com/path"
        with self.assertRaises(feed.FeedError):
            redirect.redirect_request(Request(feed.API), None, 302, "", {}, url)
        self.assertEqual(redirect.redirect_request(request, None, 302, "", {}, url).full_url, url)

    def test_download_rejects_mismatch_and_keeps_old_file_without_checksum_retry(self):
        self.out.parent.mkdir()
        self.out.write_bytes(b"old")
        data = published()
        fallback(data)
        data["assets"][0]["digest"] = "sha256:" + HASH
        for body in (CONTENT + b".", CONTENT[:-1], CONTENT.upper()):
            self.respond([data], Reply(body))
            with self.subTest(body=body), self.assertRaises(feed.FeedError):
                feed.download(feed.latest(), self.out)
            self.assertEqual(self.out.read_bytes(), b"old")
            self.assertEqual(list(self.out.parent.iterdir()), [self.out])
        self.assertEqual(self.fetch.call_count, 6)

    def test_digest_fallback_reads_exact_filename(self):
        data = published()
        self.respond([data], Reply(fallback(data)), Reply(CONTENT))
        self.assertEqual(feed.download(feed.latest(), self.out).read_bytes(), CONTENT)
        self.assertTrue(self.fetch.call_args_list[1].args[0].full_url.endswith("/SHA256SUMS"))

    def test_digest_fallback_rejects_missing_duplicate_or_tampered_checksums(self):
        for repeat in (0, 1, 2):
            data = published()
            raw = fallback(data, repeat)
            self.respond([data], Reply(raw.upper() if repeat == 1 else raw))
            with self.subTest(repeat=repeat), self.assertRaises(feed.FeedError):
                feed.latest()

    def test_network_and_metadata_errors_are_bounded_and_do_not_leak_urls(self):
        for response in (Reply(b"{"), Reply(b"null"), Reply(b" " * (feed.MAX_FEED + 1)),
                         TimeoutError("private query string")):
            self.fetch.side_effect = [response]
            with self.assertRaises(feed.FeedError) as raised:
                feed.latest()
            self.assertNotIn("private", str(raised.exception))


if __name__ == "__main__":
    unittest.main()
