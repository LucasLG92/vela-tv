const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');

const source = fs.readFileSync(path.join(__dirname, '../web/player.js'), 'utf8');
const stream = 'https://example.invalid/channel.m3u8?key=private';

function fixture(native = true) {
    const calls = [], events = [], timers = new Set(), surfaces = new Set(), delays=[];
    const av = {
        open() { calls.push('open'); },
        setListener(listener) { this.listener = listener; },
        setDisplayRect(...rect) { this.rect = rect; },
        setDisplayMethod(mode) { this.mode = mode; },
        prepareAsync(ok, fail) { this.ok = ok; this.fail = fail; },
        play() { calls.push('play'); },
        pause() { calls.push('pause'); },
        close() { calls.push('close'); }
    };
    const window = {
        webapis: native ? { avplay: av } : undefined,
        setTimeout(callback, ms) { delays.push(ms);timers.add(callback); return callback; },
        clearTimeout(id) { timers.delete(id); }
    };
    const video = {
        style: { display: 'block' },
        ownerDocument: { createElement(name) { assert.equal(name, 'object'); return {style: {}}; } },
        parentNode: {
            insertBefore(surface, before) {
                assert.equal(before, video);
                assert.equal(surface.type, 'application/avplayer');
                surface.parentNode = this;
                surfaces.add(surface);
                assert.equal(surfaces.size, 1);
            },
            removeChild(surface) { surfaces.delete(surface); }
        },
        listeners: {},
        addEventListener(name, fn) { this.listeners[name] = fn; },
        removeEventListener(name, fn) { assert.equal(this.listeners[name], fn); delete this.listeners[name]; },
        removeAttribute(name) { delete this[name]; },
        play() { this.paused = false; this.listeners.playing(); return Promise.resolve(); },
        pause() { this.paused = true; this.listeners.pause?.(); },
        load() { calls.push('release'); }
    };
    vm.runInNewContext(source, {window});
    const create = () => new window.VelaPlayer(video, (state, detail) => events.push([state, detail]));
    const states = () => events.map(([state]) => state);
    return {player: create(), create, av, calls, events, states, video, timers, surfaces,delays};
}

test('AVPlay tries a backup sooner and uses the full wait for a single source',()=>{
    const {av,player,delays,timers}=fixture();
    player.open(stream,false,true);av.ok();av.listener.onbufferingstart();
    player.open(stream,false,false);
    assert.deepEqual(delays,[12000,12000,20000]);
    player.stop();
    assert.equal(timers.size,0);
});
test('Unsupported pause and audio changes never close the live decoder',()=>{
    const {av,player,states,surfaces}=fixture();
    player.open(stream);av.ok();
    const pause=av.pause;
    av.pause=()=>{throw Error('NotSupportedError');};
    assert.equal(player.toggle(),false);
    assert.equal(surfaces.size,1);
    assert.equal(states().at(-1),'playing');
    av.pause=pause;player.toggle();
    av.getTotalTrackInfo=()=>[{type:'AUDIO',index:0}];
    assert.equal(player.tracks('AUDIO').length,0);
    player.toggle();assert.equal(player.tracks('AUDIO').length,1);
    player.stop();
});
test('A live clock avoids asking for duration and distinguishes an absent clock from zero',()=>{
    const {player,av}=fixture();let calls=0;
    av.getDuration=()=>{calls++;return 101000;};
    player.open(stream);av.ok();
    av.getCurrentTime=()=>NaN;
    assert.equal(player.progress(true),null);
    av.getCurrentTime=()=>0;
    assert.equal(player.progress(true).seconds,0);
    assert.equal(calls,0);
    assert.equal(player.progress().duration,101);
    player.stop();
});

test('AVPlay opens fullscreen, preserves aspect, and closes on completion', () => {
    const {player, av, states, video, timers, calls, surfaces} = fixture();
    player.open(stream);
    assert.deepEqual(av.rect, [0, 0, 1920, 1080]);
    assert.equal(av.mode, 'PLAYER_DISPLAY_MODE_LETTER_BOX');
    assert.equal(video.style.display, 'none');
    player.toggle();
    av.listener.onbufferingcomplete();
    assert.deepEqual(states(), ['loading']);
    av.ok();
    av.listener.onbufferingstart();
    av.listener.onbufferingcomplete();
    player.toggle();
    av.listener.onbufferingcomplete();
    player.toggle();
    av.listener.onstreamcompleted();
    player.stop();
    assert.deepEqual(states(), ['loading', 'playing', 'loading', 'playing', 'paused', 'playing', 'ended']);
    assert.deepEqual(calls, ['open', 'play', 'pause', 'play', 'close']);
    assert.equal(video.style.display, 'block');
    assert.equal(timers.size + surfaces.size, 0);
});

test('late native callbacks cannot play or close a replacement session', () => {
    const {player, create, av, states, calls, timers} = fixture();
    player.open(stream);
    const {ok, fail, listener} = av;
    const next = create();
    next.open(stream);
    player.dispose();
    player.open(stream);
    ok(); fail(); listener.onstreamcompleted(); listener.onerror();
    assert.deepEqual(calls, ['open', 'close', 'open']);
    av.ok();
    assert.deepEqual(states(), ['loading', 'loading', 'playing']);
    next.dispose();
    assert.equal(timers.size, 0);
});

