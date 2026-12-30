const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { JSDOM } = require('jsdom');
const code = fs.readFileSync(path.resolve(__dirname, '../web/device.js'), 'utf8');

function fixture(test, tizen, voice) {
    const dom = new JSDOM('<main id="tv"><div id="content"></div></main>', {
        runScripts:'outside-only',pretendToBeVisual:true
    });
    const w=dom.window;
    w.tizen=tizen;
    w.webapis={voiceinteraction:voice};
    w.eval(code);
    const device = w.VelaDevice, store=new Map(), actions=[];
    test.after(()=>{device.reset();w.close();});
    const ctx = {
        pane:w.document.querySelector('#content'), native:!!tizen,
        get:(k,d)=>store.has(k)?store.get(k):d, set:(k,v)=>store.set(k,v),
        t:s=>s, changed(){},rail:()=>actions.push('rail'),toast:s=>actions.push(s),
        fullscreen:b=>actions.push(b),search:s=>actions.push('search:'+s),
        playFile:(uri,name)=>actions.push([uri,name]),go:id=>actions.push(id),lite:()=>false
    };
    device.init(ctx);
    const mount=section=>{const screen=device.mount(ctx,section);screen.focus();return screen;};
    const buttons=()=>Array.from(ctx.pane.querySelectorAll('button:not([hidden])'));
    const click=label=>{
        const target=buttons().find(b=>b.textContent.includes(label));
        assert(target, label+' should be available');
        target.focus();target.click();
    };
    return {ctx,store,actions,device,mount,buttons,click,doc:w.document};
}

test('Browser fallback does not claim connected devices or intercept voice',t=>{
    const f=fixture(t);
    for(const section of ['inputs','antenna','apps','voice']){
        const screen=f.mount(section);
        assert(f.ctx.pane.contains(f.doc.activeElement));
        assert(!f.ctx.pane.textContent.includes('Conectado'));
        assert(!f.ctx.pane.textContent.includes('Ver ahora'));
        screen.key('Left');
        assert.equal(f.actions.pop(),'rail');
    }
    f.click('Buscar con teclado');
    assert.equal(f.actions.pop(),'search:');
    const inputs=f.mount('inputs');
    f.click('Explorar USB');
    assert(f.ctx.pane.contains(f.doc.activeElement));
    assert(inputs.back());
    assert(!inputs.back());
});

test('Apps respect visibility, profile, focus, icons and package availability',t=>{
    const launched=[];
    const manager={
        getCurrentApplication:()=>({appInfo:{id:'self'}}),
        getAppsInfo:ok=>ok([
            {name:'hidden',id:'h',show:false},{name:'self',id:'self',show:true},
            {name:'Música',id:'a',show:true,iconPath:'/apps/icon.png'},
            {name:'duplicate',id:'a',show:true},
            {name:'<img src=x>',id:'b',show:true,iconPath:'https://example.invalid/x.png'}
        ]),
        launch:(id,ok)=>{launched.push(id);ok();}
    };
    const f=fixture(t,{application:manager});
    assert.equal(f.device.search('musica').length,1);
    assert.equal(f.device.search('hidden').length,0);
    assert.equal(f.device.search('self').length,0);
    assert.equal(f.device.search('<img')[0].image,'');
    assert.equal(f.device.search('Mús')[0].image,'file:///apps/icon.png');
    const apps=f.mount('apps');
    assert.equal(f.doc.querySelectorAll('img').length,1);
    assert.equal(f.doc.querySelectorAll('.dv-app').length,2);
    const item=f.buttons().find(b=>b.textContent.includes('Música'));
    item.focus();
    apps.key('OK',{type:'keydown'});apps.key('OK',{type:'keyup'});
    assert.deepEqual(launched,['a']);
    apps.key('Up');
    if (!f.doc.activeElement.textContent.includes('Anclar')) apps.key('Left');
    apps.key('OK');
    assert.equal(f.device.pins()[0].title,'Música');
    assert.equal(JSON.stringify(f.store.get('pinnedApps')),'["a"]');
    f.device.pins()[0].open();assert.deepEqual(launched,['a','a']);
    f.click('Desanclar');
    assert.equal(f.device.pins().length,0);
    manager.launch=undefined;
    f.device.search('musica')[0].open();
    assert.match(f.actions.pop(),/Smart Hub/);
    f.device.reset();assert.equal(f.device.search('musica').length,0);
});

