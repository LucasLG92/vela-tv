"""Owned-loopback playback fixture. Supply synthetic ffmpeg HLS segments; no real IPTV account is used.

For the optional ?sports run, also create sport50 and sport60 under --media-dir.
From that directory in a POSIX shell:
    for rate in 50 60; do
      mkdir -p "sport$rate"
      ffmpeg -y -f lavfi -i "testsrc2=size=480x270:rate=$rate" -f lavfi -i sine=frequency=480:sample_rate=48000 -t 18 -c:v libx264 -preset ultrafast -profile:v main -pix_fmt yuv420p -g "$rate" -keyint_min "$rate" -sc_threshold 0 -b:v 1100k -c:a aac -b:a 96k -f hls -hls_time 1 -hls_list_size 0 -hls_segment_filename "sport$rate/part%03d.ts" "sport$rate/game.m3u8"
    done
"""
from argparse import ArgumentParser
from collections import Counter
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from functools import lru_cache
from pathlib import Path
import base64, json, subprocess, tempfile, threading, time, urllib.parse
from pgs_fixture import make_movie

parser=ArgumentParser()
parser.add_argument('--media-dir',type=Path,required=True)
parser.add_argument('--port-file',type=Path,required=True)
args=parser.parse_args()
segments=sorted(args.media_dir.glob('segment*.ts'))
assert len(segments)>=8, 'Generate at least eight owned synthetic 2-second MPEG-TS segments'
started=time.monotonic();lock=threading.Lock();hits=Counter();denied=Counter();brief=[]
png=base64.b64decode('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAIAAACQd1PeAAAADElEQVR4nGMQmPAAAAI0AYG/Mx05AAAAAElFTkSuQmCC')

@lru_cache(maxsize=64)
def video_start_pts(segment):
    output=subprocess.check_output(['ffprobe','-v','error','-select_streams','v:0',
        '-show_entries','stream=start_pts,time_base','-of','json',str(segment)])
    stream=json.loads(output)['streams'][0]
    assert stream['time_base']=='1/90000', 'Expected MPEG-TS presentation timestamps'
    return stream['start_pts']

@lru_cache(maxsize=1)
def audio_fixture():
    with tempfile.TemporaryDirectory() as tmp:
        movie=Path(tmp)/'audio.mp4'
        subprocess.run(['ffmpeg','-hide_banner','-loglevel','error','-nostdin','-y',
            '-stream_loop','15','-i',str(segments[0]),'-map','0:v:0','-map','0:a:0','-map','0:a:0',
            '-c','copy','-bsf:a','aac_adtstoasc','-metadata:s:a:0','language=eng',
            '-metadata:s:a:1','language=spa','-disposition:a:0','default','-disposition:a:1','0',
            '-movflags','+faststart',str(movie)],check=True)
        return movie.read_bytes()

@lru_cache(maxsize=1)
def bitmap_fixture():
    with tempfile.TemporaryDirectory() as tmp:
        movie=Path(tmp)/'bitmap.mkv'
        make_movie(movie)
        return movie.read_bytes()

