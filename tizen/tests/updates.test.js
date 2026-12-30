// No network or TV is used. Responses exercise the reference GitHub release layout.
const test=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs'),path=require('node:path'),vm=require('node:vm');
const source=file=>fs.readFileSync(path.resolve(__dirname,'../web',file),'utf8');
const api='https://api.github.com/repos/LucasLG92/vela-tv/releases?per_page=24&page=';
function release(n){
    const tag_name='tizen-v'+n+'-beta.1';
    const names=['Vela-Samsung-'+n+'-beta.1.zip','Vela-Tizen-'+n+'-unsigned.wgt','SHA256SUMS'];
    const prefix='https://github.com/LucasLG92/vela-tv/releases/download/'+tag_name+'/';
    return {tag_name,draft:false,prerelease:true,published_at:'2026-01-01T10:00:00Z',
        assets:names.map(name=>({name,size:1234,state:'uploaded',browser_download_url:prefix+name})),
        body:'### Changes\n\n- **Home** improvements\n- [Guide](https://example.invalid/) / TV\n- <img onerror=alert()>Apps'};
}
function fixture(native=true){
    let now=Date.now(),ready=true,timer;
    const calls=[],alerts=[],store=new Map();
    const window={fetch:async(url,options)=>{
        calls.push({url,options});return new Response(JSON.stringify([release('0.9.9')]));
    }};
    const scope={window,AbortController,TextDecoder,Date:{now:()=>now},setTimeout(cb){timer=cb;},clearTimeout(){timer=null;}};
    vm.runInNewContext(source('updates.js'),scope);
    const updater=()=>window.VelaUpdates.create({native,read:(k,d)=>store.has(k)?store.get(k):d,
        write:(k,v)=>store.set(k,v),ready:()=>ready,notify:v=>alerts.push(v),changed(){}});
    return {window,updater,u:updater(),alerts,calls,store,
        ready(value){ready=value;},hours(hours){now+=hours*3600000;},expire(){timer();}};
}
test('the widget and update client have one Samsung version',()=>{
    const version=/version="(\d+\.\d+\.\d+)"/.exec(source('config.xml'))[1];
    assert.equal(fixture().window.VelaUpdates.version,version+'-beta.1');
});
test('numerical ordering, exact Samsung beta assets and bounded plain text changelog',async()=>{
    const {window,u}=fixture();
    const absent=release('1.0.0'),mismatch=release('1.0.1'),pending=release('1.0.2'),huge=release('1.0.3');
    absent.assets.pop();
    mismatch.assets[0].browser_download_url='https://example.invalid/not-vela';
    pending.assets[1].state='open';
    huge.assets[0].size=80*1024*1024;
    window.fetch=async()=>new Response(JSON.stringify([absent,mismatch,pending,huge,
        {...release('0.11.0'),draft:true},{...release('0.12.0'),tag_name:'v3.0.13'},
        {...release('0.13.0'),prerelease:false},{...release('0.14.0'),published_at:null},
        release('0.9.9'),release('0.10.0'),release('0.9.8'),release('0.9.7')]));
    await u.check();
    const state=u.state();assert.equal(state.available,'0.10.0-beta.1');
    assert.equal(state.history.length,3);
    assert.deepEqual([...state.history[0].notes],['Home improvements','Guide / TV','Apps']);
});
test('non-TV releases are paged over and old TV versions never announce an update',async()=>{
    const {window,u,alerts}=fixture();let page=0;
    window.fetch=async url=>{
        assert.equal(url,api+(++page));
        return new Response(JSON.stringify(page===1?Array(24).fill({tag_name:'v3.0.13'}):[release('0.3.0')]));
    };
    await u.tick();assert.equal(page,2);assert.equal(u.state().available,'');
    assert.equal(u.state().failed,false);assert.equal(alerts.length,0);
});
test('installed app checks only in foreground, sends no account data, announces once and reuses daily cache',async()=>{
    const f=fixture(),{u,calls,alerts}=f;
    f.ready(false);await u.tick();assert.equal(calls.length,0);
    f.ready(true);await u.tick();await u.tick();await f.updater().tick();
    assert.equal(calls.length,1);assert.equal(calls[0].url,api+'1');
    assert.equal(calls[0].options.credentials,'omit');assert.equal(calls[0].options.redirect,'error');
    assert.equal(calls[0].options.referrerPolicy,'no-referrer');
    assert.deepEqual(alerts,['0.9.9-beta.1']);
    f.hours(24);await u.tick();assert.equal(calls.length,2);
    assert.equal(alerts.length,1);
    u.toggle();f.hours(24);await f.updater().tick();assert.equal(calls.length,2);
    await u.check();assert.equal(calls.length,3);
});
test('browser preview is quiet by default and stale responses cannot alert over video',async()=>{
    const f=fixture(false),{u,window,calls,alerts}=f;
    await u.tick();assert.equal(calls.length,0);
    u.toggle();const pending=u.tick();f.ready(false);await pending;
    assert.equal(calls.length,1);assert.equal(alerts.length,0);
    f.ready(true);await u.tick();assert.equal(alerts.length,1);
    window.fetch=async()=>new Response(JSON.stringify([release('0.11.0')]));
    f.hours(24);
    const stale=u.tick();u.cancel();await stale;
    assert.equal(u.state().busy,false);assert.equal(u.state().available,'0.9.9-beta.1');
    assert.equal(alerts.length,1);
});
test('timeout, rate limits and oversized or malformed responses preserve known releases and back off',async()=>{
    const f=fixture(),{u,window,calls}=f;
    await u.check();f.hours(24);let requests=0;
    window.fetch=async(url,{signal})=>new Promise((resolve,reject)=>{
        requests++;signal.addEventListener('abort',()=>reject(Error()));
    });
    const slow=u.tick();await u.check();assert.equal(requests,1);
    f.expire();await slow;assert.ok(u.state().failed);assert.equal(u.state().busy,false);
    await u.tick();assert.equal(requests,1);
    for(const resp of [new Response('[]',{status:403}),new Response('oops'),new Response('x'.repeat(530000)),new Response('[]')]){
        window.fetch=async()=>resp;await u.check();assert.ok(u.state().failed);
        assert.equal(u.state().history[0].id,'0.9.9-beta.1');
    }
    assert.equal(calls.length,1);
});