test('native timeouts, preparation and stream errors release resources without exposing addresses', () => {
    const {player, av, timers, events, states, surfaces} = fixture();
    player.open(stream);
    [...timers][0]();
    av.ok();
    player.open(stream);
    av.fail(stream);
    player.open(stream);
    av.ok();
    av.listener.onerrormsg('error', stream);
    av.listener.onerror(stream);
    av.open = () => { throw Error(stream); };
    player.open(stream);
    assert.deepEqual(states(), ['loading', 'error', 'loading', 'error', 'loading', 'playing', 'error', 'loading', 'error']);
    assert.doesNotMatch(JSON.stringify(events), /private|example\.invalid/);
    assert.equal(timers.size + surfaces.size, 0);
});

test('bundled MP4 uses HTML5 even on Samsung and releases its listeners and source', () => {
    const {player, av, video, states, timers, calls} = fixture();
    player.open('media/demo.mp4');
    assert.equal(video.src, 'media/demo.mp4');
    video.listeners.waiting();
    video.listeners.playing();
    player.toggle();
    player.toggle();
    video.ended = true;
    video.listeners.ended();
    assert.deepEqual(states(), ['loading', 'playing', 'loading', 'playing', 'paused', 'playing', 'ended']);
    assert.deepEqual(calls, ['release']);
    assert.equal(video.src, undefined);
    assert.equal(av.listener, undefined);
    assert.deepEqual(video.listeners, {});
    assert.equal(timers.size, 0);
});

test('browser playback handles blocked autoplay, rejected stale promises and media errors', async () => {
    const {player, video, states, events, timers} = fixture(false);
    const play = video.play;
    video.play = () => Promise.reject({name: 'NotAllowedError', message: stream});
    player.open(stream);
    await Promise.resolve();
    video.play = play;
    player.toggle();
    let reject;
    video.play = () => new Promise((_, no) => { reject = no; });
    player.open(stream);
    video.play = play;
    player.open(stream);
    reject(Error(stream));
    await Promise.resolve();
    assert.deepEqual(states(), ['loading', 'paused', 'playing', 'loading', 'loading', 'playing']);
    video.error = {message: stream};
    video.listeners.error();
    assert.equal(states().at(-1), 'error');
    assert.doesNotMatch(JSON.stringify(events), /private|example\.invalid/);
    assert.equal(timers.size, 0);
});

test('non-media, executable and arbitrary file paths are rejected before reaching either engine', () => {
    const {player, calls, states} = fixture();
    for (const bad of [null, '', 'javascript:void(0)', 'file:///path', 'media/../file.mp4']) player.open(bad);
    assert.deepEqual(states(), Array(5).fill('error'));
    assert.deepEqual(calls, []);
});

test('A live clock survives missing AVPlay duration and track choices use Samsung indices',()=>{
    const {av,player}=fixture();
    const calls=[];
    av.getDuration=()=>{throw Error('Live');};
    av.getCurrentTime=()=>117000;
    av.getTotalTrackInfo=()=>[{type:'TEXT',index:9,extra_info:JSON.stringify({language:'es'})}];
    av.getCurrentStreamInfo=()=>[{type:'VIDEO',index:1,extra_info:JSON.stringify({Width:1920,Height:1080,fourCC:'AVC1'})}];
    av.setSilentSubtitle=muted=>calls.push(muted);
    av.setSelectTrack=(type,n)=>calls.push([type,n]);
    player.open(stream);av.ok();
    assert.equal(player.progress().seconds,117);
    assert.equal(player.progress().duration,0);
    assert.ok(player.information().includes('1920 × 1080'));
    assert.equal(player.tracks('TEXT')[0].label,'es');
    assert.equal(player.track('TEXT',9),true);
    assert.equal(player.track('TEXT',-1),true);
    assert.deepEqual(calls,[false,['TEXT',9],true]);
    player.stop();
});

test('DVR seeks stay inside the moving AVPlay range, including when duration is unknown',()=>{
    const {av,player}=fixture();
    player.open(stream);av.ok();
    assert.equal(player.seek(30,true),false);
    const seeks=[];
    av.getStreamingProperty=key=>{assert.equal(key,'GET_LIVE_DURATION');return '750000|1000000';};
    av.seekTo=(ms,ok)=>{seeks.push(ms);ok();};
    assert.ok(player.seek(100,true));
    assert.ok(player.seek(860,true));
    assert.ok(player.seek(1500,true));
    assert.deepEqual(seeks,[750250,860000,999000]);
    av.getStreamingProperty=()=>'-1|0';
    assert.equal(player.liveWindow(),null);
    player.stop();
});

test('Rapid endless rebuffering releases AVPlay and reports one error',()=>{
    const {av,player,states,surfaces,timers}=fixture();
    player.open(stream);av.ok();
    for(let i=0;i<20;i++){av.listener.onbufferingstart();av.listener.onbufferingcomplete();}
    assert.equal(states().at(-1),'error');
    assert.equal(states().filter(s=>s==='error').length,1);
    assert.equal(surfaces.size+timers.size,0);
});
