"""Native player/row reuse checks on an explicitly selected owned emulator."""
from pathlib import Path
from android_sdk import compile_jar
import argparse,os,subprocess,shutil,re,time

p=argparse.ArgumentParser()
p.add_argument('--serial',required=True);p.add_argument('--adb-port',default='5038')
p.add_argument('--lite',action='store_true');p.add_argument('--test',choices=['shared','up-next','library','uiux','navigation','tv-fixes','identity','recent-channel','voice','home-composition','widgets','remote','hls-redirect','auto-tune','scheduled-switches','discovery','catalog','home-personalization','home-editor','unified','migration','migration-seed','search-ux','efficiency','stream-playback','guide-focus','guide-titles','xmltv-schedule','app-replacement','favorite-widget','navigation-cost','app-visibility','now-playing','connection-shortcuts','folders','reading-backup','playback-tracks','profile-forms','app-menus','diagnostics','home-editor-flow','remote-flow','watch-later-flow','multiview'],default='shared')
p.add_argument('--art',type=Path,required=True);p.add_argument('--fixture',default='');p.add_argument('--language',default='es')
p.add_argument('--capture-panel',action='store_true',help='Save screenshots in the test results')
p.add_argument('--loopback-port',type=int,help='Optional adb reverse port for a silent local HLS fixture during the guide tour')
a=p.parse_args()
if a.loopback_port is not None and (not 1024<=a.loopback_port<=65535 or a.test!='discovery' or a.fixture!='sections' or a.lite):
 p.error('--loopback-port requires --test discovery --fixture sections and a local port in 1024..65535')
assert not(a.lite and a.test in ('library','home-composition','catalog','home-personalization','efficiency','stream-playback','multiview','xmltv-schedule','app-replacement'))
if a.test in ('now-playing','connection-shortcuts','folders','reading-backup','playback-tracks','profile-forms','app-menus','diagnostics','home-editor-flow','remote-flow','watch-later-flow') and (a.lite or a.fixture not in ('unified-full','unified-lite')):
 p.error(a.test+' requires --fixture unified-full or unified-lite on the unified APK')
if a.capture_panel and a.test not in ('now-playing','multiview'):
 p.error('--capture-panel is available for now-playing and multiview')