test('Delayed catalogue from a previous profile is discarded',t=>{
    let scan;
    const f=fixture(t,{application:{getAppsInfo(ok){scan=ok;}}});
    const old=scan;
    f.device.init(f.ctx);
    scan([{name:'Current',id:'live',show:true}]);
    old([{name:'Previous',id:'old',show:true}]);
    assert.equal(f.device.search('Previous').length,0);
    assert.equal(f.device.search('Current').length,1);
});

test('Pinned apps can be reordered, hidden, restored and unpinned without uninstalling',t=>{
    const f=fixture(t,{application:{getAppsInfo(ok){ok([{id:'1',name:'A'},{id:'2',name:'B'}]);}}});
    const apps=f.mount('apps');
    f.click('Anclar');
    apps.key('Right');f.click('Anclar');
    const names=()=>Array.from(f.device.pins(),a=>a.title);
    assert.deepEqual(names(),['A','B']);
    f.click('Organizar');f.click('Subir en la barra');
    assert.deepEqual(names(),['B','A']);
    assert(!f.device.movePin(2,0));
    f.click('Ocultar en Vela');
    assert.deepEqual(names(),['A']);
    assert.equal(f.device.search('B').length,0);
    f.click('Organizar');f.click('Ocultar en Vela');
    assert.equal(f.doc.querySelectorAll('.dv-app').length,0);
    f.click('Restaurar');f.click('Restaurar');
    assert.equal(f.device.search('A').length,1);
    f.click('Restaurar');
    assert.equal(f.doc.querySelectorAll('.dv-app').length,2);
    f.click('Anclar');assert(f.device.unpin(0));assert(!f.device.unpin(0));
    assert.deepEqual(names(),[]);
});

test('Twelve shortcuts keep their place through repeated moves, hiding and replacement',t=>{
    const catalogue=Array.from({length:14},(_,i)=>({id:'id'+i,name:'App '+String(i+1).padStart(2,'0')}));
    const f=fixture(t,{application:{getAppsInfo(ok){ok(catalogue);}}});
    const apps=f.mount('apps');
    const select=i=>f.doc.querySelectorAll('.dv-app')[i].focus();
    const names=()=>Array.from(f.device.pins(),a=>a.title);
    for(let i=0;i<12;i++){select(i);f.click('Anclar');}
    assert.deepEqual(names(),catalogue.slice(0,12).map(a=>a.name));
    assert.equal(f.doc.querySelectorAll('.dv-star')[11].textContent,'★ 12');
    select(12);f.click('Anclar');
    assert.match(f.actions.at(-1),/12/);
    assert.equal(names().length,12);
    select(0);f.click('Organizar');f.click('Bajar en la barra');
    assert.match(f.doc.activeElement.textContent,/Bajar/);
    for(let n=1;n<11;n++)apps.key('OK');
    assert.equal(names()[11],'App 01');
    assert.match(f.doc.activeElement.textContent,/Volver/);
    assert.match(f.doc.querySelector('.dv-copy p').textContent,/12 \/ 12/);
    f.click('Ocultar en Vela');
    assert.equal(names().length,11);
    assert.equal(f.device.search('App 01').length,0);
    select(11);f.click('Anclar');
    assert.equal(names()[11],'App 13');
    assert(f.device.movePin(11,0));
    assert.equal(names()[0],'App 13');
    assert(f.device.unpin(11));
    assert.equal(names().length,11);
});

test('Hidden, removed or duplicate IDs do not occupy visible positions',t=>{
    const f=fixture(t,{application:{getAppsInfo(ok){ok([{id:'a',name:'A'},{id:'b',name:'B'}]);}}});
    f.store.set('pinnedApps',['stale','a','a','b']);
    f.store.set('hiddenApps',['b']);
    f.mount('apps');
    assert.deepEqual(Array.from(f.device.pins(),a=>a.title),['A']);
    assert.equal(f.doc.querySelector('.dv-star').textContent,'★ 1');
});

