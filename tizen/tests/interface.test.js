// The same script order as the packaged widget. No accounts or external services.
const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { JSDOM } = require('jsdom');
const source = name => fs.readFileSync(path.resolve(__dirname, '../web', name), 'utf8');
const settle = async ()=>{for(let i=0;i<5;i++) await new Promise(resolve=>setImmediate(resolve));};
function screen(t,lang='es',setup) {
    const {window:w}=new JSDOM(source('index.html'),{url:'http://127.0.0.1:8000/test/',runScripts:'outside-only',pretendToBeVisual:true});
    const d=w.document, errors=[], opened=[];
    t.after(()=>{w.dispatchEvent(new w.Event('pagehide'));w.close();assert.deepEqual(errors,[]);});
    w.addEventListener('error',e=>errors.push(e.error && e.error.stack||e.message));
    w.TextEncoder=TextEncoder; w.TextDecoder=TextDecoder;
    w.fetch=async()=>{throw Error('offline');};
    w.localStorage.setItem('vela.samsung.v2.1.language',JSON.stringify(lang));
    let state,elapsed=0;
    if(setup)setup(w);
    for(const script of d.querySelectorAll('script[src]')){
        const name=script.getAttribute('src'); if(name.startsWith('$'))continue;
        w.eval(source(name));
        if(name==='player.js')w.VelaPlayer=function(video,notify){
            this.open=url=>{opened.push(url);notify('loading');state='playing';notify(state);};
            this.stop=()=>{state=null;};
            this.progress=()=>state?{seconds:elapsed,duration:40}:null;
            this.tracks=()=>[];
            this.seek=n=>{elapsed=n;return true;};
            this.picture=()=>true;
            this.toggle=()=>{state=state==='paused'?'playing':'paused';notify(state);};
        };
    }
    const nav=label=>d.querySelector('nav [aria-label="'+label+'"]').click();
    const focus=()=>d.activeElement.getAttribute('aria-label')||d.activeElement.textContent;
    const press=(...codes)=>{
        for(const keyCode of codes)for(const type of ['keydown','keyup'])
            d.activeElement.dispatchEvent(new w.KeyboardEvent(type,{keyCode,bubbles:true,cancelable:true}));
        assert.deepEqual(errors,[]);
    };
    return {press,d,w,nav,focus,opened,state:()=>state,elapsed:()=>elapsed};
}
test('D-pad opens the guide, navigates the sample and restores the active channel',t=>{
    const f=screen(t),{press,d}=f;
    assert.match(f.focus(),/Reproducir prueba/);
    press(37,40,39);
    assert.equal(d.activeElement.dataset.live,'group:0');
    press(39,13);
    assert.equal(f.opened[0],'media/demo.mp4');
    press(13);assert.equal(f.state(),'paused');
    press(13);assert.equal(f.state(),'playing');
    press(37);assert.equal(d.getElementById('drawer').hidden,false);
    press(10009,10009);assert.equal(f.state(),null);
    assert.equal(d.activeElement.dataset.live,'row:0');
    press(37,37);assert.equal(f.focus(),'TV en directo');
});
test('Home detail and saved list use the same keyboard and pointer selection',t=>{
    const {press,focus,nav,d}=screen(t);
    press(40,39,13);
    assert.equal(d.querySelector('#dialogTitle').textContent,'Spring');
    assert.equal(focus(),'Guardar');
    press(13);
    assert.equal(focus(),'Spring');
    nav('Mi lista');press(40,13);
    assert.equal(focus(),'Quitar de mi lista');
    press(13);
    assert.equal(d.querySelectorAll('.card').length,0);
    nav('Inicio');
    d.querySelector('.card[aria-label="Charge"]').click();
    press(10009);assert.equal(focus(),'Charge');
    press(39);assert.equal(focus(),'Big Buck Bunny');
});
test('Public URL entry rejects credentials and clears its field when closed',t=>{
    const {press,d,opened,focus}=screen(t);
    press(39,13);
    for(const bad of ['','javascript:void(0)','http://example.invalid/test.mp4','https://foo:bar@example.invalid/file','https://example.invalid/list.m3u','https://example.invalid/live/a/b/123.ts','https://example.invalid/video?token=sample']){
        d.querySelector('#dialog input').value=bad;
        press(13,13);
        assert.equal(d.activeElement.tagName,'INPUT');
        assert.equal(opened.length,0);
    }
    const good='https://example.invalid/test.m3u8';
    d.querySelector('#dialog input').value=good;
    press(13,13);
    assert.equal(opened[0],good);
    assert.equal(d.querySelector('#dialog input'),null);
    press(10009,13);assert.equal(d.activeElement.value,'');
    press(10009);assert.equal(focus(),'Abrir emisión');
});
test('Switching profiles releases sessions, preserves settings and never duplicates player buttons',t=>{
    const {press,nav,d,w}=screen(t);
    press(40,39,13,13);
    nav('Perfil 1');press(40,13);
    nav('Mi lista');assert.equal(d.querySelectorAll('.card').length,0);
    nav('Perfil 2');press(13);
    nav('Mi lista');assert.equal(d.querySelectorAll('.card').length,1);
    nav('Perfil 1');press(40,40,40,13);
    nav('Ajustes');press(40,40,40,40,40,13,13,13);
    assert.equal(d.querySelector('nav [aria-label="Películas"]'),null);
    assert.equal(w.localStorage.getItem('vela.samsung.v2.guest.lite'),null);
    press(405);assert.equal(d.getElementById('heading').textContent,'Aplicaciones');
    nav('Invitado');press(13);
    assert.ok(d.querySelector('nav [aria-label="Películas"]'));
    assert.equal(d.querySelectorAll('#extra').length,1);
    assert.equal(d.querySelectorAll('#chList').length,1);
});
test('After typing, pressing OK immediately selects results from the new search',async t=>{
    const {press,focus,d,w}=screen(t);
    press(37,404);
    assert.equal(d.activeElement.tagName,'INPUT');
    d.activeElement.value='charge';
    d.activeElement.dispatchEvent(new w.Event('input'));
    press(13);await settle();assert.ok(focus().startsWith('Charge'));
    press(13);assert.equal(d.querySelector('#dialogTitle').textContent,'Charge');
});
test('Guide, channel selector, paging and zapping wrap at the real end of the playlist',async t=>{
    const f=screen(t),{press,d,w}=f;
    const playlist=Array.from({length:100},(_,i)=>'#EXTINF:-1,Station '+i+'\nhttps://stream.invalid/s'+i+'.m3u8').join('\n');
    w.fetch=async()=>new Response('#EXTM3U\n'+playlist);
    const el=key=>d.querySelector('[data-live="'+key+'"]');
    f.nav('TV en directo');el('source').click();
    el('address').value='https://list.invalid/list.m3u';el('submit').click();await settle();
    el('row:0').click();
    assert.equal(f.opened.at(-1),'https://stream.invalid/s0.m3u8');
    press(428);assert.equal(f.opened.at(-1),'https://stream.invalid/s99.m3u8');
    press(39);assert.ok(d.querySelector('#drawer').textContent.includes('100 / 100'));
    press(38,13);assert.equal(f.opened.at(-1),'https://stream.invalid/s98.m3u8');
    press(10009);assert.ok(d.getElementById('picture').classList.contains('quiet'));
    press(10009);assert.equal(d.activeElement.dataset.live,'row:98');
});
for(const lang of ['es','en','pt','fr','it','de'])test('Every section mounts with focus in '+lang,async t=>{
    const {d,nav}=screen(t,lang);
    const routes=Array.from(d.querySelectorAll('#rail button'),b=>b.getAttribute('aria-label'));
    assert.ok(routes.length>=12);
    for(const route of routes){
        nav(route);await settle();
        assert.ok(d.getElementById('content').childElementCount,route);
        assert.ok(d.getElementById('content').contains(d.activeElement),route);
        assert.equal(d.documentElement.lang,lang);
    }
});

