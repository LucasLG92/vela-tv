"""Host-controlled permission grant: Android may kill Vela while Settings is visible."""
import re
import subprocess
import time
import xml.etree.ElementTree as ET


def run_flow(adb, integrated=False):
    adb=list(map(str,adb))
    pkg='tv.vela.launcher'
    owner='HomeActivity' if integrated else 'SettingsActivity'

    def call(*args):
        return subprocess.check_output(adb+list(args),timeout=30).decode('utf-8','replace')

    def alive(pid):
        return pid in call('shell','ps','-A','-o','PID').split()

    def phase(value):
        result=call('shell','am','instrument','-w','-e','phase',value,
                    'tv.vela.launcher.tests/tv.vela.launcher.AndroidUpdatePermissionTest')
        assert 'INSTRUMENTATION_CODE: -1' in result,result
        fields=dict(re.findall(r'^INSTRUMENTATION_RESULT: (\w+)=(.*)$',result,re.M))
        # am instrument can return its result before Android has retired the fixture process.
        end=time.monotonic()+10
        while alive(fields['pid']):
            assert time.monotonic()<end,'Fixture process did not exit'
            time.sleep(.1)
        return fields

    def nodes():
        call('shell','uiautomator','dump','/sdcard/vela-permission-test.xml')
        return list(ET.fromstring(call('exec-out','cat','/sdcard/vela-permission-test.xml')).iter('node'))

    def tap(node):
        x1,y1,x2,y2=map(int,re.findall(r'\d+',node.get('bounds')))
        call('shell','input','tap',str((x1+x2)//2),str((y1+y2)//2))

    def controls(label):
        matches=[n for n in nodes() if label in (n.get('text'),n.get('content-desc'))]
        return [n for n in matches if n.get('focusable')=='true'] or matches

    def click(label):
        matches=controls(label)
        assert len(matches)==1,f'Expected one control {label!r}, found {len(matches)}'
        if matches[0].get('focused')=='true':
            call('shell','input','keyevent','23')
        else:
            tap(matches[0])
            if any(n.get('focused')=='true' for n in controls(label)):
                call('shell','input','keyevent','23')

    def resumed():
        return [line.strip() for line in call('shell','dumpsys','activity','activities').splitlines()
                if 'topResumedActivity' in line or 'mResumedActivity' in line]

    def wait_top(*needles):
        end=time.monotonic()+12
        while time.monotonic()<end:
            if any(needle in line for line in resumed() for needle in needles):return
            time.sleep(.15)
        raise AssertionError(f'Did not resume {needles}: {resumed()}')

    def start_settings():
        # The public TV icon opens integrated Home; the explicit Settings entry opens standalone Settings.
        command=['shell','am','start','-n',pkg+'/.SettingsActivity']
        if integrated:command+=['-a','android.intent.action.MAIN','-c','android.intent.category.LEANBACK_LAUNCHER']
        call(*command)

    def open_updates():
        start_settings()
        wait_top(owner)
        click(labels['updatesLabel'])

    def begin_permission():
        click(labels['installLabel'])
        wait_top(settings)
        # Android 15 can route through a Settings trampoline before showing the permission.
        deadline=time.monotonic()+12
        while time.monotonic()<deadline:
            if any(n.get('package')==settings.rstrip('/') and
                   (n.get('checkable')=='true' or n.get('text')=='Vela') for n in nodes()):return
        raise AssertionError('Install permission controls did not appear')

    def wait_installer():
        try:
            wait_top('PackageInstallerActivity')
        except AssertionError as failed:
            visible=[n.get('text') for n in nodes() if n.get('text')]
            raise AssertionError(f'{failed}; installer screen: {visible}') from failed
        screen=nodes()
        assert any(n.get('text')=='Vela' for n in screen),'Installer did not name the target app'
        assert any(n.get('resource-id')=='android:id/button1' and n.get('enabled')=='true'
                   for n in screen),'Missing enabled system confirmation button'

    def back_from_settings():
        deadline=time.monotonic()+12
        next_back=0
        while time.monotonic()<deadline:
            activities=resumed()
            if activities and all(settings not in line for line in activities):return
            if activities and time.monotonic()>=next_back:
                call('shell','input','keyevent','4')
                next_back=time.monotonic()+1
            time.sleep(.15)
        raise AssertionError('Did not return from permission settings')

    def appop():
        result=call('shell','appops','get',pkg,'REQUEST_INSTALL_PACKAGES')
        match=re.search(r'REQUEST_INSTALL_PACKAGES: (allow|deny|ignore|default)',result)
        return match.group(1) if match else 'default'

    def grant():
        screen=nodes()
        # TV Settings lists a row for each app; handheld Settings opens Vela's switch directly.
        app=[n for n in screen if n.get('text')=='Vela']
        switches=[n for n in screen if n.get('checkable')=='true']
        assert len(app)==1,'Missing Vela permission row'
        if len(switches)==1:tap(switches[0])
        else:tap(app[0])
        end=time.monotonic()+5
        while appop()!='allow':
            assert time.monotonic()<end,'Real Settings did not grant permission'
            time.sleep(.1)

    settings=call('shell','cmd','package','resolve-activity','--brief','-a',
                  'android.settings.MANAGE_UNKNOWN_APP_SOURCES','-d','package:'+pkg).splitlines()[-1].split('/')[0]+'/'
    original=appop()
    prepared=False
    try:
        call('shell','am','force-stop',pkg)
        call('shell','input','keyevent','3')
        call('shell','appops','set',pkg,'REQUEST_INSTALL_PACKAGES','default')
        labels=phase('prepare')
        prepared=True
        open_updates()
        begin_permission()
        back_from_settings()
        wait_top(owner)
        assert any(n.get('text')==labels['denial'] for n in nodes()),'Permission denial was not explained'

        old_pid=call('shell','pidof',pkg+':home').strip()
        begin_permission()
        grant()
        if alive(old_pid):call('shell','am','kill',pkg)
        back_from_settings()
        # Some TV Settings panels are translucent. Android can remove the caller without
        # saving its Activity when granting permission, returning Back to the device launcher.
        launcher=call('shell','cmd','package','resolve-activity','--brief','-a',
                      'android.intent.action.MAIN','-c','android.intent.category.HOME').splitlines()[-1]
        reopened=not launcher.startswith(pkg+'/') and any(launcher in line for line in resumed())
        if reopened:
            start_settings()
        wait_installer()
        new_pid=call('shell','pidof',pkg+':home').strip()
        assert old_pid and new_pid and old_pid!=new_pid,'Test did not exercise process death'

        call('shell','input','keyevent','4')
        wait_top(pkg+'/.'+owner,pkg+'/.UpdatesActivity')
        if not controls(labels['installLabel']):open_updates()
        click(labels['installLabel'])
        wait_installer()
        call('shell','input','keyevent','4')
        wait_top(pkg+'/.'+owner,pkg+'/.UpdatesActivity')
        phase('consumed')
        for entry in ('SettingsActivity','HomeActivity'):
            phase('queue')
            call('shell','am','start','-n',pkg+'/.'+entry)
            wait_installer()
            call('shell','input','keyevent','4')
            wait_top(pkg+'/.'+entry,pkg+'/.UpdatesActivity')
            phase('consumed')
        return (f'PASS {owner} denial, grant and retry for {labels["installLabel"]}. '
                f'Process {old_pid} recreated as {new_pid}, reopened from launcher: {reopened}. Cold Settings and Home resumed the verified APK. '
                'Every system installation was cancelled.')
    finally:
        call('shell','am','force-stop',pkg)
        try:
            if prepared:phase('cleanup')
        finally:
            call('shell','appops','set',pkg,'REQUEST_INSTALL_PACKAGES',original)
            call('shell','rm','-f','/sdcard/vela-permission-test.xml')
