"""Serve four synthetic HLS channels with distinct pictures/tones on owned loopback."""
import argparse
import json
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
import shutil
import subprocess
import threading
from urllib.parse import parse_qs, urlsplit

parser = argparse.ArgumentParser()
parser.add_argument("--media-dir", type=Path, required=True)
parser.add_argument("--port-file", type=Path, required=True)
args = parser.parse_args()
args.media_dir.mkdir(parents=True, exist_ok=True)

channels = [("Alpha", "blue", 440), ("Bravo", "green", 554),
            ("Charlie", "brown", 659), ("Delta", "purple", 784)]
for name, color, frequency in channels:
    directory = args.media_dir / name
    directory.mkdir(exist_ok=True)
    subprocess.run([
        "ffmpeg", "-loglevel", "error", "-nostdin", "-y",
        "-f", "lavfi", "-i", f"color=c={color}:size=320x180:rate=15",
        "-f", "lavfi", "-i", f"sine=frequency={frequency}:sample_rate=44100",
        "-t", "100", "-c:v", "libx264", "-threads", "1", "-preset", "ultrafast",
        "-vf", "drawbox=x=30:y=30:w=260:h=120:c=white:t=4,drawgrid=w=32:h=32:t=1:c=white@0.18",
        "-g", "30", "-sc_threshold", "0", "-c:a", "aac", "-b:a", "48k",
        "-hls_time", "2", "-hls_playlist_type", "vod", str(directory / "live.m3u8")
    ], check=True)
    with (directory / "live.ts").open("wb") as stream:
        for line in (directory / "live.m3u8").read_text().splitlines():
            if line.endswith(".ts"):
                with (directory / line).open("rb") as segment:
                    shutil.copyfileobj(segment, stream)

ts_requests = {}
request_lock = threading.Lock()

class Handler(SimpleHTTPRequestHandler):
    def do_GET(self):
        url = urlsplit(self.path)
        if url.path == "/fixture-ts-requests":
            user = parse_qs(url.query).get("user", [""])[0]
            with request_lock:
                replied = ",".join(sorted(ts_requests.get(user, ()))).encode("ascii")
            self.send_response(200)
            self.send_header("Content-Length", str(len(replied)))
            self.end_headers()
            self.wfile.write(replied)
            return
        if url.path == "/player_api.php":
            action = parse_qs(url.query).get("action", [""])[0]
            if not action:
                result = {"user_info": {"auth": 1, "status": "Active", "allowed_output_formats": ["m3u8"]},
                          "server_info": {"timezone": "UTC"}}
                username = parse_qs(url.query).get("username", [""])[0]
                if username == "single":
                    result["user_info"].update(max_connections="1", allowed_output_formats=["m3u8", "ts"])
            elif action == "get_live_categories":
                result = [{"category_id": "1", "category_name": "Fixture"}]
            elif action == "get_live_streams":
                result = [{"stream_id": number, "name": name, "category_id": "1", "stream_type": "live"}
                          for number, name in enumerate([*(entry[0] for entry in channels), "Failure"], start=101)]
            else:
                result = {}
            encoded = json.dumps(result).encode()
            self.send_response(200)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(encoded)))
            self.end_headers()
            self.wfile.write(encoded)
            return
        if url.path.startswith(("/live/demo/fixture/", "/live/single/fixture/")):
            user = url.path.split("/")[2]
            stream = url.path.rsplit("/", 1)[-1]
            for number, channel in enumerate(channels, start=101):
                if stream == f"{number}.ts":
                    with request_lock:
                        ts_requests.setdefault(user, set()).add(channel[0])
                    self.send_response(200)
                    self.send_header("Content-Type", "video/mp2t")
                    self.end_headers()
                    with (args.media_dir / channel[0] / "live.ts").open("rb") as media:
                        try:
                            shutil.copyfileobj(media, self.wfile)
                        except (BrokenPipeError, ConnectionResetError):
                            pass
                    return
                if stream == f"{number}.m3u8":
                    self.send_response(302)
                    self.send_header("Location", f"/xtream/{channel[0]}/live.m3u8")
                    self.end_headers()
                    return
            self.send_error(404)
            return
        if url.path.startswith("/xtream/"):
            self.path = self.path.removeprefix("/xtream")
        elif self.path.startswith("/Bravo/") and self.headers.get("User-Agent") != "Vela-Multiview-Fixture":
            self.send_error(403)
            return
        super().do_GET()

    def log_message(self, *_):
        pass

server = ThreadingHTTPServer(("127.0.0.1", 0), partial(Handler, directory=str(args.media_dir)))
port = server.server_address[1]
url = f"http://127.0.0.1:{port}"
playlist = "#EXTM3U\n"
for name in [*(entry[0] for entry in channels), "Failure"]:
    playlist += f'#EXTINF:-1 tvg-id="{name}",{name}\n'
    if name == "Bravo":
        playlist += "#EXTVLCOPT:http-user-agent=Vela-Multiview-Fixture\n"
    origin = "https://vela-multiview.invalid" if name == "Bravo" else url
    playlist += f"{origin}/{name}/live.m3u8\n"
(args.media_dir / "channels.m3u").write_text(playlist, encoding="utf-8")
args.port_file.write_text(str(port), encoding="utf-8")
server.serve_forever()