test('Signed first start explicitly selects Lite; pin hold moves or removes without launching',async t=>{
    const opened=[];
    const {w,d,focus,press}=screen(t,'es',win=>{
        win.localStorage.setItem('vela.samsung.v2.1.pinnedApps',JSON.stringify(['a','b']));
        win.tizen={application:{getCurrentApplication:()=>({appInfo:{id:'self'}}),
            getAppsInfo:ok=>ok(['a','b'].map(id=>({id,show:true,name:'Player '+id}))),
            launch:(id,ok)=>{opened.push(id);ok();}}};
    });
    assert.equal(focus(),'Completa');
    press(39,13);assert.equal(focus(),'Entradas HDMI');
    assert.equal(d.querySelector('nav [aria-label="TV en directo"]'),null);
    press(37,40,40,40,40,40);
    assert.equal(focus(),'Player a');
    const hold=async()=>{
        d.activeElement.dispatchEvent(new w.KeyboardEvent('keydown',{keyCode:13,bubbles:true,cancelable:true}));
        await new Promise(resolve=>setTimeout(resolve,705));
        d.activeElement.dispatchEvent(new w.KeyboardEvent('keyup',{keyCode:13,bubbles:true,cancelable:true}));
    };
    await hold();press(40,13);
    const pins=()=>Array.from(w.VelaDevice.pins(),x=>x.title);
    assert.deepEqual(pins(),['Player b','Player a']);
    assert.equal(focus(),'Player a');
    assert.deepEqual(opened,[]);
    await hold();press(39);
    assert.equal(focus(),'Quitar de la barra');
    press(13);assert.deepEqual(pins(),['Player b']);
    press(40,40,13);
    assert.deepEqual(opened,['b']);
});
test('Hold on Continue watching requests a second OK before sending state to the server',async t=>{
    const {w,d,focus,press,nav}=screen(t);
    let opens=0,marks=0;
    w.VelaLibrary.home=()=>[{id:'test-resume',title:'Resume',items:[{
        title:'Film',open(){opens++;},async markWatched(){marks++;return true;}
    }]}];
    nav('Inicio');press(40);
    d.activeElement.dispatchEvent(new w.KeyboardEvent('keydown',{keyCode:13,bubbles:true,cancelable:true}));
    await new Promise(resolve=>setTimeout(resolve,690));
    d.activeElement.dispatchEvent(new w.KeyboardEvent('keyup',{keyCode:13,bubbles:true,cancelable:true}));
    assert.equal(focus(),'Marcar como visto');
    assert.equal(marks,0);assert.equal(opens,0);
    press(13);await settle();assert.equal(marks,1);assert.equal(opens,0);
    press(13);assert.equal(opens,1);
});
test('Keyboard and history restore the same poster after returning from a section',t=>{
    const {w,nav,focus,press}=screen(t);
    w.VelaLibrary.home=()=>[{id:'f',title:'Movies',items:['One','Two'].map(title=>({title,open:()=>nav('Aplicaciones')}))}];
    nav('Inicio');press(40,39);
    assert.equal(focus(),'Two');
    press(13,10009);assert.equal(focus(),'Two');
});
test('An idle preview cannot trap the focus in a hidden settings panel',t=>{
    const {d,nav,press}=screen(t);
    nav('Ajustes');press(40,13,40,40,40,40,40,13);
    assert.equal(d.getElementById('rest').hidden,false);
    press(39);assert.equal(d.getElementById('rest').hidden,true);
    assert.ok(d.getElementById('content').contains(d.activeElement));
});

test('resume hero and next episode share the remote with the next poster shelf',async t=>{
    const {nav,press,d,w}=screen(t);const opened=[];
    const row=(title,extra={})=>({title,open:()=>opened.push(title),...extra});
    w.VelaLibrary.home=()=>[
        {id:'test-resume',section:'resume',title:'Resume',items:[
            row('One',{service:'Plex',progress:.4,secondsLeft:7500}),
            row('Two',{service:'Jellyfin',nextEpisode:true})]},
        {id:'test-latest',title:'Latest',items:[row('New')]}
    ];
    nav('Inicio');
    const hero=()=>d.querySelector('.hero h1').textContent;
    assert.equal(hero(),'One');
    assert.match(d.querySelector('.resumeProgress').textContent,/2 h 5 min/);
    assert.equal(d.querySelectorAll('.upNext').length,1);
    press(39,13);assert.equal(hero(),'Two');
    assert.match(d.querySelector('.resumeProgress').textContent,/Siguiente episodio/);
    press(40,13);assert.equal(hero(),'New');
    assert.equal(d.querySelector('.resumeProgress'),null);
    press(38,13);assert.equal(hero(),'Two');
    assert.deepEqual(opened,['Two','New','Two']);
});