repo=Path(__file__).resolve().parents[1];root=repo/'lite' if a.lite else repo
sdk=Path(os.environ['ANDROID_HOME']);jdk=Path(os.environ['JAVA_HOME'])
android=compile_jar(sdk, a.lite)
bt=max((sdk/'build-tools').iterdir(),key=lambda d:tuple(map(int,d.name.split('.'))))
exe='.exe' if os.name=='nt' else '';bat='.bat' if os.name=='nt' else ''
adb=[sdk/('platform-tools/adb'+exe),'-P',a.adb_port,'-s',a.serial]
def run(args):return subprocess.run(list(map(str,args)),check=True)
assert subprocess.check_output(list(map(str,adb+['shell','getprop','ro.kernel.qemu']))).strip()==b'1','Owned emulator required'
cls={'shared':'AndroidRefinementTest','up-next':'AndroidUpNextTest','library':'AndroidLibraryDesignTest','uiux':'AndroidUiUxTest','navigation':'AndroidNavigationTest','tv-fixes':'AndroidTvRegressionTest','identity':'AndroidIdentityTest','recent-channel':'AndroidRecentChannelTest','voice':'AndroidVoiceTest','home-composition':'AndroidHomeCompositionTest','widgets':'AndroidWidgetsTest','remote':'AndroidRemoteTest','hls-redirect':'AndroidHlsRedirectTest','auto-tune':'AndroidAutoTuneTest','scheduled-switches':'AndroidScheduledSwitchesTest','discovery':'AndroidDiscoveryUiTest','catalog':'AndroidDiscoveryCatalogTest','home-editor':'AndroidHomeEditorTest','home-personalization':'AndroidHomePersonalizationTest','unified':'AndroidUnifiedTest','migration':'AndroidMigrationTest','migration-seed':'LiteMigrationSeedTest','search-ux':'AndroidSearchUxTest','efficiency':'AndroidEfficiencyTest','stream-playback':'AndroidStreamPlaybackTest','guide-focus':'AndroidGuideFocusTest','guide-titles':'AndroidGuideTitlesTest','xmltv-schedule':'XmlTvScheduleTest','app-replacement':'AndroidAppReplacementTest','favorite-widget':'AndroidFavoriteWidgetTest','navigation-cost':'AndroidNavigationCostTest','app-visibility':'AndroidAppVisibilityTest','now-playing':'AndroidNowPlayingTest','connection-shortcuts':'AndroidConnectionShortcutsTest','folders':'AndroidFolderNavigationTest','reading-backup':'AndroidReadingBackupTest','playback-tracks':'AndroidPlaybackTracksTest','profile-forms':'AndroidProfileFormsTest','app-menus':'AndroidAppMenusTest','diagnostics':'AndroidDiagnosticsFlowTest','home-editor-flow':'AndroidHomeEditorFlowTest','remote-flow':'AndroidRemoteFlowTest','watch-later-flow':'AndroidWatchLaterFlowTest','multiview':'AndroidMultiviewTest'}[a.test]
if a.test=='discovery' and (a.lite or a.fixture=='unified-lite'):cls='LiteDiscoveryUiTest'
if a.lite and a.test=='auto-tune':cls='LiteAutoTuneTest'
if a.lite and a.test=='tv-fixes':cls='LiteTvRegressionTest'
if a.lite and a.test=='recent-channel':cls='LiteRecentChannelTest'
out=root/('out/refinement-'+a.test+('-'+a.fixture if a.test in ('discovery','favorite-widget','app-visibility','now-playing','connection-shortcuts','folders','reading-backup','playback-tracks','profile-forms','app-menus','diagnostics','home-editor-flow','remote-flow','watch-later-flow') and a.fixture in ('unified-full','unified-lite') else ''));(out/'classes').mkdir(parents=True,exist_ok=True)
schedule_fixture=a.test in ('discovery','guide-focus','navigation-cost')
assets=out/('schedule-assets' if schedule_fixture else 'assets');assets.mkdir(exist_ok=True)
if a.test=='home-composition' and (not a.art or not (a.art/'logo-demo.png').is_file()):
 (assets/'logo-demo.png').unlink(missing_ok=True)
if a.art and not schedule_fixture:
 for path in a.art.iterdir():
  if re.fullmatch(r'(?:poster-[0-9]+|backdrop-[0-9]+)\.jpg|catalog\.json',path.name) or a.test=='home-composition' and path.name in ('youtube-dune.jpg','youtube-moon.jpg','prime-reacher.jpg','logo-demo.png'):
   assert path.stat().st_size<16*1024*1024;shutil.copyfile(path,assets/path.name)

if a.test=='discovery':
 # Optional preview art belongs to the instrumentation APK, never to the launcher.
 names=[f'backdrop-{i}.jpg' for i in (2,12,7,11,3)]
 gallery=a.art and all((a.art/name).is_file() and (a.art/name).stat().st_size<=2*1024*1024 for name in names)
 for name in names:
  if gallery:shutil.copyfile(a.art/name,assets/name)
  elif (assets/name).is_file():(assets/name).unlink()
if a.test in ('discovery','navigation-cost'):
 shutil.copyfile(repo/'tests/gallery/assets/backdrop.jpg',assets/'sintel-guide.jpg')
if a.test in ('discovery','search-ux','navigation-cost'):
 for logo in ['24h-es.png','antena-3-es.png','cuatro-es.png','lasexta-es.png','telecinco-es.png','real-madrid-tv-es.png']:
  shutil.copyfile(repo/'lite/assets/channel-logos'/logo,assets/logo)