test('Holding OK pins the app without launching it on release',async t=>{
    let launched=0;
    const f=fixture(t,{application:{
        getAppsInfo:ok=>ok([{name:'Music',id:'music',show:true}]),
        launch(){launched++;}
    }});
    const apps=f.mount('apps');
    apps.key('OK',{type:'keydown'});
    apps.key('OK',{type:'keydown',repeat:true});
    await new Promise(resolve=>setTimeout(resolve,680));
    apps.key('OK',{type:'keyup'});
    assert.equal(f.device.pins()[0].title,'Music');
    assert.equal(launched,0);
    assert(f.doc.activeElement.classList.contains('dv-app'));
});

function tvApi(events){
    const connected=[{type:'HDMI',number:2},{type:'TV',number:1}];
    return {
        systeminfo:{getPropertyValue(name,ok){assert.equal(name,'VIDEOSOURCE');ok({connected,disconnected:[{type:'HDMI',number:1}]});}},
        tvwindow:{
            show(ok,fail,rect,type,z){events.push(['show',z,rect]);ok();},
            hide(ok){events.push(['hide']);ok();},
            setSource(src,ok){events.push([src.type,src.number]);ok(src);}
        }
    };
}

test('HDMI requires confirmation, closes preview and opens tuner separately',t=>{
    const events=[], device=tvApi(events),f=fixture(t,device);
    const inputs=f.mount('inputs');
    assert.equal(events.length,0);
    assert.equal(f.doc.querySelector('h1').textContent,'HDMI 2');
    f.click('Vista previa');
    assert.equal(events[0][1],'FRONT');
    assert.deepEqual(events[1],['HDMI',2]);
    assert(inputs.back());assert.equal(events[2][0],'hide');
    f.click('HDMI 1');assert.equal(f.doc.querySelector('h1').textContent,'HDMI 1');
    assert(!f.buttons().some(b=>b.textContent==='Ver ahora'));
    const antenna=f.mount('antenna');
    f.click('Ver ahora');
    assert.deepEqual(events.at(-1),['TV',1]);
    assert.equal(events.at(-2)[1],'BEHIND');
    assert.equal(f.actions.pop(),true);
    assert(antenna.back());assert.equal(f.actions.pop(),false);
    assert.equal(events.at(-1)[0],'hide');
});