test('long app rails keep Settings reachable and never focus a hidden pin',t=>{
    const ids=Array.from({length:12},(_,i)=>'p'+i);
    const {d,press,focus}=screen(t,'es',win=>{
        win.localStorage.setItem('vela.samsung.v2.1.lite','false');
        win.localStorage.setItem('vela.samsung.v2.1.pinnedApps',JSON.stringify(ids));
        win.tizen={application:{getCurrentApplication:()=>({appInfo:{id:'self'}}),
            getAppsInfo:ok=>ok(ids.map(id=>({id,show:true,name:'Player '+id})))}};
    });
    press(37);
    for(let i=0;i<10;i++)press(40);
    for(const id of ids){
        assert.equal(focus(),'Player '+id);
        assert.equal(d.activeElement.hidden,false);
        assert.equal(d.querySelectorAll('nav button:not([hidden])').length,15);
        press(40);
    }
    assert.equal(focus(),'Ajustes');
    press(40);assert.equal(focus(),'Perfil 1');
    press(38,38);assert.equal(focus(),'Player p11');
    press(10009);assert.equal(d.querySelector('nav [aria-label="Player p0"]').hidden,false);
});
test('opt-in is only on installed profiles, then erase and return to session-only',async t=>{
    const {IDBFactory}=require('fake-indexeddb');
    const {nav,d,w}=screen(t,'es',win=>{
        win.localStorage.setItem('vela.samsung.v2.1.lite','false');
        win.indexedDB=new IDBFactory();
        Object.defineProperty(win,'crypto',{value:require('node:crypto').webcrypto});
        win.tizen={application:{getCurrentApplication:()=>({appInfo:{id:'self'}}),getAppsInfo:ok=>ok([])}};
    });
    const row=label=>Array.from(d.querySelectorAll('.settings .row')).find(b=>b.textContent.includes(label));
    nav('Ajustes');row('Fuentes y cuentas').click();
    assert.match(row('Recordar conexiones').textContent,/No/);
    for(const mode of ['Sí','No']){
        row('Recordar conexiones').click();
        d.querySelector('#dialog button').click();
        for(let n=0;n<100&&!row('Recordar conexiones').textContent.includes(mode);n++)await new Promise(r=>setTimeout(r,10));
        assert.ok(row('Recordar conexiones').textContent.includes(mode));
        assert.equal(w.localStorage.getItem('vela.samsung.v2.1.remember'),mode==='Sí'?'true':'false');
    }
    nav('Perfil 1');
    const guest=row('Invitado');guest.click();
    nav('Ajustes');row('Fuentes y cuentas').click();
    assert.equal(row('Recordar conexiones'),undefined);
});
// Android-style Home, remote-only editing and progressive search.
async function holdOk(f){
    const send=type=>f.d.activeElement.dispatchEvent(new f.w.KeyboardEvent(type,{keyCode:13,bubbles:true,cancelable:true}));
    send('keydown');await new Promise(r=>setTimeout(r,710));send('keyup');
}
test('Search recycles the six-poster page, respects focus, and restores a later result',async t=>{
    const {w,d,nav,press,focus}=screen(t);
    const matches=Array.from({length:14},(_,i)=>({id:'m'+i,title:'Nebula '+i,section:'movies',
        image:'media/p1.jpg',progress:i===0 ? 0.34 : 0,open:()=>nav('Aplicaciones')}));
    w.VelaLibrary.search=()=>matches;
    nav('Buscar');
    const field=d.activeElement;
    field.value='Nebula';field.dispatchEvent(new w.Event('input'));press(13);await settle();
    assert.equal(d.querySelectorAll('.posterResult img').length,6);
    assert.equal(d.querySelector('.searchProgress i').style.width,'34%');
    const first=d.activeElement;
    press(39,39,39,39,39,39);
    assert.match(focus(),/^Nebula 6 /);
    assert.ok(!first.isConnected);
    press(37);assert.match(focus(),/^Nebula 5 /);
    press(40,40);assert.match(focus(),/^Nebula 13 /);
    assert.equal(d.querySelectorAll('.result').length,2);
    press(13,10009);await settle();
    assert.match(focus(),/^Nebula 13 /);
    press(40);assert.equal(d.activeElement.className,'searchBack');
    press(38);assert.match(focus(),/^Nebula 13 /);
    assert.ok(!JSON.stringify(w.localStorage).includes('Nebula'));
});
test('Search matches connected HDMI aliases and port numbers locally in Lite',async t=>{
    const {w,d,nav,press,focus}=screen(t,'es',w=>w.localStorage.setItem('vela.samsung.v2.1.lite','true'));
    let opened=0,lookups=0;
    w.VelaDevice.home=()=>[{id:'hdmi-2',port:2,title:'Salón',open:()=>opened++}];
    w.VelaLibrary.search=()=>{lookups++;return [];};
    nav('Buscar');
    assert.equal(d.querySelectorAll('.searchTab').length,3);
    const field=d.activeElement;
    for(const query of ['HDMI2','salon']){
        field.value=query;field.dispatchEvent(new w.Event('input'));
        press(13);await settle();
        assert.match(focus(),/^Salón /);press(13,38,38);
    }
    assert.equal(opened,2);assert.equal(lookups,0);
});
test('Search keeps the selected logo when a poster arrives and supports missing artwork',async t=>{
    const {w,d,nav,press}=screen(t);
    let resolve;
    w.VelaLibrary.search=()=>new Promise(r=>{resolve=r;});
    w.VelaLive.search=()=>[{title:'Spot TV',image:'https://example.invalid/logo.png'}];
    nav('Buscar');const field=d.activeElement;
    field.value='Spot';field.dispatchEvent(new w.Event('input'));press(13);await settle();
    const card=d.activeElement;
    assert.ok(card.matches('.iconResult'));
    resolve([{title:'Spot',section:'series',image:'http://example.invalid/insecure.jpg'}]);await settle();
    assert.equal(d.activeElement,card);
    assert.equal(d.querySelector('.posterResult img'),null);
    assert.equal(d.querySelector('.posterResult .searchInitials').dataset.letters,'SP');
});
test('Search suggestions only use cached library cards and preserve the profile filters',t=>{
    const {w,d,nav}=screen(t,'es',w=>w.localStorage.setItem('vela.samsung.v2.1.resumePlex','false'));
    let requests=0;
    w.VelaLibrary.search=()=>{requests++;return [];};
    w.VelaLibrary.home=preview=>{
        assert.equal(preview,true);
        const item={id:1,title:'Cached episode',service:'Jellyfin',section:'series'};
        return [{section:'resume',items:[{...item,id:2,title:'Hidden title',service:'Plex'},item]},
            {section:'series',items:[item]}];
    };
    nav('Buscar');
    const cards=Array.from(d.querySelectorAll('.searchName'),el=>el.textContent);
    assert.deepEqual(cards.filter(x=>x==='Cached episode'),['Cached episode']);
    assert.ok(!cards.includes('Hidden title'));
    assert.equal(requests,0);
});
function injectLibrary(f){
    const opened=[],list=['P1','P2'],row=(id,service)=>({id,title:id,service,open:()=>opened.push(id)});
    f.w.VelaLibrary.home=()=>[
        {id:'plex-resume',title:'Plex',section:'resume',items:list.map(id=>row(id,'Plex'))},
        {id:'jellyfin-resume',title:'Jellyfin',section:'resume',items:[row('J1','Jellyfin')]},
        {id:'plex-latest',title:'New',items:[row('One','Plex'),row('Two','Plex')]}
    ];
    f.nav('Inicio');return {opened,list};
}
test('Home interleaves services, follows the title across updates and remembers the selection',t=>{
    const f=screen(t),{d,press}=f,{list,opened}=injectLibrary(f);
    assert.equal(d.querySelector('#heading').textContent,'Seguir viendo');
    press(39,13,39,13);assert.deepEqual(opened,['J1','P2']);
    list.unshift('P0');press(40,38);
    assert.equal(d.querySelector('.hero h1').textContent,'P2');
    press(40,39);
    assert.equal(f.focus(),'Two');
});
test('holding Home opens a draft, move can be undone and only Save persists order',async t=>{
    const f=screen(t),{w,d,focus,press}=f;injectLibrary(f);
    press(37);await holdOk(f);
    const order=()=>Array.from(d.querySelectorAll('.editRow'),b=>b.getAttribute('aria-label'));
    assert.equal(focus(),'Seguir viendo');
    const before=order();
    await holdOk(f);press(40);
    assert.deepEqual(order().slice(0,2),['New','Seguir viendo']);
    press(10009);assert.deepEqual(order(),before);
    press(39,40,40,40,13,40,13);
    assert.equal(order()[0],'New');
    assert.equal(w.localStorage.getItem('vela.samsung.v2.1.shelves'),null);
    press(40,40);assert.equal(focus(),'Guardar cambios');
    press(13);
    assert.equal(d.querySelector('.hero h1').textContent,'One');
    const layout=JSON.parse(w.localStorage.getItem('vela.samsung.v2.1.shelves'));
    assert.equal(layout['plex-latest'].order,0);
    assert.doesNotMatch(JSON.stringify(layout),/P1|P2|J1/);
});
test('cancel discards a hidden row and source changes, saving can split services',t=>{
    const f=screen(t),{w,d,press,focus}=f;injectLibrary(f);
    press(10133,39,13);
    assert.ok(d.querySelector('.editRow').textContent.includes('Oculta'));
    press(37,38,39,40,40,13);
    assert.equal(focus(),'Unir «Seguir viendo»');
    d.querySelector('.editFoot button:last-of-type').click();
    assert.equal(w.localStorage.getItem('vela.samsung.v2.1.mergeResume'),null);
    assert.equal(w.localStorage.getItem('vela.samsung.v2.1.shelves'),null);
    press(10133,38,39,40,40,13);
    d.querySelector('.editFoot button').click();
    assert.equal(w.localStorage.getItem('vela.samsung.v2.1.mergeResume'),'false');
    assert.equal(d.querySelector('#heading').textContent,'Plex');
    assert.equal(d.querySelector('.shelf h2').textContent,'Jellyfin');
});
test('empty Lite editor remains usable, excludes Full services and opens from HDMI',async t=>{
    const f=screen(t,'es',w=>w.localStorage.setItem('vela.samsung.v2.1.lite','true'));
    const {press,d,focus}=f;
    press(37,40,40);assert.equal(focus(),'Entradas HDMI');
    await holdOk(f);
    assert.equal(focus(),'Organizar filas');
    press(39,40);
    assert.deepEqual(Array.from(d.querySelectorAll('.editRow'),b=>b.getAttribute('aria-label')),['Entradas en Inicio','Aplicaciones ancladas']);
    press(10009);assert.equal(d.querySelector('.editHome'),null);
});
test('deferred library response cannot take focus away from a fast channel, channel filters and Back persist',async t=>{
    const {d,w,nav,press,focus}=screen(t);let finish;
    w.VelaLibrary.search=()=>new Promise(r=>{finish=r;});
    w.VelaLive.search=()=>[{id:'abc',title:'Target HD',subtitle:'Now',open:()=>nav('Aplicaciones')}];
    nav('Buscar');const field=d.activeElement;field.value='Target';field.dispatchEvent(new w.Event('input'));
    press(13);await settle();assert.ok(focus().startsWith('Target HD'));
    finish([{id:'def',title:'Target',section:'movies'}]);await settle();
    assert.ok(focus().startsWith('Target HD'));assert.equal(d.querySelectorAll('.result').length,2);
    press(38,39,39,39,40);assert.ok(focus().startsWith('Target HD'));assert.equal(d.querySelectorAll('.result').length,1);
    press(13,10009);await settle();
    assert.ok(focus().startsWith('Target HD'));assert.equal(d.querySelector('.searchLine input').value,'Target');
});
test('two searches resolve out of order without stale items or duplicate requests',async t=>{
    const {d,w,nav,press}=screen(t),jobs=[];
    w.VelaLibrary.search=term=>new Promise(r=>jobs.push({term,r}));
    nav('Buscar');const field=d.activeElement;
    for(const text of ['Echo','Echoes']){
        field.value=text;field.dispatchEvent(new w.Event('input'));press(13);await settle();
    }
    assert.equal(jobs.length,2);
    for(const {term,r} of jobs.reverse()){r([{title:term,section:'series'}]);await settle();}
    assert.equal(d.querySelectorAll('.result').length,1);
    assert.ok(d.activeElement.textContent.startsWith('Echoes'));
});
test('Home plays directly, falls back to details and cancels pending starts on rail navigation',async t=>{
    const {d,nav,press,w}=screen(t);
    let resolve,details=0,plays=0,cancels=0;
    w.VelaLibrary.home=()=>[{id:'r',section:'resume',items:[{id:1,title:'Film',service:'Plex',
        secondsLeft:34,play:()=>{plays++;return new Promise(r=>{resolve=r;});},open:()=>details++}]}];
    w.VelaLibrary.cancelQuickPlay=()=>{if(resolve)cancels++;};
    nav('Inicio');assert.match(d.querySelector('.resumeProgress').textContent,/34 s/);
    press(13,13);assert.equal(plays,1);
    resolve(false);await settle();assert.equal(details,1);
    press(13,37);resolve(false);await settle();assert.ok(cancels>0);assert.equal(details,1);
});
test('TV preferences set the initial view independently of connected services',t=>{
    const {nav,d,w}=screen(t);
    const row=label=>Array.from(d.querySelectorAll('.settings .row')).find(b=>b.querySelector('strong').textContent===label);
    nav('Ajustes');row('Fuentes y cuentas').click();row('TV en directo').click();
    d.querySelectorAll('.viewChoice')[1].click();row('Ahora en TV').click();row('Esta noche').click();
    for(const [key,value] of [['liveView','list'],['liveNow',true],['liveTonight',true]])
        assert.equal(JSON.parse(w.localStorage.getItem('vela.samsung.v2.1.'+key)),value);
});
test('live Home cards identify station and show even when a logo is missing',t=>{
    const f=screen(t),{nav,d,press,w}=f;
    const opened=[];
    const channel={id:'demo1',title:'Channel',subtitle:'The Programme',secondsLeft:4080,progress:.25,open:()=>opened.push(1)};
    w.VelaLive.home=()=>[{id:'live-favorites',title:'Live',section:'live',compact:true,items:[channel]}];
    nav('Inicio');
    const card=d.querySelector('.card.onAir');
    assert.equal(card.querySelector('strong').textContent,'Channel');
    assert.match(card.textContent,/The Programme/);
    assert.equal(card.querySelector('.timeLeft').textContent,'1 h 8 min');
    assert.equal(card.querySelector('i').style.width,'25%');
    press(40,13);assert.deepEqual(opened,[1]);
});
test('weather has a compact symbol, value and place, with no repeated lookup on navigation',async t=>{
    const {w,d,nav}=screen(t);const prefix='vela.samsung.v2.1.';
    let count=0;
    w.fetch=async()=>({ok:true,json:async()=>++count===1?
        {results:[{name:'Example',latitude:0,longitude:0}]}:{current:{temperature_2m:14.4,weather_code:3,is_day:1}}});
    w.localStorage.setItem(prefix+'city','"Example"');
    nav('Inicio');await settle();
    assert.ok(d.querySelector('#meteo svg'));
    assert.equal(d.querySelector('#meteo strong').textContent.trim(),'14 °C');
    assert.equal(d.querySelector('#meteo small').textContent,'Example');
    nav('Ajustes');await settle();assert.equal(count,2);
    w.localStorage.removeItem(prefix+'city');nav('Inicio');assert.equal(d.querySelector('#meteo').textContent,'');
});
test('one HDMI on Lite Home opens the right input page without asking for the port again',t=>{
    const f=screen(t,'es',w=>w.localStorage.setItem('vela.samsung.v2.1.lite','true'));
    const {nav,w,press,d}=f;let open=0;
    w.VelaDevice.home=()=>[{port:2,title:'Game',subtitle:'HDMI 2',open:()=>open++}];
    nav('Inicio');assert.equal(d.querySelector('.hero').dataset.hdmi,'2');
    assert.equal(d.querySelector('.hero h1').textContent,'Game');assert.equal(open,0);
    press(13);assert.equal(open,1);
});
test('sample progress is local, with seconds remaining and no network needed',t=>{
    const {d,press,opened}=screen(t,'es',w=>w.localStorage.setItem('vela.samsung.v2.1.clip','15'));
    assert.equal(d.querySelector('.resumeProgress strong').textContent,'25 s');
    press(13);assert.deepEqual(opened,['media/demo.mp4']);
});

