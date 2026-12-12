"""Verify that the actual Lite APK is independent and contains no full Vela runtime."""
from pathlib import Path
import hashlib,json,os,re,subprocess,sys,zipfile
sys.path.insert(0,str(Path(__file__).resolve().parents[2]/'tests'))
from check_tv_package import check_tv_support
root=Path(__file__).resolve().parents[1];sdk=Path(os.environ.get('ANDROID_HOME',str(Path(os.environ.get('LOCALAPPDATA',Path.home()))/'Android/Sdk')));bt=max((sdk/'build-tools').iterdir(),key=lambda p:tuple(map(int,p.name.split('.'))));apk=root/'Vela-Lite.apk'
data=apk.read_bytes();badging=subprocess.check_output([str(bt/('aapt2.exe' if os.name=='nt' else 'aapt2')),'dump','badging',str(apk)]).decode()
assert "name='tv.vela.launcher.lite'" in badging and re.search(r"(?:minSdkVersion|sdkVersion):'26'",badging) and "targetSdkVersion:'33'" in badging
check_tv_support(badging)
permissions=re.findall(r"^uses-permission: name='([^']+)'",badging,re.M)
assert set(permissions)=={'android.permission.READ_TV_LISTINGS','android.permission.INTERNET','android.permission.ACCESS_NETWORK_STATE','android.permission.REQUEST_INSTALL_PACKAGES','android.permission.POST_NOTIFICATIONS','android.permission.RECEIVE_BOOT_COMPLETED','android.permission.RECORD_AUDIO'},'Only TV, network, update, opt-in alerts and user-requested voice permissions may be requested'
with zipfile.ZipFile(apk) as z:
 names=z.namelist();assert not any('fixture' in n.lower() or n.endswith(('.keystore','.key','.pem')) or 'config.properties' in n for n in names)
 # Match full DEX descriptors. LiteAntennaData$Updates is the tuner's refresh listener.
 forbidden=re.compile(rb'Ltv/vela/launcher/(?:PlexClient|JellyfinClient|XtreamClient|CinemaHomeView|LiveTvPlayer|Updates|AmbientService|VelaDvrPlayer|VelaHlsBuffer)[;$]')
 assert 'classes.dex' in names
 for name in names:
  if not re.fullmatch(r'classes\d*\.dex',name):continue
  dex=z.read(name)
  match=forbidden.search(dex)
  assert not match,match.group()
  assert b'androidx/media3/' not in dex,'Media3 in Lite'
 assert 'assets/fonts/InterVariable.ttf' in names
 assert z.read('assets/fonts/InterVariable.ttf')==(root.parent/'app/assets/fonts/InterVariable.ttf').read_bytes(),'Font differs from Vela'
 assert 'assets/licenses/LICENSE.txt' in names and 'assets/licenses/Inter-OFL.txt' in names
 components=subprocess.check_output([str(bt/('aapt2.exe' if os.name=='nt' else 'aapt2')),'dump','xmltree',str(apk),'--file','AndroidManifest.xml']).decode()
 # Package visibility queries can also contain provider tags. Only the application declares components.
 components=components.split('E: application ',1)[1]
 services=re.split(r'E: service\b',components)
 assert len(services)==2,'Only the optional Android media access component is expected'
 service=services[1]
 assert 'VelaMediaAccess' in service and 'android.permission.BIND_NOTIFICATION_LISTENER_SERVICE' in service and 'ongoing|conversations|alerting|silent' in service,'Unexpected media access component'
 assert len(re.findall(r'E: receiver\b',components))==1 and 'VelaReminderReceiver' in components,'Only the cached programme reminder receiver may be declared'
 assert len(re.findall(r'E: provider\b',components))==2 and 'LiteUpdateProvider' in components and 'LiteMigrationProvider' in components,'Only the private APK and one-use migration providers may be declared'
 assert len(data)<2415*1024,'Lite package grew beyond its profile, voice, sleep, watchlist, six-language, home-editor, service-choice preferences, visual styles, programme artwork, temporary measurements, local-font, optional header/weather-widget and foreground remote-binding budget'
print(json.dumps({'result':'PASS','package':'tv.vela.launcher.lite','minimum_android':'8.0','bytes':len(data),'sha256':hashlib.sha256(data).hexdigest(),'permissions':permissions,'optional_system_media_listener':1,'cached_reminder_receivers':1,'private_apk_providers':1,'one_use_profile_migration_providers':1,'full_vela_clients_in_apk':False,'font_identical_to_vela':True},indent=2))