test('Home detects HDMI on demand without opening TVWindow and shares the lookup with the HDMI screen',t=>{
    const calls=[],events=[],api=tvApi(events);
    api.systeminfo.getPropertyValue=(name,ok)=>{assert.equal(name,'VIDEOSOURCE');calls.push(ok);};
    const f=fixture(t,api);
    let changes=0;f.ctx.changed=()=>changes++;
    f.store.set('inputRows',false);f.device.refreshInputs();assert.equal(calls.length,0);
    f.store.set('inputRows',true);f.store.set('hdmiAlias2','Console');
    f.ctx.lite=()=>true;
    f.device.refreshInputs();f.device.refreshInputs(true);f.mount('inputs');
    assert.equal(calls.length,1);
    calls[0]({connected:[{type:'HDMI',number:2,signal:null},{type:'TV',number:1}]});
    assert.equal(f.doc.querySelector('h1').textContent,'Console');
    const item=f.device.home()[0];
    assert.equal(item.port,2);assert.equal(item.title,'Console');
    assert.match(item.subtitle,/HDMI 2/);assert.equal(item.status,'Conectado');
    f.device.refreshInputs();f.device.refreshInputs(true);
    assert.equal(calls.length,1);assert.equal(changes,1);
    f.mount('antenna');
    assert.equal(calls.length,1);assert.equal(events.length,0);
    f.click('Actualizar');assert.equal(calls.length,2);
    calls[1]({connected:[{type:'HDMI',number:2}]});
    assert.equal(changes,1);
    assert.equal(events.length,0);
});
test('Only unique, confirmed HDMI ports reach Home and old entries cannot open after disconnection',t=>{
    const events=[],api=tvApi(events),f=fixture(t,api);
    api.systeminfo.getPropertyValue=(name,ok)=>ok({connected:[
        {type:'HDMI',number:3},{type:'HDMI',number:3},{type:'HDMI',number:1,signal:true},
        {type:'HDMI',number:2,signal:false},{type:'HDMI',number:4},
        {type:'HDMI',number:0},{type:'HDMI',number:'9'},{type:'HDMI',number:1.75},
        {type:'HDMI'},null,{type:'DVI',number:5}
    ],disconnected:[{type:'HDMI',number:4},{type:'HDMI',number:6}]});
    f.device.refreshInputs();
    const cards=f.device.home();
    assert.deepEqual(Array.from(cards,item=>item.title),['HDMI 1','HDMI 3']);
    f.mount('inputs');api.systeminfo.getPropertyValue=(name,ok,fail)=>fail();
    f.click('Actualizar');assert.equal(f.device.home().length,0);
    cards[0].open();assert.equal(f.actions.length,0);assert.equal(events.length,0);
});
test('Stale HDMI callbacks after sleep, timeout or profile switch never overwrite the new snapshot',t=>{
    const events=[],api=tvApi(events),calls=[],f=fixture(t,api);
    const w=f.doc.defaultView;let hidden=false,expire;
    Object.defineProperty(f.doc,'hidden',{get:()=>hidden});
    w.setTimeout=(fn,ms)=>{assert.equal(ms,6000);expire=fn;return ms;};
    api.systeminfo.getPropertyValue=(name,ok)=>calls.push(ok);
    const answer=(i,n)=>calls[i]({connected:[{type:'HDMI',number:n}]});
    f.device.refreshInputs();hidden=true;
    f.doc.dispatchEvent(new w.Event('visibilitychange'));
    f.device.refreshInputs();assert.equal(calls.length,1);
    hidden=false;f.doc.dispatchEvent(new w.Event('visibilitychange'));
    f.device.refreshInputs(true);answer(1,2);answer(0,1);
    assert.equal(f.device.home()[0].port,2);
    f.device.init(f.ctx);f.device.refreshInputs();
    f.device.init(f.ctx);f.device.refreshInputs();
    answer(3,3);answer(2,1);assert.equal(f.device.home()[0].port,3);
    f.mount('inputs');f.click('Actualizar');expire();answer(4,2);
    assert.equal(f.device.home().length,0);assert.equal(events.length,0);
});
test('HDMI shelf uses only detected inputs, custom labels and a user-initiated refresh',t=>{
    let queries=0;
    const events=[], device=tvApi(events), original=device.systeminfo.getPropertyValue;
    device.systeminfo.getPropertyValue=(...args)=>{queries++;original(...args);};
    const f=fixture(t,device);
    assert.equal(f.device.home().length,0);
    assert.equal(queries,0);
    f.mount('inputs');
    assert.equal(f.device.home().length,1);
    assert.equal(f.device.home()[0].title,'HDMI 2');
    f.click('Renombrar');
    f.doc.querySelector('input').value='Mi consola';
    f.click('Guardar');
    const item=f.device.home()[0];
    assert.equal(item.title,'Mi consola');
    assert.match(item.subtitle,/HDMI 2.*personalizado/);
    assert.equal(queries,1);assert.equal(events.length,0);
    item.open();assert.equal(f.actions.pop(),'inputs');
    f.click('Renombrar');f.click('Restablecer');
    assert.equal(f.device.home()[0].title,'HDMI 2');
    device.systeminfo.getPropertyValue=(name,ok)=>ok({connected:[]});
    f.click('Actualizar');assert.equal(f.device.home().length,0);
});

test('No signal and a delayed source callback release the TV window',t=>{
    const events=[], device=tvApi(events),f=fixture(t,device);
    device.tvwindow.setSource=(src,ok)=>ok({signal:false});
    f.mount('inputs');f.click('Ver ahora');
    assert.match(f.actions.pop(),/señal/);
    assert.equal(events.at(-1)[0],'hide');
    let ready;
    device.tvwindow.show=cb=>{ready=cb;};
    f.click('Ver ahora');
    f.device.unmount();ready();
    assert.equal(f.actions.includes(true),false);
    assert.equal(events.at(-1)[0],'hide');
});

