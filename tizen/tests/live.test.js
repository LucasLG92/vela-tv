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

function guide(id,now=Date.now()) {
    const stamp = d=>new Date(d+3600000).toISOString().slice(0,19).replace(/\D/g,'')+' +0100';
    const start = now-15*60000;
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

function pieces(value,width=7) {
    const bytes=new TextEncoder().encode(value);
    let pos=0;
    return new Response(new ReadableStream({
        pull(controller) {
            if(pos>=bytes.length){controller.close();return;}
            controller.enqueue(bytes.subarray(pos,pos+width));pos+=width;
        }
    }));
}
test('M3U and XMLTV stream across line breaks, attributes, UTF-8 bytes and the final line',async t=>{
    const f=fixture(t,url=>url===address?
        pieces('#EXTM3U url-tvg="epg.xml"\r\n#EXTINF:-1 tvg-id="0" tvg-name="Café, Cine HD",\r\n#EXTGRP:Niños\r\nclips/0.ts',1):
        pieces(guide('0'),5));
    f.connect(address);await settle();
    assert.equal(f.api.search('cafe')[0].title,'Café, Cine');
    assert.match(f.api.search('cafe')[0].subtitle,/Ahora/);
    f.press('Right','OK');
    assert.equal(f.plays[0].url,'https://list.invalid/clips/0.ts');
});
test('Xtream streams a nested response and rejects a truncated replacement without losing the list',async t=>{
    let valid=true;
    const entries=[{name:'Café, "live" [a,b] \\',stream_id:8,
        category_id:'2',provider:[{text:'quotes " } ], ]'},null,false]},null,
        {name:'Segundo canal',stream_id:9}];
    const f=fixture(t,url=>{
        if(url.includes('get_live_categories'))return [{category_id:2,category_name:'Niños'}];
        if(url.includes('get_live_streams'))return pieces(valid?' \n'+JSON.stringify(entries)+'\r\n':'[{"name":"Reemplazo","stream_id":1},',1);
        return guide('0');
    },true);
    f.connect('https://host.invalid','test','placeholder');await settle();
    assert.equal(f.api.search('Café')[0].title,entries[0].name);
    assert.ok(f.api.search('Segundo')[0]);
    valid=false;f.el('sync').click();await settle();
    assert.ok(f.api.search('Segundo')[0]);
    assert.equal(f.api.search('Reemplazo').length,0);
    assert.match(f.d.querySelector('.vl-warning').textContent,/lista anterior/);
});
test('refresh keeps the category, channel, guide and selected programme through provider reordering',async t=>{
    const epg='https://guide.invalid/tv.xml',routes={[address]:channels,[epg]:guide('10')};
    const f=fixture(t,url=>routes[url]);f.connect(address,'','',epg);await settle();
    f.press('OK','Down','Down','Down','Down','Right','Down','Down','Right','OK');
    f.el('switch').click();
    assert.match(f.text(),/Cambio programado/);
    assert.equal(f.focus(),'row:2');
    routes[address]=channels.replace('#EXTM3U','#EXTM3U\n#EXTINF:-1 group-title="Cine",Nuevo\nhttps://video.invalid/added.ts');
    routes[epg]=pieces(guide('10').slice(0,-12));
    f.el('sync').click();await settle();
    assert.match(f.d.querySelector('.vl-axis .vl-tick').textContent,/Cine/);
    assert.match(f.d.querySelector('.vl-warning').textContent,/Guía anterior/);
    assert.equal(f.api.search('Nuevo').length,1);
    assert.equal(f.api.search('Ahora').length,1);
    assert.equal(f.api.search('Ahora')[0].title,'Canal 10');
    assert.match(f.d.querySelector('.vl-feature h2').textContent,/Después/);
    assert.match(f.text(),/Cambio programado/);
    f.press('Right');assert.equal(f.focus(),'row:3');
    // The provider moved the boundary. The selected slot should not jump
    // backwards, and the reminder for the former title must be cancelled.
    routes[epg]=guide('10',Date.now()+15000).replace('Después','Cambio de programación');
    f.el('sync').click();await settle();
    assert.equal(f.el('alerts'),null);assert.match(f.hints.at(-1),/sin coincidencia/);
    assert.match(f.d.querySelector('.vl-feature h2').textContent,/Cambio de programación/);
});
test('zapping remains valid across refresh and points at the new stream',async t=>{
    let finish;
    const f=fixture(t,{[address]:channels});
    f.connect(address);await settle();
    f.d.defaultView.fetch=()=>new Promise(resolve=>{finish=resolve;});
    f.el('sync').click();f.press('Down','Down','OK');
    const playing=f.plays.at(-1);
    assert.equal(playing.subtitle,'Canal 1');
    const body=channels.replace(/#EXTINF:.*Canal 0 HD\nlive\/0\.m3u8\n/,'').replace('live/2.m3u8','new/2.m3u8');
    finish(new Response(body));await settle();
    assert.equal(playing.channelList.length,13);
    assert.equal(playing.channelList.index,0);
    assert.equal(playing.channelList.at(0).title,'Canal 1');
    playing.channelList.at(1).open();
    assert.equal(f.plays.at(-1).url,'https://list.invalid/new/2.m3u8');
    assert.equal(f.focus(),'row:0');
});
test('guide ticks reuse rows, update the show, and refresh only the XMLTV after standby',async t=>{
    const epg='https://guide.invalid/tv.xml',f=fixture(t,{[address]:channels,[epg]:guide('0')});
    const w=f.d.defaultView;
    let tick;
    const set=w.setInterval.bind(w);
    w.setInterval=(fn,ms)=>{if(ms===30000)tick=fn;return set(fn,ms);};
    f.api.mount(f.ctx);f.connect(address,'','',epg);await settle();
    f.press('Right');
    const node=f.el('row:0');
    tick();assert.equal(f.el('row:0'),node);
    const now=w.Date.now();
    w.Date.now=()=>now+1800000;
    tick();
    assert.match(f.d.querySelector('.vl-feature h2').textContent,/Después/);
    assert.equal(f.focus(),'row:0');
    f.screen.suspend();
    w.Date.now=()=>now+5*3600000;
    tick();assert.deepEqual(f.calls,[address,epg]);
    f.screen.resume();await settle();
    assert.deepEqual(f.calls,[address,epg,epg]);
    tick();assert.deepEqual(f.calls,[address,epg,epg]);
    assert.equal(f.focus(),'row:0');
});
test('Home programme shelves are opt-in, bounded, and keep simulcast choice and future actions',async t=>{
    const epg='https://guide.invalid/tv.xml';
    const evening=new Date();evening.setHours(19,45,0,0);
    const start=+evening,stamp=v=>new Date(v).toISOString().slice(0,19).replace(/\D/g,'')+' +0000';
    const xml='<tv>'+Array.from({length:14},(_,i)=>
        ['Ahora','Noche'].map((name,n)=>'<programme channel="'+i+'" start="'+stamp(start+(n*30-15)*60000)+'" stop="'+stamp(start+(n*30+15)*60000)+'">'+
            '<title>'+name+' '+Math.max(1,i)+'</title><icon src="https://photos.invalid/img.jpg"/></programme>').join('')).join('')+'</tv>';
    const f=fixture(t,{[address]:channels,[epg]:xml});f.d.defaultView.Date.now=()=>start;
    f.connect(address,'','',epg);await settle();
    assert.equal(f.api.home().length,0);
    f.storage.liveNow=true;f.storage.liveTonight=true;
    const rows=f.api.home();
    assert.deepEqual(Array.from(rows,r=>r.id),['live-now','live-tonight']);
    assert.ok(rows.every(r=>r.compact&&r.items.length===12&&r.items[0].image==='https://photos.invalid/img.jpg'));
    assert.equal(rows[0].items[0].progress,.5);
    assert.equal(rows[0].items[0].secondsLeft,900);
    assert.equal(rows[1].items[0].progress,0);
    assert.equal(rows[1].items[1].title,'Noche 2');
    rows[0].items[0].open();
    assert.equal(f.el('match1').textContent,'Canal 1');
    f.el('match1').click();assert.equal(f.plays.at(-1).subtitle,'Canal 1');
    rows[1].items[1].open();
    assert.equal(f.focus(),'remind');
    f.el('switch').click();assert.ok(f.el('alerts'));
    assert.deepEqual(f.calls,[address,epg]);
    assert.doesNotMatch(JSON.stringify(f.storage),/https|Noche/);
});
test('live view settings and What to watch shortcuts apply when remounting',t=>{
    const f=fixture(t);
    f.storage.liveView='list';f.api.mount(f.ctx);
    assert.equal(f.d.querySelector('.vl-hours').textContent,'En emisiónA continuación');
    f.el('mode').click();assert.equal(f.storage.liveView,'guide');
    f.api.mount(f.ctx,{discover:'now'});assert.match(f.el('when').textContent,/Ahora/);
    f.press('Back');assert.equal(f.focus(),'discover');
    f.api.mount(f.ctx,{discover:'tonight'});assert.match(f.el('when').textContent,/Esta noche/);
});

test('large M3U yields between input blocks and only displays one page of 4,000 retained channels',async t=>{
    const data='#EXTM3U\n'+Array.from({length:4100},(_,i)=>
        '#EXTINF:-1 tvg-id="'+i+'" group-title="Noticias",Señal '+i+'\nmedia/'+i+'.ts').join('\n');
    const f=fixture(t,{[address]:data}),w=f.d.defaultView;
    const native=w.setTimeout.bind(w);
    let turns=0;
    w.setTimeout=(fn,ms)=>{
        if(ms===0){turns++;setImmediate(fn);return -1;}
        return native(fn,ms);
    };
    f.connect(address);
    for(let i=0;i<20&&f.el('cancel');i++)await settle();
    assert.ok(turns>=3);
    assert.equal(f.api.search('señal').length,48);
    assert.equal(f.api.search('Señal 3999').length,1);
    assert.equal(f.api.search('Señal 4000').length,0);
    assert.equal(f.d.querySelectorAll('.vl-line').length,6);
    assert.match(f.text(),/4000 canales/);
});
test('stale or cancelled guide refreshes cannot replace the last valid listings',async t=>{
    const epg='https://guide.invalid/tv.xml';
    const routes={[address]:channels,[epg]:guide('0')};
    const f=fixture(t,url=>routes[url]);f.connect(address,'','',epg);await settle();
    let done;
    routes[epg]=new Promise(resolve=>{done=resolve;});
    f.el('sync').click();await settle();
    assert.equal(f.api.search('ahora').length,1);
    f.el('cancel').click();
    done(new Response(guide('0').replace('Ahora','Obsoleto')));await settle();
    assert.equal(f.api.search('ahora').length,1);
    assert.equal(f.api.search('Obsoleto').length,0);
    routes[epg]='<tv></tv>';
    f.el('sync').click();await settle();
    assert.equal(f.api.search('ahora').length,1);
    assert.match(f.text(),/correspondencia/);
});

test('guide demo uses the live information drawer but never requests a missing channel video',t=>{
    const f=fixture(t);
    f.press('Right','OK');
    const sample=f.plays[0];
    assert.equal(sample.demoLive,true);
    assert.equal(sample.groupTitle,'Todos los canales');
    assert.equal(sample.live,false);
    assert.equal(sample.channelList.length,6);
    assert.equal(sample.channelList.at(0).programme,'Sintel');
    sample.channelList.at(1).open();
    assert.equal(f.plays.length,1);
    assert.match(f.hints.at(-1),/Solo Sintel/);
    sample.channelList.at(0).toggleFavorite();
    assert.equal(sample.channelGroup('favorites').length,1);
});

test('What to watch displays six cards and follows the selected card through genre and schedule switches',t=>{
    const f=fixture(t);
    f.el('discover').click();
    assert.equal(f.d.querySelectorAll('.vl-grid .vl-event').length,6);
    assert.equal(f.d.querySelectorAll('.vl-scene').length,6);
    assert.equal(f.d.querySelectorAll('.vl-track:not([hidden])').length,6);
    assert.match(f.el('event0').textContent,/Sintel/);
    f.press('Right','Down');assert.equal(f.focus(),'event4');
    f.press('Up','Up');assert.equal(f.focus(),'genre');
    f.press('Down');assert.equal(f.focus(),'event1');
    f.press('Up','Right');assert.equal(f.focus(),'genre');
    assert.doesNotMatch(f.el('genre').textContent,/Todos/);
    assert.ok(f.d.querySelectorAll('.vl-event').length<6);
    f.press('Up','Left');assert.equal(f.el('when').textContent,'A continuación');
    assert.equal(f.d.querySelectorAll('.vl-track:not([hidden])').length,0);
    f.press('Down','Down','Down','Right','OK');
    assert.equal(f.focus(),'remind');
    f.press('Back');assert.equal(f.focus(),'event4');
    assert.equal(f.el('when').textContent,'A continuación');
    f.press('Back');assert.equal(f.focus(),'discover');
    assert.equal(f.d.querySelector('.vl-scene'),null);
    assert.equal(f.d.querySelector('.vl-feature h2').textContent,'Sintel');
});

test('What to watch limits artwork to the selected card in Essential mode, including on resume',t=>{
    const f=fixture(t);f.storage.performance='eco';
    f.el('discover').click();
    assert.equal(f.d.querySelectorAll('.vl-scene').length,1);
    f.press('Right','Right','Down');
    assert.equal(f.focus(),'event5');
    assert.ok(f.el('event5').querySelector('.vl-scene'));
    assert.equal(f.d.querySelectorAll('.vl-scene').length,1);
    f.screen.suspend();f.screen.resume();
    assert.equal(f.focus(),'event5');
    assert.equal(f.d.querySelectorAll('.vl-scene').length,1);
    assert.equal(f.calls.length,0);
});

test('What to watch pages by remote, updates progress in place and rolls to the next programme',async t=>{
    const epg='https://guide.invalid/tv.xml',start=Date.now();
    const xml='<tv>'+Array.from({length:14},(_,i)=>guide(i.toString()).replace(/^<tv>.*?<programme/,'<programme')
        .replace('</tv>','').replace('Ahora','Canal '+i).replace('Después','Otra '+i)).join('')+'</tv>';
    const f=fixture(t,{[address]:channels,[epg]:xml}),w=f.d.defaultView;
    let tick;
    const set=w.setInterval.bind(w);
    w.setInterval=(fn,ms)=>{if(ms===30000)tick=fn;return set(fn,ms);};
    w.Date.now=()=>start;
    f.api.mount(f.ctx);f.connect(address,'','',epg);await settle();
    f.el('discover').click();
    assert.equal(f.d.querySelectorAll('.vl-event').length,6);
    f.press('ChannelDown','ChannelDown');assert.equal(f.focus(),'event0');
    assert.match(f.el('event0').textContent,/Canal 12/);
    assert.equal(f.d.querySelectorAll('.vl-event').length,2);
    f.press('Left');assert.equal(f.focus(),'event5');
    assert.match(f.el('event5').textContent,/Canal 11/);
    f.press('Right','Right');assert.equal(f.focus(),'event1');
    const tile=f.el('event1');
    w.Date.now=()=>start+3*60000;tick();
    assert.equal(f.el('event1'),tile);
    assert.match(tile.textContent,/Quedan 12 min/);
    w.Date.now=()=>start+18*60000;tick();
    assert.equal(f.focus(),'event1');
    assert.match(f.el('event1').textContent,/Otra 13/);
    assert.deepEqual(f.calls,[address,epg]);
});

test('focused time follows the actual broadcast, long titles fit two lines and the row reads one show',async t=>{
    const epg='https://guide.invalid/tv.xml';
    const title='Una película sobre los océanos y sus misterios';
    const f=fixture(t,{[address]:channels,[epg]:guide('0').replace('Ahora &amp; cine [COLOR tomato]T1[/COLOR]',title)});
    f.connect(address,'','',epg);await settle();
    f.press('Right');
    const line=f.el('row:0'),live=line.querySelector('.vl-air');
    assert.equal(f.d.querySelector('.vl-feature h2.vl-long span').textContent,title);
    assert.ok(live.classList.contains('marked'));
    assert.doesNotMatch(line.getAttribute('aria-label'),/Después/);
    f.press('Right');
    assert.equal(live.classList.contains('marked'),false);
    assert.equal(line.querySelector('.vl-air'),live);
    assert.match(line.getAttribute('aria-label'),/Después/);
    assert.doesNotMatch(line.getAttribute('aria-label'),/océanos/);
    f.press('Back');
    assert.equal(f.focus(),'row:0');
    assert.match(f.el('row:0').getAttribute('aria-label'),/océanos/);
});
