const test=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const {resolve}=require('node:path');
const {JSDOM}=require('jsdom');
const read=name=>fs.readFileSync(resolve(__dirname,'../web',name),'utf8');

function fixture(t) {
    const {window:w}=new JSDOM(read('index.html'),{runScripts:'outside-only',pretendToBeVisual:true});
    const d=w.document,opened=[],saved=new Set(),timeouts=new Map();
    let tick,sec=70,progress=.5,subtitle='Show',api;
    w.setInterval=fn=>{tick=fn;return 1;};
    w.clearInterval=()=>{tick=null;};
    w.setTimeout=(fn,ms)=>{timeouts.set(ms,fn);return ms;};
    w.clearTimeout=id=>timeouts.delete(id);
    w.VelaPlayer=function(video,notify){
        this.open=url=>{opened.push(url);notify('loading');notify('playing');};
        this.stop=()=>{};
        this.progress=()=>({seconds:sec,duration:0});
        this.tracks=type=>type==='TEXT'?[{id:2,label:'es'}]:[];
        this.picture=()=>true;
    };
    w.eval(read('playback.js'));
    api=w.VelaPlayback({native:true,toast(){},fullscreen(){},changed(){},get:(k,v)=>v,set(){},t:s=>s});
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
    return {d,api,key,opened,saved,timeouts,tick(){tick();},change(){progress=.75;subtitle='New';}};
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