pkg='tv.vela.launcher'+('.lite' if a.lite else '');testpkg=pkg+'.refinement.tests'
provider='<provider android:name="tv.vela.launcher.'+cls+'$Provider" android:authorities="android.media.tv" android:exported="true"/>' if (cls=='LiteDiscoveryUiTest' or a.lite and a.test in ('tv-fixes','recent-channel','auto-tune')) else ''
if cls=='LiteDiscoveryUiTest' or a.lite and a.test in ('auto-tune','recent-channel'):
    # These fixtures inject channel data and can use Android TV's existing provider.
    registry=subprocess.check_output(list(map(str,adb+['shell','dumpsys','package','providers'])),text=True)
    owner=re.search(r'^\s*\[android\.media\.tv\]:\s*\n\s*Provider\{[^}]*? ([^ /}]+)/',registry,re.M)
    if owner and owner.group(1) not in (testpkg,'tv.vela.launcher.lite.tests'):
        provider=''
recognizer=''
if a.test=='voice':
 recognizer=('<activity android:name="tv.vela.launcher.AndroidVoiceTest$Recognizer" android:exported="true" android:label="Voice test app">'
             '<intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LEANBACK_LAUNCHER"/></intent-filter></activity>'
             '<activity-alias android:name="tv.vela.launcher.VoiceTestAlternate" android:targetActivity="tv.vela.launcher.AndroidVoiceTest$Recognizer" android:exported="true" android:label="Voice test alternate">'
             '<intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter></activity-alias>')
if a.test=='remote':recognizer='<activity android:name="tv.vela.launcher.AndroidRemoteTest$Target" android:label="Remote test target" android:exported="true"><intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LEANBACK_LAUNCHER"/></intent-filter></activity>'
if a.test=='now-playing':
 recognizer=('<service android:name="tv.vela.launcher.NowPlayingFixture" android:exported="true"/>'
             '<activity android:name="android.app.Activity" android:exported="true" android:label="Fixture player"><intent-filter>'
             '<action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LEANBACK_LAUNCHER"/></intent-filter></activity>')
if a.test in ('favorite-widget','app-visibility'):
 recognizer='<activity android:name="android.app.Activity" android:screenOrientation="landscape" android:exported="true"><intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LAUNCHER"/></intent-filter></activity>'