test('Voice commands are opt-in, limited to four fixed titles, released on exit',t=>{
    let cb, listens=0;
    const f=fixture(t,{},{
        setCallback(c){cb=c;},listen(){listens++;},
        buildVoiceInteractionContentContextResponse(items){return JSON.stringify(items);}
    });
    f.mount('voice');
    assert.equal(listens,0);
    f.click('Activar comandos');
    assert.equal(listens,1);
    assert.equal(cb.onupdatestate(),'List');
    assert.equal(JSON.parse(cb.onrequestcontentcontext()).length,4);
    assert(cb.ontitleselection('Buscar'));assert.equal(f.actions.pop(),'search:');
    assert(cb.onselection(3));assert.equal(f.actions.pop(),'apps');
    assert.equal(cb.ontitleselection('Unknown'),false);
    const old=cb;f.device.unmount();
    assert.equal(old.ontitleselection('Buscar'),false);
    assert.equal(cb.onupdatestate(),'None');
});

test('USB is opened only on demand and lists only mounted removable volumes and video',t=>{
    const calls=[];
    const f=fixture(t,{filesystem:{
        listStorages(ok){calls.push('list');ok([{label:'removable_sda1',type:'EXTERNAL',state:'MOUNTED'},
            {label:'private',type:'INTERNAL',state:'MOUNTED'},{label:'removable_sdb1',type:'EXTERNAL',state:'REMOVED'}]);},
        listDirectory(path,ok,fail,filter){
            calls.push(path);
            ok(filter.isDirectory?['..','Películas']:['film.mp4','private.txt','../foo.mp4']);
        },
        toURI(path){return 'file:///example/'+path;}
    }});
    const inputs=f.mount('inputs');
    assert.equal(calls.length,0);
    f.click('Explorar USB');assert.equal(calls.length,1);
    assert(!f.ctx.pane.textContent.includes('USB 2'));
    f.click('USB 1');f.click('Películas');
    assert(!f.ctx.pane.textContent.includes('private.txt'));
    assert(!f.ctx.pane.textContent.includes('../foo'));
    f.click('film.mp4');
    assert.deepEqual(f.actions.pop(),['file:///example/removable_sda1/Películas/film.mp4','film.mp4']);
    assert.equal(f.store.size,0);
    assert(inputs.back());assert(inputs.back());assert(inputs.back());assert(!inputs.back());
});

test('The app grid filters in sidebar order and keeps the selected app after organizing or refreshing',t=>{
    const apps=Array.from({length:19},(_,i)=>({id:String(i),name:'TV '+String(i).padStart(2,'0')}));
    const f=fixture(t,{application:{getAppsInfo(ok){ok(apps);}}});
    f.store.set('pinnedApps',['10','1','7']);
    const panel=f.mount('apps');
    const names=()=>Array.from(f.doc.querySelectorAll('.dv-app .dv-title'),n=>n.textContent);
    const selected=()=>f.doc.activeElement.querySelector('.dv-title').textContent;
    assert.equal(names().length,18);
    assert.equal(f.doc.querySelectorAll('.dv-app .dv-star').length,3);
    f.click('Favoritos');
    assert.deepEqual(names(),['TV 10','TV 01','TV 07']);
    panel.key('Right');
    f.click('Organizar');f.click('Subir en la barra');
    assert(panel.back());
    assert.equal(selected(),'TV 01');
    assert.deepEqual(names(),['TV 01','TV 10','TV 07']);
    panel.key('Right');f.click('Ver todas');
    assert.equal(selected(),'TV 10');
    apps.unshift({id:'new',name:'A new app'});
    f.click('Actualizar');
    assert.equal(selected(),'TV 10');
    f.click('Siguiente');
    assert.deepEqual(names(),['TV 17','TV 18']);
    f.click('Favoritos');
    assert.equal(selected(),'TV 01');
    assert(panel.back());
    assert.equal(selected(),'TV 01');
    assert(!panel.back());
});

test('Unpinning the last favorite returns to the full app grid',t=>{
    const f=fixture(t,{application:{getAppsInfo(ok){ok([{id:'first',name:'A'},{id:'second',name:'B'}]);}}});
    f.store.set('pinnedApps',['first']);
    f.mount('apps');
    f.click('Favoritos');
    assert.equal(f.doc.querySelectorAll('.dv-app').length,1);
    f.click('Desanclar');
    assert.equal(f.doc.querySelectorAll('.dv-app').length,2);
    assert(!f.doc.querySelector('.dv-star'));
    assert(f.doc.activeElement.classList.contains('dv-app'));
});