// Android parity · local, simulated TV and remote controls
test('a single Continue watching shelf can resume without a second row and has no dead Down target', t=>{
    const f=screen(t,'es',w=>w.localStorage.setItem('vela.samsung.v2.1.samples','false'));
    const {w,d,nav,press}=f;
    let played=0;
    w.VelaLibrary.home=()=>[{id:'r',section:'resume',title:'Resume',items:[{
        id:'a',title:'One',subtitle:'Plex',play:()=>{played++;},open:()=>assert.fail('wrong action')
    }]}];
    nav('Inicio');press(40,13);
    assert.ok(d.activeElement.textContent.includes('Continuar'));
    assert.equal(played,1);
});
test('Home keeps a different poster per row and puts its synopsis above the original artwork',t=>{
    const f=screen(t),{w,d,nav,press,focus}=f;
    const items=prefix=>Array.from({length:10},(_,i)=>({id:prefix+i,title:prefix+i,description:'Summary '+i,open(){}}));
    const a=items('Film'),b=items('Series');
    w.VelaLibrary.home=()=>[{id:'first',title:'F',items:a},{id:'second',title:'S',items:b}];
    nav('Inicio');press(40,...Array(8).fill(39));
    assert.equal(focus(),'Film8');
    assert.equal(d.querySelector('.heroIntro').textContent,'Summary 8');
    assert.ok(d.querySelector('.hero .actions').hidden);
    assert.ok(d.activeElement.querySelector('.posterAction'));
    press(40,39,39,38);assert.equal(focus(),'Film8');
    press(40);assert.equal(focus(),'Series2');
    press(10009);assert.equal(d.querySelector('.hero .actions').hidden,false);
    a.unshift({id:'extra',title:'Extra',open(){}});
    press(40);assert.equal(focus(),'Film8');
    assert.ok(d.querySelectorAll('.shelf .card').length<=7);
});
test('the expanded rail reuses a local image, skips remote images and restores the active title',async t=>{
    const f=screen(t),{w,d,press,focus}=f;
    const data=[{title:'Drama',section:'series',description:'D',image:'https://remote.invalid/photo.jpg',progress:.5,secondsLeft:120}];
    let fetches=0;
    w.fetch=async()=>{fetches++;throw Error('preview request');};
    w.VelaLibrary.home=()=>[{section:'resume',items:[{title:'Pending',section:'series',progress:.7}]},
        {section:'series',items:data}];
    press(40,37,40,40,40);
    await new Promise(resolve=>setTimeout(resolve,260));
    assert.equal(focus(),'Series');
    assert.match(d.querySelector('.railStory').textContent,/Drama/);
    assert.doesNotMatch(d.querySelector('.railStory').textContent,/Pending/);
    assert.equal(d.querySelector('.storyProgress'),null);
    assert.equal(d.querySelector('.railStory img'),null);
    assert.equal(fetches,0);
    data[0]={title:'Film',section:'movies',image:'media/p2.jpg'};
    press(38);await new Promise(resolve=>setTimeout(resolve,260));
    assert.equal(focus(),'Películas');
    assert.equal(d.querySelector('.railStory img').getAttribute('src'),'media/p2.jpg');
    assert.equal(fetches,0);
    press(10009);assert.equal(focus(),'Sintel');
    assert.equal(d.querySelector('#peek').childElementCount,0);
});
test('Settings previews groups without changing values, Right and OK keep the same TV view',t=>{
    const f=screen(t),{w,d,press,nav}=f,prefix='vela.samsung.v2.1.';
    nav('Ajustes');press(40,40);
    assert.equal(d.activeElement.textContent,'Fuentes y cuentas');
    assert.equal(w.localStorage.getItem(prefix+'liveView'),null);
    press(39,13,39,13);
    assert.equal(w.localStorage.getItem(prefix+'liveView'),'"list"');
    assert.equal(d.activeElement.getAttribute('aria-pressed'),'true');
    press(40,38);assert.match(d.activeElement.textContent,/Lista/);
    press(37);assert.equal(w.localStorage.getItem(prefix+'liveView'),'"guide"');
    press(10009,10009);assert.equal(d.activeElement.textContent,'Fuentes y cuentas');
    press(38,38,39,40,40,40,39);
    assert.equal(w.localStorage.getItem(prefix+'artTone'),'"clear"');
    assert.equal(d.querySelector('#tv').classList.contains('clearArt'),true);
});
test('a per-profile shortcut is actionable only from Home, Back returns to the hero, Lite skips libraries',t=>{
    const {d,press,nav,focus}=screen(t,'es',w=>w.localStorage.setItem('vela.samsung.v2.1.shortcut','"now"'));
    press(38);assert.equal(d.activeElement.id,'shortcut');
    press(10009);assert.match(focus(),/Reproducir prueba/);
    press(38,13);assert.ok(d.querySelector('.vl-event'));
    assert.ok(d.getElementById('shortcut').hidden);
    nav('Inicio');press(38,40);assert.match(focus(),/Reproducir prueba/);
    const lite=screen(t,'es',w=>{
        w.localStorage.setItem('vela.samsung.v2.1.lite','true');
        w.localStorage.setItem('vela.samsung.v2.1.shortcut','"series"');
    });
    assert.ok(lite.d.getElementById('shortcut').hidden);
    lite.press(38);assert.equal(lite.focus(),'Entradas HDMI');
});
test('upcoming widget returns to the scheduled programme without tuning or persisting titles',t=>{
    const f=screen(t),{w,d,nav,press,opened}=f;
    nav('TV en directo');press(39,39,13);
    assert.equal(d.activeElement.dataset.live,'remind');
    press(13);nav('Inicio');
    const upcoming=d.getElementById('upcoming');
    assert.equal(upcoming.hidden,false);
    assert.equal(upcoming.querySelector('strong').textContent,'Spring');
    press(38);assert.equal(d.activeElement,upcoming);
    press(13);assert.equal(d.activeElement.dataset.live,'row:0');
    assert.match(d.activeElement.getAttribute('aria-label'),/Spring/);
    assert.equal(opened.length,0);
    press(13,13);nav('Inicio');
    assert.equal(upcoming.hidden,true);
    assert.doesNotMatch(JSON.stringify(w.localStorage),/Spring/);
});
test('the forecast reuses the current observation, limits days and returns to the widget',async t=>{
    const {w,d,nav,press}=screen(t);
    let count=0;
    w.fetch=async()=>({ok:true,json:async()=>++count===1?
        {results:[{name:'Example',latitude:1,longitude:1}]}:
        {current:{temperature_2m:17.2,weather_code:2,is_day:1},daily:{time:['2026-03-10','2026-03-11','2026-03-12','2026-03-13'],
            temperature_2m_min:[6,5,4,0],temperature_2m_max:[22,16,19,17],weather_code:[1,60,90,90]}}});
    w.localStorage.setItem('vela.samsung.v2.1.city','"Example"');
    nav('Inicio');await settle();press(38);
    assert.equal(d.activeElement.id,'meteo');
    press(13);assert.equal(d.querySelectorAll('.forecastStrip .day').length,3);
    press(10009);assert.equal(d.activeElement.id,'meteo');
    press(40);assert.match(d.activeElement.textContent,/Reproducir prueba/);
    assert.equal(count,2);
});

