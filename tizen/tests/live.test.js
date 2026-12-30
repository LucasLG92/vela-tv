// No external accounts, service calls or Tizen SDK required.
const test = require('node:test');
const assert = require('node:assert/strict');
const path = require('node:path');
const fs = require('node:fs');
const {JSDOM} = require('jsdom');
const source = name => fs.readFileSync(path.resolve(__dirname,'../web',name),'utf8');

function fixture(t, routes={}, native=false, vault=null, remember=false) {
    const {window:w} = new JSDOM('<div id="pane"></div>',{runScripts:'outside-only'});
    const d = w.document;
    const calls = [], plays = [], storage = {}, hints = [];
    w.TextDecoder = TextDecoder;
    if (native) w.webapis = {avplay:{}};
    w.fetch = async (url,options)=>{
        calls.push(url);
        assert.equal(options.credentials,'omit');
        assert.equal(options.cache,'no-store');
        assert.equal(options.redirect,'error');
        const result = typeof routes==='function' ? routes(url) : routes[url];
        if (result instanceof Promise || result instanceof Response) return result;
        if (result == null) return new Response('missing',{status:404});
        return new Response(typeof result==='string'?result:JSON.stringify(result));
    };
    w.eval(source('data.js'));
    w.eval(source('live.js'));
    const api=w.VelaLive;
    t.after(()=>{api.reset();w.close();});
    const ctx = {pane:d.getElementById('pane'),native,
        get:(k,fallback)=>storage[k]||fallback, set:(k,v)=>storage[k]=JSON.parse(JSON.stringify(v)),
        changed(){}, t:s=>s, profileId:'pilot',
        play:item=>{plays.push(item);item.onStart?.();},
        rail:()=>hints.push('rail'),toast:text=>hints.push(text),
        go:(id,opts)=>{assert.equal(id,'live');api.mount(ctx,opts);}
    };
    if(vault)ctx.vault=vault;
    storage.remember=remember;
    const screen=api.mount(ctx);
    const el=key=>d.querySelector('[data-live="'+key+'"]');
    const press=(...keys)=>keys.forEach(k=>screen.key(k));
    const connect = (url, user='', pass='',epg='')=>{
        el('source').click();
        if (user) {
            el('xc').click();
            el('username').value=user;el('password').value=pass;
        }
        el('address').value=url;
        el('epg').value=epg;
        el('submit').click();
    };
    return {api,screen,d,ctx,hints,plays,storage,connect,calls,el,press,
        focus:()=>d.activeElement.dataset.live, text:()=>d.body.textContent};
}
const settle = async ()=>{for(let i=0;i<5;i++) await new Promise(resolve=>setImmediate(resolve));};
const address = 'https://list.invalid/tv.m3u';
const channels = '#EXTM3U\n' + Array.from({length:14},(_,i)=>
    '#EXTINF:-1 tvg-id="'+i+'" group-title="'+(i<8?'General':'Cine')+'",Canal '+i+' HD\nlive/'+i+'.m3u8').join('\n');

function guide(id) {
    const stamp = d=>new Date(d+3600000).toISOString().slice(0,19).replace(/\D/g,'')+' +0100';
    const start = Date.now()-15*60000;
    const items = ['Previo','Ahora &amp; cine [COLOR tomato]T1[/COLOR]','Después','Más tarde'];
    return '<tv><channel id="'+id+'"><display-name>Canal 0</display-name></channel>'+
        items.map((title,i)=>'<programme start="'+stamp(start+(i-1)*1800000)+'" stop="'+stamp(start+i*1800000)+'" channel="'+id+'">'+
            '<title>'+title+'</title></programme>').join('')+'</tv>';
}

test('demo starts on categories, shows six channels and plays only the included clip', t=>{
    const f=fixture(t);
    assert.equal(f.focus(),'group:0');
    f.press('Right','OK');
    assert.equal(f.plays[0].url,'media/demo.mp4');
    f.press('Down','Down','Down','Down','Down');
    assert.equal(f.focus(),'row:5');
    assert.equal(f.d.querySelectorAll('.vl-line').length,6);
    f.press('OK');
    assert.equal(f.plays.length,1);
    f.press('Up','Left','Left');
    assert.equal(f.hints.at(-1),'rail');
});