class Handler(BaseHTTPRequestHandler):
    def log_message(self,*args):pass
    def body(self,data,kind='application/json',code=200):
        try:
            self.send_response(code);self.send_header('Content-Type',kind);self.send_header('Content-Length',str(len(data)));self.end_headers()
            self.wfile.write(data)
        except (BrokenPipeError,ConnectionResetError,ConnectionAbortedError):pass
    def do_GET(self):
        url=urllib.parse.urlsplit(self.path);path=url.path
        with lock:hits[path]+=1;number=hits[path]
        replay=path.startswith('/subtitled/replay/')
        if replay:path=path.replace('/subtitled/replay/','/subtitled/',1)
        if path=='/metrics':
            with lock:payload={'hits':dict(hits),'denied':dict(denied),'brief_delay_ms':round(1000*(brief[1]-brief[0])) if len(brief)==2 else -1}
            self.body(json.dumps(payload).encode());return
        if path=='/logo.png':self.body(png,'image/png');return
        if path.startswith(('/protected/','/protected2/')):
            agent='Vela-Stream-Fixture-2' if path.startswith('/protected2/') else 'Vela-Stream-Fixture'
            if self.headers.get('User-Agent')!=agent or self.headers.get('Referer')!='https://vela-fixture.invalid/watch':
                with lock:denied[path]+=1
                self.body(b'',code=403);return
        if path=='/player_api.php':
            query=urllib.parse.parse_qs(url.query);action=query.get('action',[''])[0]
            if not action:value={'user_info':{'auth':1,'status':'Active','allowed_output_formats':['m3u8','ts']},'server_info':{'timezone':'UTC'}}
            elif action=='get_short_epg':
                station=query.get('stream_id',[''])[0]
                if station=='102':time.sleep(.8)
                now=int(time.time())
                value={'epg_listings':[{'title':'Programme '+station,'start_timestamp':now-60,'stop_timestamp':now+600}]}
            elif query.get('username')==['bare'] and action=='get_live_categories':
                with lock:hits['bare-categories']+=1
                value=[]
            elif action=='get_live_categories':value=[{'category_id':'1','category_name':'Fixture'}]
            elif action=='get_live_streams':value=[{'stream_id':101,'name':'Fixture FHD','category_id':'1','stream_type':'live','stream_icon':'','tv_archive':1,'tv_archive_duration':2}]
            else:value={}
            if query.get('username')==['bare'] and action=='get_live_streams':
                with lock:
                    hits['bare-streams']+=1
                    if hits['bare-streams']>1:value=[]
            self.body(json.dumps(value).encode());return
        if path.endswith('/401.m3u8') or path.endswith('/401.ts') or path=='/denied.m3u8':self.body(b'',code=403);return
        if path.endswith('/101.m3u8') or path in ('/missing.m3u8','/broken.ts'):self.body(b'',code=404);return
        if path=='/unhealthy.m3u8':self.body(b'',code=503);return
        if path=='/watch.php' and url.query=='output=m3u8':path='/alternate.m3u8'
        if path.startswith(('/sport50/','/sport60/')):
            folder,part=path.strip('/').split('/',1)
            if part=='game.m3u8' or (part.startswith('part') and part[4:7].isdigit() and part[7:]=='.ts'):
                self.body((args.media_dir/folder/part).read_bytes(),
                    'video/mp2t' if part.endswith('.ts') else 'application/vnd.apple.mpegurl')
            else:self.body(b'',code=404)
            return
        if path=='/late.m3u8':time.sleep(1.2);self.body(b'',code=404);return
        if path=='/transient.m3u8' and number==1:self.body(b'',code=503);return
        if path=='/brief.m3u8' and number<=2:
            with lock:brief.append(time.monotonic())
        if path in ('/quota.m3u8','/local-quota.m3u8') or path=='/brief.m3u8' and number==1:
            self.send_response(429 if path.endswith('quota.m3u8') else 503)
            self.send_header('retry-after','60' if path.endswith('quota.m3u8') else '1')
            self.send_header('Content-Length','0')
            self.end_headers();return
        if path in ('/subtitled/master.m3u8','/subtitled/reversed.m3u8'):
            renditions=[('Vela captions','subtitles'),('Vela SDH','sdh')]
            if path.endswith('/reversed.m3u8'):renditions.reverse()
            manifest='#EXTM3U\n'
            for name,slug in renditions:
                manifest+=f'#EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="cc",NAME="{name}",LANGUAGE="es",DEFAULT=NO,AUTOSELECT=NO,URI="{slug}.m3u8"\n'
            manifest+='#EXT-X-STREAM-INF:BANDWIDTH=1200000,RESOLUTION=640x360,CODECS="avc1.4d401e,mp4a.40.2",SUBTITLES="cc"\nlive.m3u8\n'
            self.body(manifest.encode(),'application/vnd.apple.mpegurl');return
        if path in ('/subtitled/subtitles.vtt','/subtitled/sdh.vtt'):
            try:
                index=int(urllib.parse.parse_qs(url.query)['segment'][0])
                if not 0<=index<len(segments):raise ValueError()
            except (KeyError,ValueError):
                self.body(b'',code=400);return
            pts=video_start_pts(segments[index])
            cue='Accessible captions' if path.endswith('sdh.vtt') else 'Vela <i>captions</i>'
            self.body(f'WEBVTT\nX-TIMESTAMP-MAP=LOCAL:00:00:00.000,MPEGTS:{pts}\n\n00:00:00.000 --> 00:00:01.600\n{cue}\n'.encode(),'text/vtt');return
        if path.endswith('/master.m3u8'):
            self.body(b'#EXTM3U\n#EXT-X-STREAM-INF:BANDWIDTH=1200000,RESOLUTION=640x360\nlive.m3u8\n','application/vnd.apple.mpegurl');return
        if path in ('/audio.mp4','/bitmap.mkv'):
            movie,kind=(bitmap_fixture(),'video/x-matroska') if path=='/bitmap.mkv' else (audio_fixture(),'video/mp4')
            size=len(movie);specified=self.headers.get('Range','')
            if specified.startswith('bytes='):
                start,_,end=specified[6:].partition('-')
                first=int(start or 0);last=min(int(end or size-1),size-1)
                if first>last:self.body(b'',code=416);return
                self.send_response(206);self.send_header('Content-Type',kind)
                self.send_header('Content-Range',f'bytes {first}-{last}/{size}')
                self.send_header('Content-Length',str(last-first+1));self.end_headers()
                try:self.wfile.write(movie[first:last+1])
                except (BrokenPipeError,ConnectionResetError):pass
            else:self.body(movie,kind)
            return
        if path=='/radio.aac':
            self.body((args.media_dir/'radio.aac').read_bytes(),'audio/aac');return
        if path=='/m3u-archive.ts':
            query=urllib.parse.parse_qs(url.query)
            try:
                start,end,duration=(int(query[key][0]) for key in ('start','end','duration'))
                valid=end-start==duration and duration>0
            except (KeyError,ValueError):valid=False
            if not valid:self.body(b'',code=400);return
            self.body(b''.join(p.read_bytes() for p in segments[:5]),'video/mp2t');return
        if path=='/timeshift/demo.ts' or path.startswith('/timeshift/') and path.endswith('/101.ts'):
            self.body(b''.join(p.read_bytes() for p in segments[:5]),'video/mp2t');return
        if path=='/ended.m3u8':
            text='#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:2\n'
            for segment in segments[:4]:text+='#EXTINF:2,\n'+segment.name+'\n'
            self.body((text+'#EXT-X-ENDLIST\n').encode(),'application/vnd.apple.mpegurl');return
        if path=='/short.m3u8':
            self.body(b'#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:2\n#EXTINF:2,\nsegment000.ts\n#EXTINF:2,\nsegment001.ts\n#EXT-X-ENDLIST\n','application/vnd.apple.mpegurl');return
        if path.endswith('.m3u8'):
            end=8+int((time.monotonic()-started)/2);begin=end-6
            # A provider keeps returning a valid manifest without publishing new segments.
            if path=='/frozen.m3u8':begin,end=1,7
            if replay:begin,end=0,len(segments)
            text='#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:2\n#EXT-X-MEDIA-SEQUENCE:'+str(begin)+'\n'
            subtitle=path in ('/subtitled/subtitles.m3u8','/subtitled/sdh.m3u8')
            if path.startswith('/subtitled/') and not replay:
                text+=f'#EXT-X-DISCONTINUITY-SEQUENCE:{(begin-1)//len(segments)}\n'
            prefix=path.rsplit('/',1)[0]
            for i in range(begin,end):
                index=i%len(segments)
                if index==0 and not replay:text+='#EXT-X-DISCONTINUITY\n'
                uri=Path(path).stem+f'.vtt?segment={index}' if subtitle else prefix+'/'+segments[index].name
                text+='#EXTINF:2,\n'+uri+'\n'
            if replay:text+='#EXT-X-ENDLIST\n'
            self.body(text.encode(),'application/vnd.apple.mpegurl');return
        candidate=args.media_dir/path.rsplit('/',1)[-1]
        if candidate in segments:self.body(candidate.read_bytes(),'video/mp2t');return
        if path.endswith('.ts'):
            self.send_response(200);self.send_header('Content-Type','video/mp2t');self.end_headers();self.connection.settimeout(5)
            try:
                until=time.monotonic()+90;i=0
                while time.monotonic()<until:
                    data=segments[i%len(segments)].read_bytes();i+=1
                    for offset in range(0,len(data),16384):self.wfile.write(data[offset:offset+16384]);self.wfile.flush();time.sleep(.02)
            except (BrokenPipeError,ConnectionResetError,ConnectionAbortedError,TimeoutError):pass
            return
        self.body(b'',code=404)

server=ThreadingHTTPServer(('127.0.0.1',0),Handler);server.daemon_threads=True
args.port_file.write_text(str(server.server_port),encoding='utf-8')
server.serve_forever()