test('the media key starts the selected Home film, leaves OK for details and cancels stale fallback',async t=>{
    const f=screen(t),{w,nav,press}=f;
    const opened=[],played=[];let finish;
    w.VelaLibrary.home=()=>[{id:'added',title:'New',items:['A','B'].map(title=>({
        title,open:()=>opened.push(title),playFromHome:()=>{played.push(title);return new Promise(s=>{finish=s;});}
    }))}];
    nav('Inicio');press(40,39,32,32,37);finish(false);await settle();
    assert.deepEqual(played,['B']);assert.deepEqual(opened,[]);
    press(13);assert.deepEqual(opened,['A']);
    press(39,32);finish(false);await settle();assert.deepEqual(opened,['A','B']);
});

test('screensaver shares weather and minute tick, rotates local images and releases them on suspend',async t=>{
    let tick,now=Date.UTC(2026,1,1,12),requests=0;
    const {w,d,nav,press}=screen(t,'es',w=>{
        const Clock=w.Date,timeout=w.setTimeout;
        w.Date=class extends Clock {
            constructor(...args){super(...(args.length?args:[now]));}
            static now(){return now;}
        };
        w.setTimeout=(cb,ms,...args)=>{
            if(cb.name==='updateClock'){tick=cb;return;}
            return timeout(cb,ms,...args);
        };
        w.localStorage.setItem('vela.samsung.v2.1.city','"Example"');
        w.fetch=async()=>({ok:true,json:async()=>++requests===1?
            {results:[{name:'Example',latitude:0,longitude:0}]}:{current:{temperature_2m:14.4,weather_code:3,is_day:1}}});
    });
    nav('Ajustes');press(40,13,40,40,40,40,40,13);
    const rest=d.querySelector('#rest');
    assert.equal(rest.querySelector('img').getAttribute('src'),'media/sintel.jpg');
    await settle();
    assert.equal(rest.querySelector('small').textContent,'Example');
    assert.ok(rest.querySelector('svg'));
    assert.equal(rest.querySelector('strong').textContent.trim(),'14 °C');
    const prior=rest.querySelector('time').textContent;
    now+=60000;tick();
    assert.notEqual(rest.querySelector('time').textContent,prior);
    assert.equal(rest.querySelector('time').textContent,d.querySelector('#clock').textContent);
    assert.equal(rest.querySelectorAll('img').length,1);
    assert.match(rest.querySelector('img').getAttribute('src'),/^media\/p\d\.jpg$/);
    assert.equal(requests,2);
    const hide=new w.Event('pagehide');hide.persisted=true;w.dispatchEvent(hide);
    assert.equal(rest.childElementCount,0);
    w.dispatchEvent(new w.Event('pageshow'));
    assert.equal(rest.querySelectorAll('img').length,1);
    for(const repeat of [false,true,true]){
        d.activeElement.dispatchEvent(new w.KeyboardEvent('keydown',{keyCode:13,repeat,bubbles:true,cancelable:true}));
    }
    d.activeElement.dispatchEvent(new w.KeyboardEvent('keyup',{keyCode:13,bubbles:true,cancelable:true}));
    assert.ok(rest.hidden);assert.equal(rest.childElementCount,0);
    assert.equal(d.querySelector('#shell').hidden,false);
});