test('M3U resolves HTTPS variants, XMLTV offsets, catch-up, media metadata and future reminders',async t=>{
    const xml='https://list.invalid/epg.xml';
    const data=channels.replace('#EXTM3U','#EXTM3U x-tvg-url="epg.xml"')+
        '\n#EXTINF:-1 tvg-id="0" group-title="General" catchup-days="3" catchup-source="https://provider.invalid/archive/{utc}/{duration}",Canal 0 FHD\nhttps://high.invalid/0.m3u8';
    const f=fixture(t,{[address]:data,[xml]:guide('alt-0')});
    f.connect(address);await settle();
    assert.deepEqual(f.calls,[address,xml]);
    assert.equal(f.api.search('canal').length,14);
    assert.equal(f.api.search('AHORA')[0].title,'Canal 0');
    assert.equal(f.api.search('canal 0')[0].subtitle,'Ahora & cine T1');
    assert.equal(f.d.querySelectorAll('.vl-line').length,6);
    f.press('Right','OK');
    const playback=f.plays.at(-1);
    assert.equal(playback.url,'https://high.invalid/0.m3u8');
    assert.equal(playback.alternatives[0],'https://list.invalid/live/0.m3u8');
    assert.equal(playback.channelList.length,14);
    assert.equal(playback.channelList.index,0);
    assert.equal(playback.channelList.at(0).current,true);
    assert.match(playback.channelList.at(0).subtitle,/Ahora & cine/);
    const now=f.d.defaultView.Date.now;
    f.d.defaultView.Date.now=()=>now()+1800000;
    assert.match(playback.channelList.at(0).subtitle,/Después/);
    f.d.defaultView.Date.now=now;
    assert.match(playback.metadata().next,/Después/);
    assert.equal(playback.metadata().endTime-playback.metadata().startTime,1800000);
    f.press('Right','OK');
    assert.equal(f.focus(),'remind');
    f.press('OK');
    assert(f.el('alerts'));
    f.press('Back','Left','OK');
    assert.equal(f.focus(),'replay');
    f.press('OK');
    assert.match(f.plays.at(-1).url,/^https:\/\/provider\.invalid\/archive\/\d+\/1800$/);
    assert.equal(f.plays.at(-1).live,false);
    assert.equal(f.plays.at(-1).channelList,null);
});

test('full channel order survives changes, quiet closes keep the existing guide, exiting restores exact focus',async t=>{
    const many=channels+Array.from({length:86},(_,i)=>
        '\n#EXTINF:-1,Canal '+(i+14)+'\nhttps://list.invalid/'+(i+14)+'.ts').join('');
    const f=fixture(t,{[address]:many});
    f.connect(address);await settle();
    f.press('Right','OK');
    const first=f.plays.at(-1),list=first.channelList;
    assert.equal(list.length,100);
    assert.equal(list.at(-1),null);
    assert.equal(list.at(100),null);
    const guide=f.el('row:0');
    first.onClose(true);
    assert.equal(guide,f.el('row:0'));
    list.at(99).open();
    const last=f.plays.at(-1);
    assert.equal(last.subtitle,'Canal 99');
    assert.equal(last.channelList.index,99);
    assert.equal(last.channelList.at(0).title,'Canal 0');
    last.onClose(false);
    assert.equal(f.focus(),'row:99');
    f.press('Left','Down','Down','Right','OK');
    const recent=f.plays.at(-1);
    assert.equal(recent.channelList.length,2);
    recent.onClose(true);
    recent.channelList.at(1).open();
    const next=f.plays.at(-1);
    assert.equal(next.channelList.at(0).title,'Canal 99');
    assert.equal(next.channelList.index,1);
    assert.equal(next.channelList.at(1).title,'Canal 0');
    next.onClose(false);
    assert.equal(f.focus(),'row:0');
    assert.equal(f.api.home()[0].items[0].title,'Canal 0');
    f.api.reset();
    assert.equal(next.channelList.at(0),null);
});

