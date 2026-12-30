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
    press(40);assert.equal(focus(),'Ajustes');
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
    const row=label=>Array.from(d.querySelectorAll('.options .row')).find(b=>b.textContent.includes(label));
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