test('dark rest mode needs no artwork, private mode accepts cached images only and respects Lite',t=>{
    const {w,d,nav,press}=screen(t);
    const rest=d.querySelector('#rest'),prefix='vela.samsung.v2.1.';
    nav('Ajustes');press(40,13,40,40,40,40,40);
    let reads=0;
    w.VelaLibrary.home=preview=>{
        assert.equal(preview,true);reads++;
        return [{items:[{image:'https://example.invalid/ignore.jpg'},{image:'blob:cached'}]}];
    };
    w.localStorage.setItem(prefix+'restStyle','"dark"');
    press(13);assert.ok(rest.querySelector('time'));assert.equal(rest.querySelector('img'),null);
    assert.equal(reads,0);
    press(10009);
    w.localStorage.setItem(prefix+'restStyle','"library"');
    press(13);assert.equal(rest.querySelector('img').getAttribute('src'),'blob:cached');
    rest.querySelector('img').dispatchEvent(new w.Event('error'));
    assert.equal(rest.querySelector('img'),null);
    assert.ok(rest.querySelector('time'));
    press(10009);
    w.localStorage.setItem(prefix+'lite','true');
    press(13);assert.equal(rest.querySelector('img'),null);assert.equal(reads,1);
});

test('guest screensaver never accesses an active household library',t=>{
    const {w,d,nav,press}=screen(t,'es',w=>{
        w.localStorage.setItem('vela.samsung.v2.active','"guest"');
        w.localStorage.setItem('vela.samsung.v2.guest.restStyle','"library"');
    });
    nav('Ajustes');press(40,13,40,40,40,40,40);
    w.VelaLibrary.home=()=>{throw Error('guest tried to read household artwork');};
    press(13);
    assert.ok(d.querySelector('#rest time'));assert.equal(d.querySelector('#rest img'),null);
});