test('favorites are ordered independently of source order, hidden groups can be restored and search is reversible',async t=>{
    const f=fixture(t,{[address]:channels});
    f.connect(address);await settle();
    f.press('Right','Menu','OK','Down','Menu','OK','Menu');
    f.el('higher').click();
    f.press('Back','Left','Down','Right','OK');
    assert.equal(f.plays.at(-1).subtitle,'Canal 1');
    assert.equal(f.api.home()[0].items[0].title,'Canal 1');
    f.press('Menu');f.el('hideGroup').click();
    assert.equal(f.api.search('canal').length,6);
    f.el('manage').click();f.el('item0').click();f.press('Back');
    assert.equal(f.api.search('canal').length,14);
    f.el('find').click();f.el('q').value='canal 5';
    f.el('submit').click();
    assert.equal(f.d.querySelectorAll('.vl-line').length,1);
    f.el('find').click();
    f.el('mode').click();
    assert.equal(f.d.querySelectorAll('.vl-line').length,6);
    assert.equal(f.d.querySelector('.vl-line').querySelectorAll('.vl-cell').length,2);
    f.press('Down','Right','Menu');f.el('hide').click();
    assert.equal(f.api.search('canal').length,13);
    assert.doesNotMatch(JSON.stringify(f.storage),/Canal|https|General/);
});

test('Xtream is restricted to AVPlay, rejects malformed links and clears credentials after submission',async t=>{
    const f=fixture(t);
    f.el('source').click(); f.el('xc').click();
    assert.equal(f.el('password'),null);
    f.press('Back');
    f.connect('http://list.invalid/file');
    assert.equal(f.calls.length,0);
    const tv=fixture(t,url=>{
        if(url.includes('get_live_categories')) return [{category_id:'1',category_name:'Deporte'}];
        if(url.includes('get_live_streams')) return [{stream_id:52,category_id:'1',epg_channel_id:'es',name:'Canal HD',
            tv_archive:1,tv_archive_duration:2,stream_icon:'https://demo.invalid/logo?password=sample123'}];
        if(url.includes('xmltv.php')) return guide('es');
    },true);
    tv.connect('https://demo.invalid','test account','sample123');await settle();
    assert.equal(tv.calls.length,3);
    assert.equal(tv.api.search('canal').length,1);
    tv.press('Right','OK');
    assert.equal(tv.plays[0].private,true);
    assert.match(tv.plays[0].url,/test%20account\/sample123\/52\.m3u8$/);
    assert.match(tv.plays[0].alternatives[0],/52\.ts$/);
    tv.press('Left','OK','OK');
    assert.match(tv.plays[1].url,/timeshift\/test%20account\/sample123\/30\/\d{4}-\d\d-\d\d:\d\d-\d\d\/52\.ts$/);
    assert.doesNotMatch(tv.d.body.innerHTML + JSON.stringify(tv.storage),/sample123|test account/);
    tv.api.reset();tv.api.init({...tv.ctx,profileId:'second'});
    assert.equal(tv.api.search('Canal').length,0);
});

test('new loads cancel the previous operation and an oversized reply preserves the current list',async t=>{
    let resolve;
    const pending = new Promise(fn=>{resolve=fn;});
    const f=fixture(t,{
        'https://slow.invalid/':pending,
        [address]:channels,
        'https://large.invalid/':new Response('oversized',{headers:{'content-length':'1000000000'}})
    });
    f.connect('https://slow.invalid/');
    f.el('cancel').click();
    f.connect(address);await settle();
    resolve(new Response('#EXTM3U\n#EXTINF:-1,Obsoleto\nhttps://stale.invalid/'));await settle();
    assert.equal(f.api.search('Canal').length,14);
    f.connect('https://large.invalid/');await settle();
    assert.equal(f.api.search('Canal').length,14);
    assert.match(f.text(),/Sin canales/);
});

