(function (root) {
    'use strict';

    // AVPlay is a TV-wide singleton. Never leave a second player decoding behind it.
    var owner = null;
    var failure = 'No se ha podido reproducir la emisión.';

    root.VelaPlayer = function VelaPlayer(video, onState) {
        var current = null, disposed = false;

        function stop() {
            var s = current;
            if (!s) return;
            current = null; // Ignore callbacks during close(), including a pending prepareAsync().
            if (owner === stop) owner = null;
            root.clearTimeout(s.timer);
            if (s.av) {
                // close() is valid even while preparing. stop() alone retains the player.
                try { s.av.close(); } catch (_) {}
                if (s.surface && s.surface.parentNode) s.surface.parentNode.removeChild(s.surface);
                video.style.display = s.display;
            } else {
                Object.keys(s.events).forEach(function (name) {
                    video.removeEventListener(name, s.events[name]);
                });
                video.pause();
                video.removeAttribute('src');
                video.load();
            }
        }

        function notify(s, state, detail, reason) {
            if (s !== current || s.state === state) return;
            // A TV may alternate buffering/playing without advancing the stream.
            if(state==='loading'&&s.started){
                const now=Date.now();
                if(!s.firstStall||now-s.firstStall>30000){s.firstStall=now;s.stalls=0;}
                if(++s.stalls>8){state='error';detail=failure;reason='stall';}
            }
            s.state = state;
            root.clearTimeout(s.timer);
            if (state === 'loading') {
                s.timer = root.setTimeout(function () {
                    notify(s, 'error', 'La emisión tarda demasiado en responder.', 'timeout');
                }, s.wait);
            } else if (state === 'ended' || state === 'error') {
                stop();
            }
            onState(state, detail || '', reason);
        }

        function fail(s, code) {
            // Player errors may include the stream URL and provider credentials.
            notify(s, 'error', failure, code==='PLAYER_ERROR_CONNECTION_FAILED'?'network':undefined);
        }

        function nativePlay(s, url) {
            var surface = s.surface = video.ownerDocument.createElement('object');
            surface.type = 'application/avplayer';
            surface.style.cssText = 'position:absolute;left:0;top:0;width:100%;height:100%;pointer-events:none';
            video.style.display = 'none';
            video.parentNode.insertBefore(surface, video);
            s.av.open(url);
            s.av.setListener({
                onbufferingstart: function () {
                    if (s.state === 'playing') notify(s, 'loading', 'Cargando…');
                },
                onbufferingcomplete: function () {
                    if (s.started && s.state === 'loading') notify(s, 'playing');
                },
                onstreamcompleted: function () { notify(s, 'ended', 'Emisión finalizada.'); },
                onerror: function (code) { fail(s,code); },
                onerrormsg: function (code) { fail(s,code); }
            });
            // Samsung specifies a fixed 1920 × 1080 reference rectangle, including on UHD TVs.
            s.av.setDisplayRect(0, 0, 1920, 1080);
            s.av.setDisplayMethod('PLAYER_DISPLAY_MODE_LETTER_BOX');
            s.av.prepareAsync(function () {
                if (s !== current) return;
                try {
                    s.av.play();
                    s.started = true;
                    notify(s, 'playing');
                } catch (_) { fail(s); }
            }, function (code) { fail(s,code); });
        }

        function playVideo(s) {
            var result = video.play();
            if (result && result.catch) result.catch(function (error) {
                if (s !== current || (error && error.name === 'AbortError' && video.paused)) return;
                if (error && error.name === 'NotAllowedError') notify(s, 'paused', 'Pulsa OK para reproducir.');
                else fail(s);
            });
        }

        function htmlPlay(s, url) {
            s.events = {
                playing: function () { if (!video.paused) {s.started=true;notify(s, 'playing');} },
                waiting: function () { if (!video.paused) notify(s, 'loading', 'Cargando…'); },
                pause: function () { if (video.paused && !video.ended) notify(s, 'paused', 'En pausa'); },
                ended: function () { if (video.ended) notify(s, 'ended', 'Emisión finalizada.'); },
                error: function () {
                    if (video.error) notify(s,'error',failure,video.error.code===2?'network':undefined);
                }
            };
            Object.keys(s.events).forEach(function (name) {
                video.addEventListener(name, s.events[name]);
            });
            video.src = url;
            playVideo(s);
        }

        this.open = function (url, fromStorage, fastFallback) {
            if (disposed) return;
            if (owner) owner();
            var remote = typeof url === 'string' && /^https?:\/\/[^\s/]+(?:\/\S*)?$/i.test(url);
            const usb=fromStorage===true && root.tizen && /^file:\/\/\/[^?#]+\.(?:mp4|mov|mkv|avi|m4v|ts|webm|m2ts|mpg|mpeg)$/i.test(url);
            if (!remote && !usb && !(typeof url === 'string' && /^(?:\.\/)?media\/[\w-]+\.mp4$/i.test(url))) {
                onState('error', 'Dirección de vídeo no válida.');
                return;
            }
            var s = current = {events: {}, display: video.style.display, wait:fastFallback?12000:20000};
            owner = stop;
            notify(s, 'loading', 'Cargando…');
            if (s !== current) return;
            try {
                s.av = remote && root.webapis && root.webapis.avplay;
                if (s.av) nativePlay(s, url);
                else htmlPlay(s, url);
            } catch (_) { fail(s); }
        };

        this.toggle = function () {
            var s = current;
            if (!s || (s.state !== 'playing' && s.state !== 'paused')) return false;
            var pause = s.state === 'playing';
            try {
                if (s.av) {
                    if (pause) s.av.pause();
                    else s.av.play();
                    notify(s, pause ? 'paused' : 'playing', pause ? 'En pausa' : '');
                } else if (pause) video.pause();
                else playVideo(s);
                return true;
            } catch (_) {
                // Unsupported live pause is a control failure, not a broken stream.
                if (pause) return false;
                fail(s);
                return false;
            }
        };

        // Portable controls for the web runtime and Samsung's AVPlay.
        this.progress = function (clockOnly) {
            if (!current) return null;
            try {
                const av = current.av;
                const sec = av ? av.getCurrentTime()/1000 : video.currentTime;
                if (!Number.isFinite(sec) || sec < 0) return null;
                if (clockOnly) return {seconds:sec,duration:0};
                let end = 0;
                try {end = av ? av.getDuration()/1000 : video.duration;} catch (_) { /* A live stream may have no duration. */ }
                return {seconds:sec, duration: Number.isFinite(end) ? Math.max(0,end) : 0};
            } catch (_) { return null; }
        };
        // Read a live window only when the source explicitly makes one available.
        // Tizen reports both endpoints in milliseconds, potentially far from zero.
        this.liveWindow = function () {
            if(!current)return null;
            let start,end;
            try {
                if(current.av){
                    const range=String(current.av.getStreamingProperty('GET_LIVE_DURATION')).split('|');
                    if(range.length!==2||range.some(x=>!/^\d+$/.test(x)))return null;
                    start=Number(range[0])/1000;
                    end=Number(range[1])/1000;
                }else {
                    const ranges=video.seekable;
                    if(!ranges||!ranges.length||Number.isFinite(video.duration))return null;
                    const last=ranges.length-1;
                    start=ranges.start(last);
                    end=ranges.end(last);
                }
            }catch(_){return null;}
            if(!Number.isFinite(start)||!Number.isFinite(end)||start<0||end-start<5)return null;
            return {start,end};
        };
        this.seek = function (seconds,live=false) {
            const s = current;
            if (!s || !Number.isFinite(seconds)) return false;
            const range=live?this.liveWindow():null;
            const now=live?null:this.progress();
            if(s.seeking|| (live?!range:!now||!now.duration))return false;
            const next=live?Math.max(range.start+.25,Math.min(seconds,range.end-1)):
                Math.min(Math.max(0,seconds),Math.max(0,now.duration-.2));
            try {
                if (!s.av) video.currentTime=next;
                else {
                    s.seeking=true;
                    const release=()=>{s.seeking=false;};
                    s.av.seekTo(Math.round(next*1000),release,release);
                }
                return true;
            } catch (_) { s.seeking=false; return false; }
        };
        this.tracks = function (type) {
            if (!current) return [];
            try {
                if (current.av) {
                    if (type==='AUDIO' && current.state==='paused') return [];
                    let selected;
                    try { selected=current.av.getCurrentStreamInfo().find(track=>track.type===type); } catch (_) {}
                    return current.av.getTotalTrackInfo().filter(t=>t.type===type).map(t=>{
                        let label='';
                        try { const data=JSON.parse(t.extra_info); label=data.language||data.track_lang||''; } catch (_) {}
                        return {id:t.index, label:String(label || t.index+1).slice(0,48),
                            current:!!(selected && selected.index===t.index) && !(type==='TEXT'&&current.silent)};
                    });
                }
                const source=type==='AUDIO'?video.audioTracks:video.textTracks;
                return Array.from(source||[],(v,i)=>({id:i,label:String(v.label||v.language||i+1).slice(0,48),
                    current:type==='AUDIO'?v.enabled:v.mode==='showing'}));
            } catch (_) { return []; }
        };
        this.track = function(type,id) {
            if (!current) return false;
            try {
                if (current.av) {
                    if (type==='AUDIO' && current.state==='paused') return false;
                    if (type==='TEXT') current.av.setSilentSubtitle(id===-1);
                    if (id!==-1) try {current.av.setSelectTrack(type,id);}
                    catch (_) {
                        if(type==='TEXT'&&current.silent)current.av.setSilentSubtitle(true);
                        return false;
                    }
                    if (type==='TEXT')current.silent=id===-1;
                } else {
                    const source=type==='AUDIO'?video.audioTracks:video.textTracks;
                    Array.from(source).forEach((v,i)=>{
                        if(type==='AUDIO') v.enabled=i===id;
                        else v.mode=i===id?'showing':'disabled';
                    });
                }
                return true;
            } catch (_) { return false; }
        };
        this.information = function() {
            if(!current)return '';
            let width=video.videoWidth,height=video.videoHeight,codec='';
            if(current.av)try {
                const track=current.av.getCurrentStreamInfo().find(s=>s.type==='VIDEO');
                const meta=JSON.parse(track.extra_info);
                width=Number(meta.Width||meta.width);height=Number(meta.Height||meta.height);
                codec=String(meta.fourCC||meta.codec||meta.Codec||'').replace(/[^a-zA-Z0-9._-]/g,'').slice(0,14);
            } catch (_) {}
            return [width>0&&height>0?width+' × '+height:'',codec,current.av?'AVPlay':'HTML5'].filter(Boolean).join('   ·   ');
        };
        this.picture = function(fill) {
            if (!current) return false;
            try {
                if (current.av) current.av.setDisplayMethod(fill?'PLAYER_DISPLAY_MODE_CROPPED_FULL':'PLAYER_DISPLAY_MODE_LETTER_BOX');
                else video.style.objectFit=fill?'cover':'contain';
                return true;
            } catch (_) { return false; }
        };
        this.stop = stop;
        this.dispose = function () {
            disposed = true;
            stop();
        };
    };
})(window);