test('sidebar editor previews only known routes and saves movement and visibility per profile',t=>{
    const {w,d,press,nav,focus}=screen(t),key='vela.samsung.v2.1.railFull';
    const labels=()=>Array.from(d.querySelectorAll('#rail button'),b=>b.getAttribute('aria-label'));
    nav('Ajustes');press(39,40,40,40,40,13);
    assert.equal(focus(),'TV en directo');
    press(39,13,40,13);
    assert.equal(focus(),'TV en directo');
    assert.equal(d.querySelectorAll('.editRows strong')[0].textContent,'Películas');
    press(38,39,40,13); // Hide Movies in the draft.
    assert.equal(d.querySelectorAll('.editRail svg').length,10);
    assert.equal(w.localStorage.getItem(key),null);
    assert.ok(labels().includes('Películas'));
    press(40,13);
    assert.equal(d.querySelector('.editHome'),null);
    assert.ok(!labels().includes('Películas'));
    const layout=JSON.parse(w.localStorage.getItem(key));
    assert.equal(layout.live.order,1);assert.equal(layout.movies.hidden,true);
    assert.equal(w.localStorage.getItem('vela.samsung.v2.2.railFull'),null);
    press(13,38,13); // Reset and cancel.
    assert.equal(d.querySelectorAll('.editRail svg').length,11);
    press(10009);
    assert.deepEqual(JSON.parse(w.localStorage.getItem(key)),layout);
    press(13,38,13,39,40,40,13);
    assert.ok(labels().includes('Películas'));
});
test('Lite navigation ignores Full customizations and keeps profile, home, apps and settings accessible',t=>{
    const {d,nav,press,focus}=screen(t,'es',w=>{
        const set=(k,v)=>w.localStorage.setItem('vela.samsung.v2.1.'+k,JSON.stringify(v));
        set('lite',true);set('railFull',{inputs:{hidden:true}});
        set('railLite',{apps:{hidden:true},antenna:{hidden:true},live:{order:0},unknown:{order:-1}});
    });
    const labels=Array.from(d.querySelectorAll('#rail button'),b=>b.getAttribute('aria-label'));
    assert.deepEqual(labels,['Perfil 1','Inicio','Entradas HDMI','Aplicaciones','Buscar','Ajustes']);
    nav('Ajustes');press(39,40,40,40,40,13,40,40,39);
    assert.equal(d.querySelectorAll('.editTool').length,1);
    assert.match(focus(),/Mover/);
    press(13,38,10009);
    assert.equal(focus(),'Aplicaciones');
    press(10009);
    assert.match(focus(),/Barra lateral/);
});
test('HDMI and screensaver styles use independent settings and Back restores the source option',t=>{
    const {w,d,press,nav,focus}=screen(t),prop=k=>w.localStorage.getItem('vela.samsung.v2.1.'+k);
    nav('Ajustes');press(39,40,40,40,40,40,39);
    assert.equal(prop('hdmiStyle'),'"monitor"');
    press(13);assert.equal(prop('hdmiStyle'),'"cinema"');
    press(10009,40,39,40,40,40,40,40,40,13);
    assert.equal(prop('restStyle'),'"dark"');
    press(13);assert.equal(prop('restStyle'),'"library"');
    press(10009,40,39,40,40,40,40,40,40);
    assert.match(focus(),/Entradas HDMI/);
    press(13,10009);
    assert.match(focus(),/Entradas HDMI/);
    assert.ok(d.activeElement.classList.contains('prefRow'));
});

test('unchanged navigation reuses buttons and icons while updating the current section',t=>{
    const {d,nav,press}=screen(t);
    const original=Array.from(d.querySelectorAll('#rail button'));
    const icons=Array.from(d.querySelectorAll('#rail svg'));
    for(const section of ['Ajustes','Películas','Buscar','Inicio']){
        nav(section);
        assert.equal(d.querySelector('#rail [aria-current]').getAttribute('aria-label'),section);
        assert.equal(d.querySelectorAll('#rail [aria-current]').length,1);
        assert.ok(original.every(node=>node.isConnected));
        assert.ok(icons.every(node=>node.isConnected));
    }
    press(37);
    assert.equal(d.activeElement,original[1]);
});