test('XMLTV alignment is repairable, remembered by opaque ID and reset to automatic',async t=>{
    const f=fixture(t,{
        [address]:channels,
        'https://epg.invalid/':guide('unknown').replace('Canal 0','Nueva señal').replace('</channel>','<icon src="https://art.invalid/correct.png"/></channel>')
    });
    f.connect(address,'','','https://epg.invalid/');await settle();
    assert.equal(f.api.search('ahora').length,0);
    f.press('Right','Menu');
    f.el('repair').click();
    f.el('station').value='nueva senal';
    f.el('station').dispatchEvent(new f.d.defaultView.KeyboardEvent('keydown',{key:'Enter'}));
    assert.equal(f.el('match0').textContent,'Nueva señal');
    f.press('OK');await settle();
    assert.equal(f.api.search('ahora')[0].image,'https://art.invalid/correct.png');
    assert.doesNotMatch(JSON.stringify(f.storage),/Nueva|unknown|epg\.invalid|https/);
    f.el('sync').click();await settle();
    assert.equal(f.api.search('ahora').length,1);
    f.press('Right','Menu');
    f.el('repair').click(); f.el('auto').click();await settle();
    assert.equal(f.api.search('ahora').length,0);
});

test('What to watch uses feed genres and opens channel choice for exact simulcasts',async t=>{
    const one = guide('first').replaceAll('</title>','</title><category>Documental</category>');
    const two = one.replaceAll('first','second').replace('Canal 0','Canal 1');
    const f=fixture(t,{[address]:channels,'https://epg.invalid/':one.replace('</tv>',two.slice(4))});
    f.connect(address,'','','https://epg.invalid/');await settle();
    f.el('discover').click();
    assert.match(f.el('event0').textContent,/2 canales/);
    f.el('genre').click();assert.match(f.el('genre').textContent,/Documental/);
    f.el('event0').click();assert.equal(f.el('match1').textContent,'Canal 1');
    f.el('match1').click();
    assert.equal(f.plays.at(-1).subtitle,'Canal 1');
});

test('browser enforces public HTTPS inputs and does not render embedded subscription links',async t=>{
    const f=fixture(t,{[address]:'#EXTM3U\n#EXTINF:-1,Hidden\nhttps://host.invalid/live/user/pass/44.ts\n#EXTINF:-1,OK\nhttps://test.invalid/stream.m3u8'});
    for(const url of ['https://test.invalid/get.php?username=person&password=word','https://user:pass@list.invalid/public','https://host.invalid/list.m3u?access_token=secret']) {
        assert.equal(f.api.publicURL(url),'');
        f.connect(url);
        assert.equal(f.calls.length,0);
        f.press('Back');
    }
    assert.equal(f.api.publicURL('https://host.invalid/live/user/pass/44.ts'),'');
    assert.equal(f.api.publicURL('https://host.invalid/clip.mp4'),'https://host.invalid/clip.mp4');
    f.connect(address);await settle();
    assert.equal(f.api.search('Hidden').length,0);
    assert.equal(f.api.search('OK').length,1);
});

test('physical short OK waits for release, hold opens options without an accidental tune',async t=>{
    const f=fixture(t,{[address]:channels});
    f.connect(address);await settle();f.press('Right');
    f.screen.key('OK',{type:'keydown'});
    assert.equal(f.plays.length,0);
    f.screen.key('OK',{type:'keyup'});
    assert.equal(f.plays.length,1);
    f.screen.key('OK',{type:'keydown'});
    await new Promise(resolve=>setTimeout(resolve,630));
    f.screen.key('OK',{type:'keyup'});
    assert.equal(f.focus(),'star');
    assert.equal(f.plays.length,1);
});

