const test=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const {resolve}=require('node:path');
const {JSDOM}=require('jsdom');
const read=name=>fs.readFileSync(resolve(__dirname,'../web',name),'utf8');

function fixture(t) {
    const {window:w}=new JSDOM(read('index.html'),{runScripts:'outside-only',pretendToBeVisual:true});
    const d=w.document,opened=[],saved=new Set(),timeouts=new Map(),storage=new Map(),notices=[];
    let tick,sec=70,progress=.5,subtitle='Show',api,player,signal;
    w.setInterval=fn=>{tick=fn;return 1;};
    w.clearInterval=()=>{tick=null;};
    w.setTimeout=(fn,ms)=>{timeouts.set(ms,fn);return ms;};
    w.clearTimeout=id=>timeouts.delete(id);
    w.VelaPlayer=function(video,notify){
        player=this;signal=notify;
        this.open=url=>{opened.push(url);notify('loading');notify('playing');};
        this.stop=()=>{};
        this.progress=()=>({seconds:sec,duration:0});
        this.tracks=type=>type==='TEXT'?[{id:2,label:'es'}]:[];
        this.picture=()=>true;
    };
    w.eval(read('playback.js'));
    api=w.VelaPlayback({native:true,toast:s=>notices.push(s),fullscreen(){},changed(){},
        get:(k,v)=>storage.has(k)?storage.get(k):v,set:(k,v)=>storage.set(k,v),t:s=>s});
    function play(n){
        const normal=Array.from({length:13},(_,i)=>i);
        const rows=arr=>({length:arr.length,index:arr.indexOf(n),at(index){
            const i=arr[index];
            if(i==null)return null;
            return {title:'TV '+i,current:i===n,programme:subtitle+i,nextTitle:'After '+i,nextTime:'15:45',
                remaining:'3 min',progress,favorite:saved.has(i),toggleFavorite(){
                    if(saved.has(i))saved.delete(i);else saved.add(i);return saved.has(i);
                },open:()=>play(i)};
        }});
        api.play({live:true,title:'Show '+n,subtitle:'TV '+n,channelList:rows(normal),
            channelGroup:k=>rows(k==='favorites'?[...saved]:normal),url:'https://demo.invalid/'+n,
            metadata:()=>({title:subtitle+n,subtitle:'TV '+n,next:'15:45  ·  After '+n,startTime:Date.now()-1e5,endTime:Date.now()+1e5})});
    }
    const key=(...keys)=>keys.forEach(k=>{api.key(k,{type:'keydown'});api.key(k,{type:'keyup'});});
    t.after(()=>{api.close();w.close();});
    play(0);
    let now=Date.now();
    w.Date.now=()=>now;
    return {d,api,key,opened,saved,timeouts,play,signal,player,storage,notices,tick(){tick();},
        advance(n,steps=1){while(n-->0){now+=1000;sec+=steps;tick();}},
        change(){progress=.75;subtitle='New';}};
}
test('Selected and playing channels differ, the minute rolls over in place and OK updates both programme labels',t=>{
    const f=fixture(t),{key,d}=f;
    const initial=d.defaultView.Date.now();
    d.defaultView.Date.now=()=>initial;
    key('Right','Down');
    const row=d.activeElement;
    assert.equal(d.querySelectorAll('.osd-channel').length,6);
    assert.ok(d.querySelector('.on-air').textContent.includes('TV 0'));
    assert.ok(row.textContent.includes('TV 1'));
    assert.ok(d.querySelector('.osd-follow').textContent.includes('After 1'));
    f.change();d.defaultView.Date.now=()=>initial+61000;f.tick();
    assert.equal(row,d.activeElement);
    assert.equal(row.querySelector('strong').textContent,'New1');
    assert.equal(row.querySelector('i div').style.width,'75%');
    key('OK');
    assert.equal(d.querySelector('#now').textContent,'New1');
    assert.equal(d.querySelector('.osd-title').textContent,'After 1');
    assert.equal(f.opened.length,2);
});
test('Up and Down preselect a neighbour across pages, leaving the decoder alone until OK',t=>{
    const {key,d,play,opened}=fixture(t);
    play(5);
    key('Down');
    assert.equal(d.activeElement.querySelector('b').textContent,'TV 6');
    assert.match(d.querySelector('.osd-follow').textContent,/After 6/);
    assert.equal(d.querySelectorAll('.osd-channel').length,6);
    key('Back','Up');
    assert.equal(d.activeElement.querySelector('b').textContent,'TV 4');
    assert.equal(opened.length,2);
    key('OK');
    assert.equal(opened.at(-1),'https://demo.invalid/4');
    assert.equal(d.querySelector('.osd-number').textContent,'5');
    play(0);key('Up');
    assert.ok(d.activeElement.classList.contains('on-air'));
    play(12);key('Down');
    assert.ok(d.activeElement.classList.contains('on-air'));
});
test('Live OK toggles info, hold changes the playing favourite and Back hides info before leaving',t=>{
    const {api,key,timeouts,d,saved,opened}=fixture(t);
    const quiet=()=>d.getElementById('picture').classList.contains('quiet');
    key('OK');assert.ok(quiet());
    key('OK');assert.ok(!quiet());
    api.key('OK',{type:'keydown'});
    assert.ok(!timeouts.has(4200));
    timeouts.get(650)();
    api.key('OK',{type:'keyup'});
    assert.ok(saved.has(0));
    assert.ok(!quiet());
    assert.equal(opened.length,1);
    key('Right');assert.match(d.activeElement.textContent,/★/);
    key('Back','Back');assert.ok(quiet());assert.equal(api.active(),true);
    key('Back');assert.equal(api.active(),false);
});
test('A pending long press is cancelled by browsing, buffering or changing the channel',t=>{
    const {api,key,timeouts,d,saved,signal,play}=fixture(t);
    const down=()=>api.key('OK',{type:'keydown'});
    const up=()=>api.key('OK',{type:'keyup'});
    down();key('Down');up();
    assert.ok(!timeouts.has(650));assert.equal(d.activeElement.querySelector('b').textContent,'TV 1');
    key('Back');down();signal('loading');up();assert.ok(!timeouts.has(650));
    signal('playing');down();play(2);up();assert.ok(!timeouts.has(650));
    assert.equal(d.querySelector('#now').textContent,'Show2');
    assert.deepEqual([...saved],[]);
});
test('Guide sample shows the live strip and channels but keeps finite clip pause and completion',t=>{
    const {api,d,key,player,signal}=fixture(t);
    let attempts=0;
    player.toggle=()=>{attempts++;signal('paused');return true;};
    api.play({demoLive:true,live:false,title:'Sintel',url:'media/demo.mp4',subtitle:'Cine',
        metadata:()=>({title:'Sintel',subtitle:'Cine',next:'18:30 · Upcoming · Title',
            startTime:Date.now()-40000,endTime:Date.now()+60000,remaining:'1 min'}),
        channelList:{index:0,length:1,at:()=>({title:'Cine',current:true,programme:'Sintel'})}});
    assert.equal(api.live(),false);
    assert.ok(d.getElementById('playback').classList.contains('osd-live'));
    assert.match(d.querySelector('#source').textContent,/Cine.*Sin sonido/);
    assert.equal(d.querySelector('.osd-title').textContent,'Upcoming · Title');
    assert.equal(d.querySelector('.osd-timeline #remaining').textContent,'1 min');
    key('OK');assert.equal(attempts,1);
    key('Right');assert.match(d.activeElement.textContent,/Cine/);
    signal('ended');assert.equal(api.active(),false);
});
test('Long artwork titles and programme changes update the controls without focus loss',t=>{
    const {api,d,key,advance}=fixture(t);
    let title='Una película con un título de programa bastante largo', next='Cine · Especial';
    api.play({live:true,url:'https://demo.invalid/tv',metadata:()=>({title,next})});
    assert.ok(d.querySelector('#now.osd-long'));
    assert.equal(d.querySelector('.osd-title').textContent,next);
    key('Left');
    const original=d.activeElement;
    title='Next';next='';advance(1);
    assert.equal(d.querySelector('.osd-tiles h2 span').textContent,title);
    assert.equal(d.activeElement,original);
    key('Back');
    assert.ok(d.querySelector('#strip.osd-solo'));
    assert.ok(!d.querySelector('#now.osd-long'));
    assert.equal(d.querySelector('.osd-title').textContent,'');
    assert.equal(d.getElementById('progress').hidden,true);
});
test('A failed live signal can be retried by explicitly reselecting the playing channel',t=>{
    const {signal,key,opened}=fixture(t);
    signal('error');key('Right','OK');
    assert.equal(opened.length,2);assert.equal(opened[0],opened[1]);
});
test('Hold OK changes favourites without tuning, the last favourite can be removed and the list restored',t=>{
    const f=fixture(t),{key,d}=f;
    const hold=()=>{f.api.key('OK',{type:'keydown'});f.timeouts.get(650)();f.api.key('OK',{type:'keyup'});};
    key('Right','Down');hold();assert.ok(f.saved.has(1));
    key('Right');assert.equal(d.querySelectorAll('.osd-channel').length,1);
    hold();assert.ok(d.querySelector('.osd-empty'));
    key('Left');
    assert.equal(d.querySelectorAll('.osd-channel').length,6);
    assert.equal(f.opened.length,1);
});
test('Playback tile focus skips unsupported controls and restores the same tile from More',t=>{
    const {key,d}=fixture(t);
    key('Left');
    assert.ok(d.activeElement.textContent.includes('Subtítulos'));
    key('Right','Right','OK');
    assert.ok(d.querySelector('.osd-options'));
    key('Back');
    assert.ok(d.activeElement.textContent.includes('Más'));
    key('Back');
    assert.equal(d.getElementById('drawer').hidden,true);
});
test('Switching video removes stale programme data and pending channel actions',t=>{
    const {api,key,timeouts,d}=fixture(t);
    key('Right');api.key('OK',{type:'keydown'});
    assert.ok(timeouts.has(650));
    api.play({title:'Offline',url:'media/demo.mp4'});
    assert.equal(timeouts.has(650),false);
    assert.equal(d.querySelector('.osd-title').textContent,'');
    assert.equal(d.querySelector('#drawer').textContent,'');
    assert.equal(d.querySelector('#now').textContent,'Offline');
});
test('CH bursts tune the first and final channel only and pending choices cancel safely',t=>{
    const {api,key,timeouts,d,opened}=fixture(t);
    key('ChannelUp','ChannelUp','ChannelUp','ChannelUp');
    assert.equal(opened.length,2);
    assert.equal(opened[1],'https://demo.invalid/1');
    assert.match(d.querySelector('.osd-zapping').textContent,/TV 4/);
    timeouts.get(120)();
    assert.equal(opened[2],'https://demo.invalid/4');
    key('ChannelDown','Back');
    assert.equal(timeouts.has(120),false);
    assert.equal(api.active(),true);
    key('ChannelDown','ChannelDown','OK');
    assert.equal(opened[3],'https://demo.invalid/2');
    key('ChannelUp','Stop');
    assert.equal(timeouts.has(120),false);
    assert.equal(api.active(),false);
});
test('Number preview resolves only the requested position, shows the programme and tunes on OK alone',t=>{
    const {d,key,opened,timeouts}=fixture(t);
    key('1','2');
    const preview=d.querySelector('.osd-zapping');
    assert.match(preview.textContent,/12.*TV 11.*OK.*Show11.*3 min/);
    assert.equal(opened.length,1);
    key('OK');
    assert.equal(opened.length,2);
    assert.equal(opened.at(-1),'https://demo.invalid/11');
    assert.equal(preview.textContent,'');
    assert.ok(!timeouts.has(4000));
    key('0','0','3','OK');
    assert.equal(opened.at(-1),'https://demo.invalid/2');
});
test('Number preview times out, rejects out-of-range positions and cancels without changing channels',t=>{
    const {d,key,opened,timeouts,play}=fixture(t);
    key('3');timeouts.get(4000)();
    assert.equal(d.querySelector('.osd-zapping').textContent,'');
    key('3','Back','9','9');
    assert.match(d.querySelector('.osd-zapping').textContent,/Sin resultados/);
    key('OK','3','Right');
    assert.ok(d.activeElement.classList.contains('on-air'));
    assert.equal(opened.length,1);
    key('Back','4');play(6);
    assert.equal(opened.length,2);
    assert.ok(!timeouts.has(4000));
    assert.equal(d.querySelector('.osd-zapping').textContent,'');
});
test('Typing a channel position supersedes a pending CH burst without opening either candidate',t=>{
    const {key,opened,timeouts}=fixture(t);
    key('ChannelUp','ChannelUp','8');assert.equal(opened.length,2);
    assert.ok(!timeouts.has(120));
    key('OK');assert.equal(opened.at(-1),'https://demo.invalid/7');
});
test('Favorites not containing the playing channel still have a focused first row',t=>{
    const {key,d,saved}=fixture(t);
    saved.add(3);key('Right','Right');
    assert.ok(d.activeElement.classList.contains('osd-channel'));
    assert.match(d.activeElement.textContent,/TV 3/);
    assert.equal(d.querySelector('.osd-channel.on-air'),null);
});
test('Live clock stuck at zero reconnects once, stops and never loops until manual retry',t=>{
    const {api,key,opened,advance,player,d}=fixture(t);
    player.progress=()=>({seconds:0,duration:0});
    api.play({live:true,title:'One',url:'https://demo.invalid/one'});
    advance(11);assert.equal(opened.length,2);
    advance(1);assert.equal(opened.length,3);
    advance(60);assert.equal(opened.length,3);
    assert.match(d.getElementById('status').textContent,/reintentar/);
    key('OK');assert.equal(opened.length,4);
});
test('Pausing a live stream or losing its clock does not consume retries',t=>{
    const {opened,advance,signal,player}=fixture(t);
    signal('paused');advance(24,0);
    signal('playing');advance(5,0);
    const read=player.progress;
    player.progress=()=>null;advance(15,0);player.progress=read;
    advance(8,0);assert.equal(opened.length,1);
    advance(5,0);assert.equal(opened.length,2);
});
test('No looping a finished single-signal stream, and a timeout cannot repeat a failed start',t=>{
    const {api,opened,signal,player,d}=fixture(t);
    signal('ended');assert.equal(opened.length,1);
    player.open=url=>{opened.push(url);signal('loading');signal('error','','timeout');};
    api.play({live:true,title:'Never starts',url:'https://demo.invalid/failure'});
    assert.equal(opened.length,2);
    assert.match(d.getElementById('status').textContent,/reintentar/);
});
test('Recently working slot survives a revisit without storing a URL or renewing on revisit',t=>{
    const {api,opened,signal,storage,advance}=fixture(t);
    const src={live:true,title:'TV',url:'https://demo.invalid/first',tuningKey:'ch',alternatives:['https://demo.invalid/backup']};
    api.play(src);signal('error');advance(4);
    assert.equal(storage.has('signalHints'),false);
    advance(2);
    const first=storage.get('signalHints').ch;
    assert.equal(first.slot,1);
    assert.doesNotMatch(JSON.stringify(first),/https|invalid/);
    api.play(src);assert.equal(opened.at(-1),src.alternatives[0]);
    advance(20);assert.equal(storage.get('signalHints').ch.until,first.until);
    advance(581);api.play(src);
    assert.equal(opened.at(-1),src.url);
});
test('An exhausted signal family can recover after a minute of advancing playback',t=>{
    const {api,opened,signal,advance,d}=fixture(t);
    const src={live:true,title:'TV',url:'https://demo.invalid/first',alternatives:['https://demo.invalid/backup']};
    api.play(src);signal('error');advance(59);signal('error');
    assert.equal(opened.length,3);
    assert.match(d.getElementById('status').textContent,/reintentar/);
    api.play(src);signal('error');advance(61);signal('error');
    assert.equal(opened.length,6);
    assert.equal(opened.at(-1),src.url);
});
test('Refreshed track picker follows IDs, survives disappearance and avoids writing stale choices',t=>{
    const {key,d,player,advance,storage,api}=fixture(t);
    api.play({live:true,title:'TV',url:'https://demo.invalid/list',tuningKey:'ch'});
    let rows=[{id:7,label:'fr'},{id:4,label:'es'}];
    player.tracks=type=>type==='AUDIO'?rows:[];
    const changes=[];
    player.track=(type,id)=>{changes.push([type,id]);return true;};
    key('Menu','OK','Down');
    assert.equal(d.activeElement.textContent,'es');
    rows=[{id:4,label:'es'},{id:7,label:'fr'}];advance(2);
    assert.equal(d.activeElement.textContent,'es');
    const focus=d.activeElement;advance(2);
    assert.equal(d.activeElement,focus);
    rows=[{id:7,label:'fr'}];key('OK');
    assert.deepEqual(changes,[]);
    assert.equal(d.activeElement.textContent,'fr');
    key('OK');assert.deepEqual(changes,[['AUDIO',7]]);
    assert.equal(storage.get('signalOptions').ch.AUDIO.label,'fr');
    key('Menu','OK');rows=[];advance(2);
    assert.ok(d.activeElement.textContent.includes('Imagen'));
});
test('VOD reports one pause and resume, resumes on retry, and calls end after close',t=>{
    const {api,key,signal,player,advance}=fixture(t);
    const events=[];
    player.seek=s=>{events.push('seek '+s);return true;};
    api.play({url:'media/demo.mp4',onPause:(p,s)=>events.push([p,s]),
        onEnd:()=>events.push('end'),onClose:()=>events.push('close')});
    advance(6);signal('paused');signal('paused');signal('loading');signal('playing');
    signal('error');key('OK');signal('ended');
    assert.deepEqual(events,[[true,76],[false,76],'seek 76','close','end']);
});
test('Live network loss holds the original signal until connectivity is stable, then tries it once',t=>{
    const {api,opened,signal,d,advance}=fixture(t);
    let online=false;
    Object.defineProperty(d.defaultView.navigator,'onLine',{get:()=>online});
    const src={url:'https://demo.invalid/initial',live:true,alternatives:['https://demo.invalid/alternative']};
    api.play(src);
    signal('error','','network');advance(5);
    assert.match(d.getElementById('status').textContent,/Sin conexión/);
    online=true;advance(1);online=false;advance(2);online=true;advance(1);
    assert.equal(opened.length,2);
    advance(1);assert.equal(opened.at(-1),src.url);
    signal('error','','network');assert.equal(opened.at(-1),src.alternatives[0]);
});
test('Offline wait expires, never launches a backup in the background, and OK can retry',t=>{
    const {api,key,opened,signal,d,advance}=fixture(t);
    Object.defineProperty(d.defaultView.navigator,'onLine',{value:false});
    api.play({url:'https://demo.invalid/a',live:true,alternatives:['https://demo.invalid/b']});
    signal('error','','timeout');advance(62);
    assert.equal(opened.length,2);
    assert.match(d.getElementById('status').textContent,/reintentar/);
    key('OK');assert.equal(opened.length,3);
    signal('error','','network');key('Back');
    assert.equal(api.active(),false);
});
test('App in background, pause and zapping suppress stale automatic recovery',t=>{
    const {api,key,opened,signal,d,advance,play}=fixture(t);
    let hidden=false,online=false;
    Object.defineProperty(d,'hidden',{get:()=>hidden});
    Object.defineProperty(d.defaultView.navigator,'onLine',{get:()=>online});
    const source={url:'https://demo.invalid/initial',live:true,alternatives:['https://demo.invalid/alternative']};
    api.play(source);signal('paused');signal('error','','network');online=true;advance(2);
    assert.equal(opened.length,2);
    api.play(source);hidden=true;signal('error','','network');advance(5);
    assert.equal(opened.length,3);
    hidden=false;online=false;play(0);signal('error','','network');
    hidden=true;online=true;advance(3);assert.equal(opened.length,4);
    hidden=false;key('ChannelUp');advance(12);assert.equal(opened.length,5);
    assert.equal(opened.at(-1),'https://demo.invalid/1');
});