(out/'manifest.xml').write_text('<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="'+testpkg+'"><uses-permission android:name="android.permission.INTERNET"/><application'+(' android:label="Remote test target"' if a.test=='remote' else ' android:label="Fixture player"' if a.test=='now-playing' else ' android:label="Vela fixture Mobile"' if a.test in ('favorite-widget','app-visibility') else '')+'>'+provider+recognizer+'</application><instrumentation android:name="tv.vela.launcher.'+cls+'" android:targetPackage="'+pkg+'"'+('' if a.lite else ' android:targetProcesses="tv.vela.launcher:home"')+'/></manifest>',encoding='utf8')
run([bt/('aapt2'+exe),'link','-o',out/'base.apk','-I',android,'--manifest',out/'manifest.xml','-A',assets,'--min-sdk-version','26' if a.lite or a.test in ('unified','migration','search-ux','home-editor','efficiency') or a.fixture=='unified-lite' else '30','--target-sdk-version','33'])
run([jdk/('bin/javac'+exe),'-encoding','UTF-8','-source','8','-target','8','-cp',os.pathsep.join([str(root/'out/classes'),str(android)]),'-d',out/'classes',repo/'tests/TestEmulator.java',(repo/'lite' if cls=='LiteDiscoveryUiTest' else root if a.lite and a.test in ('tv-fixes','recent-channel','auto-tune') else repo)/('tests/'+cls+'.java'),repo/'tests/RefinementHttp.java']+([repo/'tests/NowPlayingFixture.java'] if a.test=='now-playing' else [])+([repo/'tests/DiscoveryUiContract.java'] if a.test in ('discovery','navigation-cost') else [])+([repo/'tests/AndroidDiscoveryUiTest.java'] if a.test=='navigation-cost' else [])+([repo/'tests/RecentlyInstalledContract.java'] if a.lite and a.test=='recent-channel' else []))
run([jdk/('bin/jar'+exe),'cf',out/'classes.jar','-C',out/'classes','.'])
run([bt/('d8'+bat),'--min-api','26' if a.lite or a.test in ('unified','migration','search-ux','home-editor','efficiency') or a.fixture=='unified-lite' else '30','--lib',android,'--output',out,out/'classes.jar'])
run([jdk/('bin/jar'+exe),'uf',out/'base.apk','-C',out,'classes.dex'])
run([bt/('zipalign'+exe),'-f','4',out/'base.apk',out/'aligned.apk'])
run([bt/('apksigner'+bat),'sign','--ks',repo/'vela.keystore','--ks-pass','pass:vela-local','--out',out/'tests.apk',out/'aligned.apk'])
if a.lite and a.test in ('tv-fixes','recent-channel','auto-tune','discovery'):subprocess.run(list(map(str,adb+['uninstall','tv.vela.launcher.lite.tests'])),stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
if a.test in ('app-replacement','favorite-widget','app-visibility'):
 import app_replacement_fixture
 app_replacement_fixture.prepare(repo,bt,android,adb)
if a.test=='app-visibility':
 run(adb+['shell','pm','install','-r',app_replacement_fixture.DEVICE_DIR+'/app-1.apk'])
run(adb+['install','-r',out/'tests.apk'])
if a.test=='now-playing':
 listener=pkg+'/tv.vela.launcher.VelaMediaAccess'
 short_listener=pkg+'/.VelaMediaAccess'
 def listener_enabled():
  enabled=subprocess.check_output([*adb,'shell','settings','get','secure','enabled_notification_listeners'],text=True).strip().split(':')
  return listener in enabled or short_listener in enabled
 old_listener=listener_enabled()
try:
 if a.test=='now-playing':
  run(adb+['shell','cmd','notification','disallow_listener',listener])
 args=adb+['shell','am','instrument','-w','-e','reuse','true','-e','language',a.language]+(['-e','fixture',a.fixture] if a.fixture else [])+(['-e','loopbackPort',str(a.loopback_port)] if a.loopback_port else [])+(['-e','capturePanel','true'] if a.capture_panel else [])+[testpkg+'/tv.vela.launcher.'+cls]
 result=subprocess.check_output(list(map(str,args)),timeout=240).decode('utf8','replace')
 (out/'result.txt').write_text(result,encoding='utf8');print(result.encode('ascii','backslashreplace').decode())
 assert 'INSTRUMENTATION_CODE: -1' in result,'Native optimization check failed'
 if a.capture_panel:
  captures=('vela-multiview-two','vela-multiview-three','vela-multiview-four') if a.test=='multiview' else ('vela-now-playing-panel',)
  for capture in captures:
   run(adb+['pull',f'/data/local/tmp/{capture}.png',out/(capture+'.png')])
 if a.test=='app-visibility':
  for state in ('editor','empty'):
   capture=f'/sdcard/Android/data/{pkg}/files/app-visibility-{state}.png'
   run(adb+['pull',capture,out/(state+'.png')])
   run(adb+['shell','rm',capture])
finally:
 if a.test=='now-playing':
  run(adb+['shell','cmd','notification','allow_listener' if old_listener else 'disallow_listener',listener])
 run(adb+['shell','am','force-stop',pkg])
 run(adb+['uninstall',testpkg])
 if a.capture_panel:
  files=['/data/local/tmp/vela-now-playing-panel.png']
  if a.test=='multiview':files=[f'/data/local/tmp/vela-multiview-{n}.png' for n in ('two','three','four')]
  run(adb+['shell','rm','-f',*files])
 if a.test in ('app-replacement','favorite-widget','app-visibility'):
  subprocess.run(list(map(str,adb+['uninstall',app_replacement_fixture.PACKAGE])),stdout=subprocess.DEVNULL)
  run(adb+['shell','rm','-r',app_replacement_fixture.DEVICE_DIR])
 if a.test=='now-playing':
  deadline=time.monotonic()+5
  while listener_enabled()!=old_listener and time.monotonic()<deadline:
   time.sleep(0.1)
  assert listener_enabled()==old_listener,'Could not restore notification listener access'