test('guide offsets move only the selected channel and survive refresh and XMLTV reassignment', async t=>{
    const f=fixture(t,{[address]:channels,'https://epg.invalid/':guide('one')});
    f.connect(address,'','','https://epg.invalid/');await settle();
    assert.equal(f.api.search('ahora').length,1);
    f.press('Right','Menu');f.el('repair').click();
    f.el('offset').focus();f.press('Right','Right');
    assert.match(f.el('offset').textContent,/\+30 min/);
    assert.equal(f.api.search('previo').length,1);
    f.el('match0').click();await settle();
    assert.equal(f.api.search('previo').length,1);
    f.el('sync').click();await settle();
    f.press('Right','Menu');f.el('repair').click();
    f.el('offset').focus();f.press('Left','Left');
    assert.equal(f.api.search('ahora').length,1);
});

test('What to watch offers the same switch option and cancellation for a future show',async t=>{
    const evening=new Date();evening.setHours(20,0,0,0);
    const stamp=d=>d.toISOString().slice(0,19).replace(/\D/g,'')+' +0000';
    const start=stamp(evening);
    evening.setHours(21);
    const xml='<tv><programme channel="0" start="'+start+'" stop="'+stamp(evening)+'"><title>Noche</title></programme></tv>';
    const f=fixture(t,{[address]:channels,'https://epg.invalid/':xml});
    f.d.defaultView.Date.now=()=>evening.getTime()-2*3600000;
    f.connect(address,'','','https://epg.invalid/');await settle();
    f.el('discover').click();f.el('when').click();f.el('event0').click();
    f.el('switch').click();
    assert.match(f.text(),/Cambio programado/);
    f.press('OK');
    assert.equal(f.el('switch').textContent,'Cancelar cambio');
    f.el('switch').click();
    assert.equal(f.el('alerts'),null);
});

for (const mode of ['foreground','blocked','form','hidden','cancelled','profile','source','late']) {
    test('scheduled channel switch: '+mode, async t=>{
        const f=fixture(t,{[address]:channels,'https://epg.invalid/':guide('one')});
        f.connect(address,'','','https://epg.invalid/');await settle();
        const w=f.d.defaultView;
        const original=w.setTimeout.bind(w);
        const arrive=w.Date.now()+15*60000+(mode==='late'?60000:2000);
        const scheduled=[];
        w.setTimeout=(fn,delay)=>{if(delay>10*60000){scheduled.push(fn);return -1;}return original(fn,delay);};
        Object.defineProperty(f.d,'hidden',{value:mode==='hidden'});
        f.ctx.canAutoTune=()=>mode!=='blocked';
        f.press('Right','Right','OK');
        f.el('switch').click();
        assert.equal(scheduled.length,1);
        if(mode==='form') f.el('source').click();
        if(mode==='cancelled') {f.el('alerts').click();f.el('item0').click();}
        if(mode==='profile') f.api.reset();
        if(mode==='source'){f.connect(address);await settle();}
        w.Date.now=()=>arrive;
        scheduled[0]();
        assert.equal(f.plays.length,mode==='foreground'?1:0);
        if(mode==='foreground') assert.equal(f.plays[0].title,'Después');
        if(mode==='blocked'||mode==='form'||mode==='hidden')assert.match(f.hints.at(-1),/Después/);
    });
}

test('six-row pages, collapsed heading and overlay preserve position through cancellation and suspension', async t=>{
    const f=fixture(t,{[address]:channels});
    f.connect(address);await settle();
    assert.equal(f.focus(),'group:0');
    assert.equal(f.d.querySelector('.vl-groups'),null);
    assert.equal(f.d.querySelectorAll('.vl-hours span').length,6);
    f.press('Right', ...Array(6).fill('Down'));
    assert.equal(f.focus(),'row:6');
    assert.equal(f.d.querySelector('.vl-line').dataset.live,'row:6');
    assert.equal(f.d.querySelectorAll('.vl-line').length,6);
    f.press('Up');
    assert.equal(f.focus(),'row:5');
    f.press('ChannelDown','Down');
    assert.equal(f.focus(),'row:12');
    assert.equal(f.d.querySelectorAll('.vl-line').length,2);
    f.press('Left','Down');
    assert.equal(f.focus(),'group:1');
    assert.ok(f.d.querySelector('.vl-groups'));
    assert.equal(f.d.querySelectorAll('.vl-line').length,0);
    f.press('Back');
    assert.equal(f.focus(),'row:12');
    assert.equal(f.d.querySelector('.vl-groups'),null);
    f.screen.key('OK',{type:'keydown'});
    f.screen.suspend();f.screen.resume();f.screen.key('OK',{type:'keyup'});
    assert.equal(f.plays.length,0);
    assert.equal(f.focus(),'row:12');
    f.press('Left','Down','Down','Down','OK');
    assert.equal(f.focus(),'row:0');
    assert.match(f.d.querySelector('.vl-axis .vl-tick').textContent,/General/);
    f.press('Up','OK');
    assert.equal(f.focus(),'group:3');
    assert.ok(f.d.querySelector('.vl-groups'));
});