for(const lite of [false,true])test('Updates on the remote in '+(lite?'Lite':'Full')+' checks GitHub, reads notes and never installs',async t=>{
    const {w,d,press,nav,focus}=screen(t,'es',win=>{
        win.localStorage.setItem('vela.samsung.v2.1.lite',JSON.stringify(lite));
    });
    let count=0;
    w.fetch=async url=>{
        count++;
        assert.ok(url.startsWith('https://api.github.com/repos/LucasLG92/vela-tv/releases?'));
        const tag_name='tizen-v0.99.0-beta.1';
        const names=['Vela-Samsung-0.99.0-beta.1.zip','Vela-Tizen-0.99.0-unsigned.wgt','SHA256SUMS'];
        const prefix='https://github.com/LucasLG92/vela-tv/releases/download/'+tag_name+'/';
        const assets=names.map(name=>({name,size:1024,state:'uploaded',browser_download_url:prefix+name}));
        return new Response(JSON.stringify([{tag_name,assets,prerelease:true,draft:false,
            published_at:'2026-01-01T10:00:00Z',body:'- Mejor selección\n- Otra mejora'}]));
    };
    nav('Ajustes');press(40,40,40,40,40,39,40,40,13);
    assert.match(focus(),/Comprobar ahora/);
    press(13);await settle();
    assert.match(focus(),/Disponible · 0.99.0-beta.1/);
    press(40,13);assert.match(focus(),/Comprobación diariaSí/);
    press(40,13);assert.match(d.querySelector('#dialog').textContent,/certificado/);
    press(10009,40,13);
    assert.match(d.querySelector('#dialog').textContent,/Mejor selección/);
    press(13);assert.match(d.querySelector('#dialog').textContent,/Otra mejora/);
    press(10009,10009);assert.match(focus(),/Actualizaciones0.99.0-beta.1/);
    assert.equal(count,1);
});
test('a late update request never takes focus after the user leaves settings',async t=>{
    const {d,w,press,nav,focus}=screen(t);
    let resolve;
    w.fetch=()=>new Promise(r=>{resolve=r;});
    nav('Ajustes');press(40,40,40,40,40,39,40,40,13,13);
    assert.match(focus(),/Buscando/);nav('Inicio');const active=d.activeElement;
    resolve(new Response('[]'));await settle();
    assert.equal(d.activeElement,active);assert.equal(d.querySelector('#dialog').hidden,true);
});

test('Samsung startup panel selects, previews and explains startup without changing Smart Hub',t=>{
    const {w,d,nav,focus,press}=screen(t),prefix='vela.samsung.v2.1.';
    nav('Ajustes');press(40,40,40,40,40,39,40,40,40,13);
    assert.match(focus(),/Al abrir VelaInicio/);
    press(39);
    assert.equal(w.localStorage.getItem(prefix+'start'),'"live"');
    press(40,39,40,13);
    assert.equal(w.localStorage.getItem(prefix+'returnStart'),'true');
    assert.equal(d.querySelector('#rail .current').getAttribute('aria-label'),'TV en directo');
    press(10009);
    assert.match(focus(),/Probar inicio/);
    press(40,13);
    assert.match(d.getElementById('dialog').textContent,/última aplicación/);
    press(10009,40,13);
    assert.match(d.getElementById('dialog').textContent,/Smart Hub/);
    press(10009,40,13);
    assert.match(d.getElementById('dialog').textContent,/Actualizar-Samsung/);
});
test('cold start restores only allowed last sections per profile and does not play media',t=>{
    const boot=(last,lite=false)=>screen(t,'es',w=>{
        for(const [k,v] of Object.entries({start:'last',lastSection:last,lite}))
            w.localStorage.setItem('vela.samsung.v2.1.'+k,JSON.stringify(v));
    });
    const f=boot('movies');
    assert.equal(f.d.querySelector('nav .current').getAttribute('aria-label'),'Películas');
    f.nav('Series');f.nav('Buscar');f.nav('Ajustes');
    assert.equal(f.w.localStorage.getItem('vela.samsung.v2.1.lastSection'),'"series"');
    assert.equal(f.w.localStorage.getItem('vela.samsung.v2.2.lastSection'),null);
    assert.equal(f.opened.length,0);
    for(const invalid of [boot('settings'),boot('live',true),boot('movies',true),boot('not-a-section')])
        assert.equal(invalid.d.querySelector('nav .current').getAttribute('aria-label'),'Inicio');
});
test('return to start requires a real suspension, preserves dialogs and never repeats on pageshow',t=>{
    const {w,d,nav,press,focus}=screen(t,'es',w=>w.localStorage.setItem('vela.samsung.v2.1.returnStart','true'));
    const visible=ok=>{
        Object.defineProperty(d,'hidden',{value:!ok,configurable:true});
        d.dispatchEvent(new w.Event('visibilitychange'));
    };
    const current=()=>d.querySelector('nav .current').getAttribute('aria-label');
    nav('Películas');
    w.dispatchEvent(new w.Event('pageshow'));
    assert.equal(current(),'Películas');
    visible(false);visible(true);
    assert.equal(current(),'Inicio');
    nav('Series');w.dispatchEvent(new w.Event('pageshow'));
    assert.equal(current(),'Series');
    nav('Ajustes');press(40,40,40,40,40,39,13);
    assert.match(focus(),/Cambiar/);
    visible(false);visible(true);
    assert.equal(current(),'Ajustes');
    assert.equal(d.getElementById('dialog').hidden,false);
    press(10009,10009,38,38,38,38,38,39,40,13);
    assert.ok(d.querySelector('.editHome'));
    visible(false);visible(true);
    assert.ok(d.querySelector('.editHome'));
});

test('rail carousel releases its only artwork job and leaves remote focus alone',async t=>{
    const {w,d,press,focus}=screen(t);
    const later=w.setTimeout.bind(w);
    let advance,released=0;
    w.setTimeout=(fn,ms,...args)=>ms===6500?(advance=fn,0):later(fn,ms,...args);
    const railArt=deliver=>{deliver('blob:fixture');return ()=>released++;};
    const items=['Film A','Film A','Film B'].map(title=>({title,section:'movies',railArt}));
    w.VelaLibrary.home=()=>[{section:'movies',items}];
    press(40,37,40,40);
    await new Promise(resolve=>setTimeout(resolve,300));
    assert.equal(d.querySelectorAll('.storyDots i').length,2);
    assert.equal(d.querySelector('#peek h2').textContent,'Film A');
    advance();
    assert.equal(focus(),'Películas');
    assert.equal(d.querySelector('#peek h2').textContent,'Film B');
    assert.equal(released,1);
    press(10009);
    assert.equal(released,2);
    assert.equal(d.querySelector('#peek').childElementCount,0);
});

test('rail renders the guide and the actual settings, HDMI and apps panels without entering',async t=>{
    const {d,press,focus}=screen(t);
    press(40,37);
    for(const [name,selector] of [['TV en directo','.vl-timeline .vl-line'],['Entradas HDMI','.dv-inputs'],
            ['Aplicaciones','.dv-apps'],['Ajustes','.preferences .prefRow']]){
        for(let n=0;n<16&&focus()!==name;n++)press(40);
        await new Promise(resolve=>setTimeout(resolve,300));
        assert.equal(focus(),name);
        assert.ok(d.querySelector('.railDestination '+selector),name);
        assert.equal(d.querySelectorAll('.railDestination').length,1);
        assert.equal(d.querySelector('#peek').hidden,true);
    }
    press(10009);
    assert.equal(d.querySelector('.railDestination'),null);
    assert.equal(focus(),'Sintel');
});