for (const mode of ['cards','monitor','cinema']) {
    test('HDMI '+mode+' browses without switching, uses only confirmed ports and closes previews on change',t=>{
        const events=[], device=tvApi(events);
        device.systeminfo.getPropertyValue=(name,ok)=>ok({
            connected:[2,3,4,5].map(number=>({type:'HDMI',number})),
            disconnected:[{type:'HDMI',number:1}]
        });
        const f=fixture(t,device);
        f.store.set('hdmiStyle',mode);
        f.store.set('hdmiAlias1','My console');
        f.store.set('hdmiAlias2','PC');
        f.store.set('hdmiAlias3','Chromecast');
        const panel=f.mount('inputs');
        const vertical=mode==='monitor';
        const prev=()=>panel.key(vertical?'Up':'Left'), next=()=>panel.key(vertical?'Down':'Right');
        const toActions=()=>panel.key(vertical?'Right':'Up'), toPorts=()=>panel.key(vertical?'Up':'Down');
        const art=()=>f.doc.querySelector('.dv-art').dataset.glyph;
        const title=()=>f.doc.querySelector('h1').textContent;
        const firstStage=f.doc.querySelector('.dv-stage');
        assert(f.doc.querySelector('.dv-switch.dv-'+mode));
        assert.match(f.doc.activeElement.textContent,/HDMI 2/);
        assert.equal(art(),'computer');
        prev();assert.equal(art(),'screen');
        assert.match(f.doc.querySelector('.dv-state').textContent,/Sin conexión/);
        panel.key('OK');
        assert.match(f.actions.pop(),/conexión/);
        next();next();
        assert.equal(title(),'Chromecast');
        assert.equal(art(),'box');
        assert.equal(firstStage,f.doc.querySelector('.dv-stage'));
        toActions();assert.equal(f.doc.activeElement.textContent,'Ver ahora');
        panel.key('Right');assert.equal(f.doc.activeElement.textContent,'Vista previa');
        assert.equal(events.length,0);
        panel.key('OK');assert.deepEqual(events[1],['HDMI',3]);
        toPorts();prev();
        assert.equal(title(),'PC');
        assert.deepEqual(events[2],['hide']);
        next();next();next();assert.equal(title(),'HDMI 5');
        assert.equal(events.length,3);
        next();assert.match(f.doc.activeElement.textContent,/Explorar USB/);
        prev();panel.key('OK');
        assert.equal(events.at(-2)[1],'BEHIND');
        assert.deepEqual(events.at(-1),['HDMI',5]);
        assert(panel.back());
        if (vertical) {panel.key('Left');assert.equal(f.actions.pop(),'rail');}
    });
}

test('Invalid HDMI presentation falls back to Cards, never creating a port in the browser',t=>{
    const events=[],f=fixture(t,tvApi(events));
    f.store.set('hdmiStyle','unknown');
    f.mount('inputs');
    assert(f.doc.querySelector('.dv-cards'));
    const browser=fixture(t);
    browser.store.set('hdmiStyle','monitor');
    browser.store.set('hdmiAlias1','PC');
    browser.mount('inputs');
    assert(!browser.doc.querySelector('.dv-switch'));
    assert(!browser.ctx.pane.textContent.includes('HDMI 1'));
    assert(!browser.ctx.pane.textContent.includes('PC'));
});

test('Samsung may report connected devices without granting TVWindow access',t=>{
    const f=fixture(t,{systeminfo:tvApi([]).systeminfo});
    const panel=f.mount('inputs');
    assert.equal(f.doc.querySelector('h1').textContent,'HDMI 2');
    assert(!f.buttons().some(b=>b.textContent==='Ver ahora'||b.textContent==='Vista previa'));
    panel.key('OK');
    assert.match(f.actions.pop(),/Fuente/);
    f.click('Renombrar');
    f.doc.querySelector('input').value='PC';
    f.click('Guardar');
    assert.equal(f.device.home()[0].title,'PC');
    f.click('Actualizar');
    assert.equal(f.doc.querySelector('h1').textContent,'PC');
});