test('same-window programme moves keep all six DOM rows and show progress or bounded synopsis', async t=>{
    const xml=guide('0').replaceAll('</title>','</title><desc>Hola &amp; cine '+ 'a'.repeat(220)+'</desc>');
    const f=fixture(t,{[address]:channels,'https://epg.invalid/':xml});
    f.connect(address,'','','https://epg.invalid/');await settle();
    const row=f.el('row:0');
    assert.equal(f.d.querySelector('.vl-note').textContent.length,128);
    assert.match(f.d.querySelector('.vl-note').textContent,/Hola & cine/);
    assert.match(f.d.querySelector('.vl-after').textContent,/Después/);
    assert.ok(f.d.querySelector('.vl-progress b'));
    f.press('Right','Right');
    assert.equal(row,f.el('row:0'));
    assert.match(f.d.querySelector('.vl-feature h2').textContent,/Después/);
    assert.match(row.querySelector('.marked').textContent,/Después/);
    assert.equal(f.d.querySelector('.vl-progress'),null);
    f.press('Back');
    assert.match(f.d.querySelector('.vl-feature h2').textContent,/Ahora/);
    assert.equal(f.focus(),'row:0');
});

test('channel drawer exposes current, next, remaining and isolated favourite actions',async t=>{
    const f=fixture(t,{[address]:channels,'https://epg.invalid/':guide('0')});
    f.connect(address,'','','https://epg.invalid/');await settle();
    f.press('Right','OK');
    const item=f.plays[0];
    const c=item.channelGroup('all').at(0);
    assert.match(c.programme,/Ahora/);
    assert.match(c.nextTitle,/Después/);
    assert.match(c.nextTime,/^\d{2}:\d{2}$/);
    assert.match(c.remaining,/min/);
    assert(c.progress>0 && c.progress<1);
    assert.equal(c.favorite,false);
    assert.equal(c.toggleFavorite(),true);
    assert.equal(item.channelGroup('favorites').length,1);
    assert.equal(item.channelGroup('recent').index,0);
    assert.equal(item.channelGroup('all').length,14);
    f.api.reset();
    assert.equal(item.channelGroup('all'),null);
    assert.equal(c.toggleFavorite(),false);
});

