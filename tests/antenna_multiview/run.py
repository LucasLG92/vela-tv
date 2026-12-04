"""Run on an explicitly selected Android TV emulator with the matching Vela.apk installed."""
import argparse
import os
from pathlib import Path
import subprocess
import tempfile
import uuid

p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--serial', required=True)
p.add_argument('--adb-port', default='5037')
p.add_argument('--captures', type=Path)
args = p.parse_args()
fixture = Path(__file__).resolve().parent
repo = fixture.parents[1]
sdk = Path(os.environ['ANDROID_HOME'])
jdk = Path(os.environ['JAVA_HOME']) / 'bin'
bt = max((sdk / 'build-tools').iterdir(), key=lambda path: tuple(map(int, path.name.split('.'))))
android = sdk / 'platforms/android-36/android.jar'
exe, batch = ('.exe', '.bat') if os.name == 'nt' else ('', '')
adb = [sdk / ('platform-tools/adb' + exe), '-P', args.adb_port, '-s', args.serial]
component = 'tv.vela.fixture.antenna/tv.vela.launcher.AntennaMultiviewTest'


def run(cmd):
    return subprocess.run(list(map(str, cmd)), check=True, text=True, stdout=subprocess.PIPE).stdout


assert run(adb + ['shell', 'getprop', 'ro.kernel.qemu']).strip() == '1', 'Owned emulator required'
assert 'feature:android.software.live_tv' in run(adb + ['shell', 'pm', 'list', 'features']), 'TIF required'
with tempfile.TemporaryDirectory() as work:
    out = Path(work)
    classes = out / 'classes'
    classes.mkdir()
    run([bt / ('aapt2' + exe), 'compile', '--dir', fixture / 'res', '-o', out / 'res.zip'])
    run([bt / ('aapt2' + exe), 'link', '-o', out / 'base.apk', '-I', android, '--manifest', fixture / 'AndroidManifest.xml',
         '--min-sdk-version', '26', '--target-sdk-version', '30', out / 'res.zip'])
    cp = os.pathsep.join(map(str, [repo / 'out/classes', android]))
    run([jdk / ('javac' + exe), '-source', '8', '-target', '8', '-encoding', 'UTF-8', '-cp', cp, '-d', classes,
         fixture / 'FixtureInput.java', fixture / 'AntennaMultiviewTest.java', repo / 'tests/TestEmulator.java'])
    run([jdk / ('jar' + exe), 'cf', out / 'classes.jar', '-C', classes, '.'])
    run([bt / ('d8' + batch), '--min-api', '26', '--lib', android, '--classpath', repo / 'out/classes.jar', '--output', out, out / 'classes.jar'])
    run([jdk / ('jar' + exe), 'uf', out / 'base.apk', '-C', out, 'classes.dex'])
    run([bt / ('zipalign' + exe), '-f', '4', out / 'base.apk', out / 'aligned.apk'])
    run([bt / ('apksigner' + batch), 'sign', '--ks', repo / 'vela.keystore', '--ks-pass', 'pass:vela-local', '--out', out / 'fixture.apk', out / 'aligned.apk'])
    run(adb + ['install', '-r', str(out / 'fixture.apk')])
    try:
        token = uuid.uuid4().hex if args.captures else ''
        result = []
        command = adb + ['shell', 'am', 'instrument', '-w']
        if token:
            args.captures.mkdir(parents=True, exist_ok=True)
            command.extend(['-e', 'capture', token])
        with subprocess.Popen(list(map(str, command + [component])), stdout=subprocess.PIPE, text=True) as process:
            for line in process.stdout:
                print(line, end='', flush=True)
                result.append(line)
                if token and line.startswith('INSTRUMENTATION_STATUS: capture='):
                    edition = line.strip().split('=')[-1]
                    assert edition in ('Full', 'Lite')
                    image = (args.captures / ('vela-tif-' + edition + '.png')).resolve()
                    run(adb + ['emu', 'screenrecord', 'screenshot', str(image)])
                    assert image.stat().st_size > 100, 'Empty emulator screenshot'
                    run(adb + ['shell', 'echo 1 > /data/local/tmp/vela-tif-' + token + '-' + edition])
            assert process.wait() == 0
        assert 'INSTRUMENTATION_CODE: -1' in ''.join(result), 'TIF fixture failed'
    finally:
        if args.captures:
            for edition in ('Full', 'Lite'):
                run(adb + ['shell', 'rm', '-f', '/data/local/tmp/vela-tif-' + token + '-' + edition])
        run(adb + ['uninstall', 'tv.vela.fixture.antenna'])
