"""Create a synthetic anamorphic movie with timed Blu-ray PGS display sets."""
from pathlib import Path
import struct
import subprocess
import tempfile


def display_set(second, number, visible):
    """A 320x180 composition containing a solid green 64x36 object at (32,108)."""
    def segment(kind, data):
        pts = second * 90000
        return b'PG' + struct.pack('>IIBH', pts, pts, kind, len(data)) + data

    composition = struct.pack('>HHBHBBBB', 320, 180, 0x10, number, 0x80, 0, 0, int(visible))
    if visible:
        composition += struct.pack('>HBBHH', 0, 0, 0, 32, 108)
    data = segment(0x16, composition)
    if visible:
        data += segment(0x17, struct.pack('>BBHHHH', 1, 0, 32, 108, 64, 36))
        data += segment(0x14, bytes([0, 0, 1, 145, 34, 54, 255]))
        # PGS run length 64 with palette index 1, followed by end-of-line.
        pixels = bytes([0, 0xc0, 64, 1, 0, 0]) * 36
        obj = struct.pack('>HBB', 0, 0, 0xc0) + (len(pixels) + 4).to_bytes(3, 'big')
        data += segment(0x15, obj + struct.pack('>HH', 64, 36) + pixels)
    return data + segment(0x80, b'')


def make_movie(movie):
    with tempfile.TemporaryDirectory() as tmp:
        subtitles = Path(tmp) / 'green.sup'
        subtitles.write_bytes(b''.join(display_set(t, i, i % 2 == 0)
                                       for i, t in enumerate(range(1, 32, 3))))
        subprocess.run([
            'ffmpeg', '-hide_banner', '-loglevel', 'error', '-nostdin', '-y',
            '-f', 'lavfi', '-i', 'color=c=black:s=320x180:r=12:d=33',
            '-i', str(subtitles), '-map', '0:v', '-map', '1:s',
            '-vf', 'setsar=3/4', '-c:v', 'libx264', '-preset', 'ultrafast',
            '-g', '12', '-c:s', 'copy', '-metadata:s:s:0', 'title=Green PGS',
            '-metadata:s:s:0', 'language=spa', '-disposition:s:0', '0', str(movie)
        ], check=True)


if __name__ == '__main__':
    import sys
    make_movie(Path(sys.argv[1]))