function fakeVault(value=null){
    return {value,log:[],
        async ready(){this.log.push('ready');return true;},
        async read(key){this.log.push('read:'+key);return this.value;},
        async save(key,data){this.log.push('save:'+key);this.value=JSON.parse(JSON.stringify(data));return true;},
        async remove(key){this.log.push('remove:'+key);this.value=null;return true;}
    };
}
test('Browser and opt-out never touch the device vault, including after connecting',async t=>{
    for(const [native,remember] of [[false,true],[true,false]]){
        const vault=fakeVault({type:'m3u',url:address});
        const f=fixture(t,{[address]:channels},native,vault,remember);
        await settle();assert.equal(f.calls.length,0);
        f.connect(address);await settle();
        assert.equal(await f.api.remember(),false);
        f.el('source').click();f.el('disconnect').click();
        await settle();assert.deepEqual(vault.log,[]);
    }
});
test('Opt-in M3U stores only the requested HTTPS source, restores quietly and forgets it',async t=>{
    const vault=fakeVault(), epg='https://guide.invalid/tv.xml';
    const f=fixture(t,{[address]:channels,[epg]:guide('0')},true,vault,true);
    await settle();
    f.connect(address,'','',epg);await settle();
    assert.deepEqual(vault.value,{type:'m3u',url:address,epg});
    assert.doesNotMatch(JSON.stringify(f.storage),/https|invalid/);
    f.api.reset();f.api.init(f.ctx);
    await settle();assert.equal(f.api.search('ahora').length,1);
    assert.deepEqual(f.calls,[address,epg,address,epg]);
    assert.equal(vault.log.filter(s=>s==='save:live').length,1);
    f.api.mount(f.ctx);f.el('source').click();f.el('disconnect').click();
    await settle();assert.equal(vault.value,null);
    f.api.reset();f.api.init(f.ctx);await settle();
    assert.equal(f.calls.length,4);
});
test('Xtream opt-in never saves generated playlist, guide or playback URLs, including failed replacements',async t=>{
    const vault=fakeVault();
    const f=fixture(t,url=>{
        if(url.startsWith('https://other.invalid/'))return null;
        if(url.includes('get_live_categories'))return [];
        if(url.includes('get_live_streams'))return [{stream_id:2,name:'Channel Two'}];
        if(url.includes('xmltv'))return '<tv></tv>';
    },true,vault,true);
    f.connect('https://provider.invalid','test-user','test-pass');await settle();
    assert.deepEqual(vault.value,{type:'xc',url:'https://provider.invalid/',user:'test-user',pass:'test-pass',epg:''});
    assert.doesNotMatch(JSON.stringify(f.storage)+f.text(),/test-user|test-pass|provider/);
    f.connect('https://other.invalid/');await settle();
    assert.equal(vault.value.type,'xc');
    f.api.reset();f.api.init(f.ctx);await settle();
    assert.equal(f.api.search('Channel Two').length,1);
});
test('Invalid saved endpoints and unavailable vault never block manual reconnection',async t=>{
    for(const bad of [{type:'m3u',url:'http://test.invalid/'},{type:'xc',url:address,user:'u',pass:'..'},
        {type:'m3u',url:address,epg:'data:text/html,test'}, {type:'xtream',url:address},null]){
        const vault=fakeVault(bad);
        if(!bad)vault.ready=async()=>false;
        const f=fixture(t,{[address]:channels},true,vault,true);
        await settle();assert.equal(f.calls.length,0);
        assert.match(f.text(),/No se pudo recuperar/);
        f.connect(address);await settle();assert.equal(f.api.search('Canal').length,14);
        if(!bad)assert.match(f.hints.at(-1),/solo en esta sesión/);
    }
});
test('Late vault reads cannot replace an explicit choice, cross profiles or close a source form',async t=>{
    for(const mode of ['manual','profile','editing','disabled']){
        let resolve;
        const vault=fakeVault();vault.read=()=>new Promise(r=>{resolve=r;});
        const f=fixture(t,{[address]:channels},true,vault,true);
        await settle();
        if(mode==='profile') f.api.mount({...f.ctx,profileId:'other',vault:null});
        if(mode==='manual') f.connect(address);
        if(mode==='disabled')f.storage.remember=false;
        if(mode==='editing'){f.el('source').click();f.el('address').value='unfinished';}
        resolve({type:'m3u',url:address});await settle();
        assert.equal(f.calls.length,mode==='manual'||mode==='editing'?1:0);
        if(mode==='editing')assert.equal(f.el('address').value,'unfinished');
    }
});
test('Forgetting a source wins over a pending vault write',async t=>{
    let hold;
    const vault=fakeVault();
    vault.save=(key,value)=>new Promise(resolve=>{hold=()=>{vault.value=value;resolve(true);};});
    const f=fixture(t,{[address]:channels},true,vault,true);
    f.connect(address);await settle();
    f.el('source').click();f.el('disconnect').click();hold();await settle();
    assert.equal(vault.value,null);
    assert.equal(vault.log.at(-1),'remove:live');
});
