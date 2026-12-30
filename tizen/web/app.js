(function(root){
    'use strict';
    const $=id=>document.getElementById(id);
    const pane=$('content'),shell=$('shell'),rail=$('rail'),tv=$('tv');
    const native=!!(root.tizen&&root.tizen.application);
    const volatile=new Map();
    const prefix='vela.samsung.v2.';
    function read(name,fallback) {
        try {
            const raw=volatile.has(name)?volatile.get(name):localStorage.getItem(prefix+name);
            return raw==null?fallback:JSON.parse(raw);
        } catch (_) {return fallback;}
    }
    function write(name,value) {
        const raw=JSON.stringify(value);
        if(!name.startsWith('guest.')) try {
            localStorage.setItem(prefix+name,raw); volatile.delete(name);return;
        } catch (_) {}
        volatile.set(name,raw);
    }
    const ids=['1','2','3','guest'];
    let profile=read('active','1');
    if(!ids.includes(profile))profile='1';
    const get=(k,d)=>read(profile+'.'+k,d);
    const set=(k,v)=>write(profile+'.'+k,v);
    function profileName(id) { return id==='guest'?t('Invitado'):read(id+'.name',t('Perfil')+' '+id); }
    const sections={
        home:'Inicio',live:'TV en directo',movies:'Películas',series:'Series',library:'Biblioteca',
        inputs:'Entradas HDMI',antenna:'Antena',apps:'Aplicaciones',fav:'Mi lista',search:'Buscar',
        voice:'Voz',settings:'Ajustes',profiles:'Perfiles',demo:'Guía de prueba'
    };
    const t=s=> (root.VelaText && root.VelaText[language] && root.VelaText[language][s])||s;
    let language=get('language','es');
    let routes=[],current='',target=null,screen=null,context,player,toastTimer,minuteTimer,refreshTimer,saveTimer,activity=Date.now();
    let videoLayer=false,closed=false,session=0,lastKeys={},history=[],focusReturn;
    const modules=[root.VelaLive,root.VelaLibrary,root.VelaDevice,root.VelaHub].filter(Boolean);
    const device=root.VelaDevice;
    const lite=()=>get('lite',false);
    const sources=()=>lite()?[]:[root.VelaLibrary,root.VelaLive].filter(Boolean);
    const shape={
        home:'M3 10 12 3 21 10V20H15V14H9V20H3Z',live:'M3 4H21V18H3ZM8 21H16M10 8L15 11L10 14Z',
        movies:'M3 8L20 4L19 1L2 5ZM3 8V21H21V8H3ZM7 8L10 12M14 8L17 12M3 12H21',
        series:'M2 5H22V19H2ZM6 9H12M6 13H16',library:'M4 3V21M9 3V21M14 4L20 20',
        inputs:'M6 4H18V9L20 11V17H4V11L6 9ZM9 4V8M15 4V8M10 17V21H14V17',
        antenna:'M4 10Q12 1 20 10M6 13Q12 6 18 13M12 14L7 21H17ZM12 14V12',
        apps:'M3 3H10V10H3ZM14 3H21V10H14ZM3 14H10V21H3ZM14 14H21V21H14Z',
        fav:'M20 5C17 2 14 4 12 6 10 4 7 2 4 5 0 9 5 15 12 21 19 15 24 9 20 5Z',
        search:'M18 10A8 8 0 1 1 2 10A8 8 0 1 1 18 10M16 16L22 22',
        settings:'M9 4 10 2H14L15 4 17 5 19 5 21 8 20 11V13L21 16 19 19 17 19 15 20 14 22H10L9 20 7 19 5 19 3 16 4 13V11L3 8 5 5 7 5ZM15 12A3 3 0 1 1 9 12A3 3 0 1 1 15 12',
        profiles:'M16 7A4 4 0 1 1 8 7A4 4 0 1 1 16 7M4 21Q4 14 12 14T20 21'
    };
    function toast(text) {
        clearTimeout(toastTimer);
        $('toast').textContent=String(text||'').slice(0,200);$('toast').hidden=!text;
        if(text)toastTimer=setTimeout(()=>{$('toast').hidden=true;},4200);
    }
    function fullscreen(on) {
        videoLayer=!!on;
        document.documentElement.classList.toggle('tv-window',videoLayer);
        if(!on)activity=Date.now();
    }
    function resize(){
        const scale=Math.min(innerWidth/1920,innerHeight/1080)*(1-Math.min(6,get('margin',0))/100);
        tv.style.transform='scale('+scale+')';tv.style.left=(innerWidth-1920*scale)/2+'px';tv.style.top=(innerHeight-1080*scale)/2+'px';
    }
    function style(){
        language=get('language','es');document.documentElement.lang=language;
        tv.classList.toggle('clean',get('clean',false));
        rail.setAttribute('aria-label',t('Secciones'));
        $('playback').setAttribute('aria-label',t('Reproducción'));
        if(current) $('heading').textContent=t(sections[current]);
        tv.classList.toggle('still',get('motion',false)||get('performance')==='eco'||!!(root.matchMedia&&root.matchMedia('(prefers-reduced-motion: reduce)').matches));
        tv.classList.toggle('large',get('large',false));
        tv.classList.toggle('cinema',get('performance')==='cinema');
        tv.classList.toggle('eco',get('performance')==='eco');
        tv.classList.toggle('contrast',get('contrast',false));
        tv.classList.toggle('dense',get('dense',false));
        resize();
    }
    function refreshRail() {
        const ids=lite()?['home','antenna','inputs','apps','search']:['home','live','movies','series','library','fav','inputs','antenna','apps','search'];
        routes=ids.map(id=>({id,title:t(sections[id])}));
        if(device && device.pins) routes.push(...device.pins().slice(0,12).map((obj,i)=>({...obj,id:'pin'+i})));
        routes.push({id:'profiles',title:profileName(profile)},{id:'settings',title:t(sections.settings)});
        rail.textContent='';
        routes.forEach((route,n)=>{
            const b=document.createElement('button');
            b.dataset.key='nav'+n; b.setAttribute('aria-label',route.title);
            if(current===route.id){b.className='current';b.setAttribute('aria-current','page');}
            b.innerHTML='<svg viewBox="0 0 24 24" aria-hidden="true"><path d="'+(shape[route.id]||shape.apps)+'"/></svg><span></span>';
            if(route.image && /^(file:|blob:|data:image\/|https:)/i.test(route.image)){
                const img=document.createElement('img');img.src=route.image; img.alt='';
                b.firstChild.replaceWith(img);
            }
            b.lastChild.textContent=route.title;
            b.onclick=()=>choose(n);
            rail.appendChild(b);
        });
        revealPin(-1);
    }
    // Keep Settings and profile shortcuts anchored while the pinned apps scroll.
    function revealPin(position) {
        const offset=routes.findIndex(r=>r.id.startsWith('pin'));
        if(offset<0)return;
        const count=routes.length-offset-2,slots=15-offset-2;
        if(count<=slots)return;
        const start=Math.min(count-slots,Math.max(0,position-offset-Math.floor(slots/2)));
        for(let i=0;i<count;i++){
            const item=rail.children[offset+i];
            item.hidden=i<start||i>=start+slots;
            item.classList.toggle('more-above',i===start&&start>0);
            item.classList.toggle('more-below',i===start+slots-1&&start+slots<count);
        }
    }
    let previewTimer,pinWait,editPin;
    const peek=$('peek');
    function endPreview(){
        clearTimeout(previewTimer);peek.hidden=true;peek.textContent='';
    }
    function preview(route) {
        endPreview();
        const pin=route.id.startsWith('pin');
        if(!pin && (!get('peek',true)||get('performance')==='eco'))return;
        previewTimer=setTimeout(()=>{
            if(!shell.classList.contains('open'))return;
            const objects=pin?[]:root.VelaHub.peek(route.id);
            if(!pin&&!objects.length)return;
            peek.hidden=false;
            const label=document.createElement('h2');
            label.textContent=route.title;peek.append(label);
            if(pin&&routes.length>15){
                const start=routes.findIndex(r=>r.id.startsWith('pin'));
                label.textContent+='   ·   '+(routes.indexOf(route)-start+1)+' / '+(routes.length-start-2);
            }
            if(pin){
                const hint=document.createElement('p');
                hint.textContent=t(editPin?'↑ ↓ Mover   ·   OK Guardar   ·   Atrás Cancelar':'Mantén OK para mover');
                peek.append(hint);
                if(editPin){
                    const remove=document.createElement('button');
                    remove.textContent=t('Quitar de la barra');remove.tabIndex=-1;
                    remove.onclick=e=>{
                        e.stopPropagation();
                        if(!editPin)return;
                        device.unpin(editPin.from);editPin=null;refreshRail();openRail(routes.findIndex(r=>r.id==='apps'));
                    };
                    peek.append(remove);
                }
                return;
            }
            const seen=new Set();
            for(const item of objects){
                if(seen.has(item.title))continue;
                seen.add(item.title);
                const row=document.createElement('div'),text=document.createElement('span');
                text.className='ellipsis';text.textContent=item.title;
                if(item.subtitle){const v=document.createElement('small');v.className='ellipsis';v.textContent=item.subtitle;text.append(v);}
                if(item.image && /^(media\/|file:|data:image\/|blob:)/.test(item.image)){
                    const img=document.createElement('img');img.src=item.image;img.alt='';row.append(img);
                }
                row.append(text);peek.append(row);
                if(seen.size===3)break;
            }
        },pin?0:210);
    }
    function openRail(pos){
        if(!shell.classList.contains('open'))focusReturn=document.activeElement;
        shell.classList.add('open');pane.classList.remove('enter');
        if(pos==null)pos=Math.max(0,routes.findIndex(r=>r.id===current));
        revealPin(pos);
        const active=rail.children[pos];if(active){active.focus({preventScroll:true});preview(routes[pos]);}
    }
    function closeRail(restore=true){
        endPreview();clearTimeout(pinWait);pinWait=null;
        if(editPin){editPin=null;refreshRail();}
        shell.classList.remove('open');
        revealPin(-1);
        if(restore){
            if(focusReturn && pane.contains(focusReturn)) focusReturn.focus({preventScroll:true});
            else if(screen&&screen.focus) screen.focus();
        }
        focusReturn=null;
    }
    function choose(i){
        const route=routes[i];if(!route)return;
        if(editPin)return;
        if(route.open){closeRail();route.open();}
        else if(current===route.id&&shell.classList.contains('open')) closeRail();
        else go(route.id);
    }
    function moduleFor(id){
        if(['movies','series','library'].includes(id))return root.VelaLibrary;
        if(['inputs','apps','antenna','voice'].includes(id))return device;
        if(id==='live')return root.VelaLive;
        return root.VelaHub;
    }
    function changed(){
        clearTimeout(refreshTimer);
        refreshTimer=setTimeout(()=>{
            if(closed||player.active()||shell.classList.contains('open'))return;
            refreshRail();
            if((current==='home'||current==='fav')&&screen&&screen.refresh)screen.refresh();
        },140);
    }
    function dismissDialog(){
        $('dialog').hidden=true;$('dialog').textContent='';shell.removeAttribute('aria-hidden');
    }
    function back(){
        if(shell.classList.contains('open'))return closeRail();
        if(screen&&screen.back&&screen.back())return;
        if(history.length)return go(history.pop(),{replace:true,restore:true});
        if(current!=='home')return go('home',{replace:true});
        if(!native)return openRail();
        if(root.confirm(t('¿Salir de Vela?')))root.tizen.application.getCurrentApplication().exit();
    }
    function go(request,options={}){
        if(!sections[request])return;
        wake();
        if(lite() && ['live','movies','series','library','fav','demo'].includes(request))request='home';
        const destination=moduleFor(request);
        if(!destination){toast(t('No disponible'));return;}
        player.close(true);
        if(!options.replace && current && current!==request){
            if(request==='home')history=[];
            else if(history[history.length-1]===request)history.pop();
            else history=history.concat(current).slice(-8);
        }
        const slide=current && request!==current;
        closeRail(false);dismissDialog();toast('');
        if(target&&target.unmount)target.unmount();
        fullscreen(false);
        current=request;target=destination;screen=null;
        pane.textContent='';pane.className='';shell.className='';
        $('heading').textContent=t(sections[current]);
        refreshRail();
        const generation=++session;
        screen=current==='live'?target.mount(context,options):target.mount(context,current,options);
        if(generation!==session)return;
        if(slide&&!tv.classList.contains('still'))pane.classList.add('enter');
        if(screen && screen.focus && !pane.contains(document.activeElement) && $('dialog').hidden)screen.focus();
        updateClock();
    }
    function canAutoTune(){
        return !closed && !document.hidden && !videoLayer && !lite() && $('rest').hidden &&
            $('dialog').hidden && $('drawer').hidden && !shell.classList.contains('open') &&
            (current==='home'||current==='live') && (!player.active()||player.live()) &&
            !/^(INPUT|TEXTAREA|SELECT)$/.test(document.activeElement.tagName);
    }
    function selectProfile(id,refresh=false) {
        if(!ids.includes(id)||id===profile&&!refresh)return;
        player.close(true);
        if(target&&target.unmount)target.unmount();
        target=screen=null;history=[];lastKeys={};toast('');
        if(context.vault)context.vault.close();
        for(const m of modules)if(m.reset)m.reset();
        if(profile==='guest'&&id!==profile)for(const key of volatile.keys())if(key.startsWith('guest.'))volatile.delete(key);
        profile=id; if(id!=='guest')write('active',id);
        init();
    }
    function init(){
        const fixed=profile;
        style();
        context={
            pane,native,profileId:profile,profileName,profiles:ids,selectProfile,
            get:(k,d)=>read(fixed+'.'+k,d),set:(k,v)=>write(fixed+'.'+k,v),
            switchMode(value){set('lite',value);set('start','home');selectProfile(profile,true);},
            get lang(){return language;}, get section(){return current;},
            t,go,back,toast,rail:()=>openRail(),changed,fullscreen,style,lite,sources,
            play:o=>{if(fixed===profile){wake();player.play(o);}},
            playFile:(uri,title)=>{if(native&&fixed===profile)player.play({url:uri,title,usb:true});},
            search:q=>go('search',{query:q}),rest:()=>startRest(true),
            labels:sections, refreshRail, refreshClock:updateClock,canAutoTune
        };
        const owner=context;
        context.vault=native && fixed!=='guest' ? root.VelaVault(fixed,()=>!closed&&context===owner&&owner.get('remember',false)) : null;
        if(!player)player=root.VelaPlayback({t,fullscreen,toast,changed,native,get,set});
        activity=Date.now();
        modules.forEach(m=>{if(m.init&&(!lite()||m===device||m===root.VelaHub))m.init(context);});
        const start=get('start','home');
        go(['home','live','antenna','apps','inputs'].includes(start)?start:'home',{replace:true});
        if(native && profile!=='guest' && get('lite',null)===null && current==='home')root.VelaHub.firstRun();
    }
    function updateClock(){
        clearTimeout(minuteTimer);
        if(document.hidden||closed)return;
        const now=new Date();
        const locale=language==='en'?'en-GB':language;
        $('clock').hidden=!get('clock',true);
        $('clock').textContent=now.toLocaleTimeString(locale,{hour:'2-digit',minute:'2-digit'});
        $('today').textContent=get('date',false)?now.toLocaleDateString(locale,{weekday:'short',day:'numeric',month:'short'}):'';
        if(root.VelaHub.weather)root.VelaHub.weather($('meteo'));
        minuteTimer=setTimeout(updateClock,60050-Date.now()%60000);
    }
    function wake(){
        activity=Date.now();
        if($('rest').hidden)return false;
        $('rest').hidden=true;$('rest').textContent='';shell.hidden=false;
        if(screen&&screen.focus)screen.focus();
        return true;
    }
    function startRest(manual=false){
        if(player.active()||videoLayer||!$('dialog').hidden||document.hidden||closed)return;
        if(!manual && (/^(INPUT|TEXTAREA)$/.test(document.activeElement.tagName)||!get('idle',0)))return;
        const rest=$('rest');
        if(shell.classList.contains('open'))closeRail(false);
        shell.hidden=true; rest.hidden=false;
        rest.textContent=$('clock').textContent+($('meteo').textContent?'  ·  '+$('meteo').textContent:'');
        rest.style.backgroundPosition=(35+Math.floor(Math.random()*31))+'% center';
        rest.style.alignItems=(new Date().getMinutes()%2)?'end':'start';
    }
    function idle(){
        clearTimeout(saveTimer);
        if(closed||document.hidden)return;
        if(!$('rest').hidden || (get('idle',0)>0 && Date.now()-activity>get('idle',0)*60000))startRest();
        saveTimer=setTimeout(idle,30000);
    }
    const keys={13:'OK',32:'Toggle',37:'Left',38:'Up',39:'Right',40:'Down',10009:'Back',27:'Back',8:'Back',
        415:'Play',19:'Pause',413:'Stop',10252:'Toggle',461:'Back',179:'Toggle',412:'Rewind',417:'FastForward',
        427:'ChannelUp',428:'ChannelDown',18:'Menu',10133:'Menu',403:'Red',404:'Green',405:'Yellow',406:'Blue',10225:'Search'};
    const map={Red:'live',Green:'search',Yellow:'fav',Blue:'settings'};
    function key(e){
        const up=e.type==='keyup';
        const k=keys[e.keyCode]||(e.keyCode>=48&&e.keyCode<=57?String(e.keyCode-48):
            ({Enter:'OK',Escape:'Back',BrowserBack:'Back',ArrowUp:'Up',ArrowDown:'Down',ArrowLeft:'Left',ArrowRight:'Right',Tab:'Tab',ContextMenu:'Menu',F1:'Red',F2:'Green',F3:'Yellow',F4:'Blue'})[e.key]);
        if(!k||e.metaKey||e.ctrlKey||e.altKey||e.isComposing)return;
        if(up&&!$('rest').hidden){delete lastKeys[k];e.preventDefault();return;}
        if(!up&&wake()){delete lastKeys[k];e.preventDefault();return;}
        if(/^(INPUT|TEXTAREA|SELECT)$/.test(e.target.tagName)||e.defaultPrevented)return;
        const currentKey=lastKeys[k];
        if(!up && !e.repeat)lastKeys[k]={section:session,player:player.active(),rail:shell.classList.contains('open'),time:Date.now()};
        if(up){
            delete lastKeys[k];
            if(currentKey&&k==='OK'&&pinWait){
                clearTimeout(pinWait);pinWait=null;
                if(currentKey.section===session&&shell.classList.contains('open')&&document.activeElement===currentKey.button)
                    choose(Array.from(rail.children).indexOf(currentKey.button));
                e.preventDefault();return;
            }
            if(!currentKey||(currentKey.rail&&!map[k]&&k!=='Search')||currentKey.section!==session||currentKey.player!==player.active())return;
        }
        if(!up && e.repeat && !['Up','Down','Left','Right','ChannelDown','ChannelUp'].includes(k) && !(k==='OK'&&!player.active())) {e.preventDefault();return;}
        if(player.active()){
            e.preventDefault();
            player.key(k,e);
            return;
        }
        if(map[k] || k==='Search') {
            e.preventDefault();
            if(up) {
                const b=get('bindings',{}),hold=Date.now()-currentKey.time>650;
                const action=k==='Search'?'search':hold&&b[k+'Long']||b[k]||map[k];
                go(lite()&&['live','movies','series','library','fav'].includes(action)?(k==='Red'?'antenna':'apps'):action);
            }
            return;
        }
        if(shell.classList.contains('open')){
            e.preventDefault();
            if(up||e.repeat&&k==='OK')return;
            const i=Array.from(rail.children).indexOf(document.activeElement);
            if(editPin){
                const offset=routes.findIndex(r=>r.id.startsWith('pin'));
                if(peek.contains(document.activeElement)){
                    if(k==='OK')document.activeElement.click();
                    if(k==='Back'||k==='Left')rail.children[offset+editPin.to].focus();
                    return;
                }
                if(k==='Back'||k==='OK'){
                    const n=editPin,save=k==='OK';
                    editPin=null;
                    if(save)device.movePin(n.from,n.to);
                    refreshRail();openRail(offset+(save?n.to:n.from));
                }else if(k==='Right'){
                    const btn=peek.querySelector('button');
                    if(btn)btn.focus();
                }else if(k==='Down'||k==='Up'){
                    const j=i+(k==='Up'?-1:1);
                    if(routes[j]&&routes[j].id.startsWith('pin')){
                        const a=rail.children[i],b=rail.children[j];
                        rail.insertBefore(a,j<i?b:b.nextSibling);
                        [routes[i],routes[j]]=[routes[j],routes[i]];
                        editPin.to=j-offset;
                        revealPin(j);preview(routes[j]);
                        a.focus({preventScroll:true});
                    }
                }
                return;
            }
            if(k==='OK'&&routes[i]&&routes[i].id.startsWith('pin')){
                const route=routes[i],button=lastKeys[k].button=rail.children[i];
                pinWait=setTimeout(()=>{
                    pinWait=null;
                    if(document.activeElement!==button||!shell.classList.contains('open'))return;
                    editPin={from:Number(route.id.slice(3)),to:Number(route.id.slice(3))};
                    preview(route);
                },650);
                return;
            }
            if(k==='Back')closeRail();
            if(k==='Right'||k==='OK')choose(i);
            if(k==='Left')go('search');
            if(k==='Up'||k==='Down'||k==='Tab')openRail((routes.length+i+(k==='Up'||k==='Tab'&&e.shiftKey?-1:1))%routes.length);
            return;
        }
        if(k==='Back'){
            e.preventDefault();
            if(!up)back();return;
        }
        if(screen&&screen.key&&screen.key(k,e)){e.preventDefault();return;}
        if(up)return;
        if(k==='Left'){e.preventDefault();openRail();}
        if(k==='Menu'){e.preventDefault();go('settings');}
    }
    function suspend(){
        clearTimeout(minuteTimer);clearTimeout(saveTimer);
        player.close(true);
        if (screen && screen.suspend)screen.suspend();
        clearTimeout(pinWait);pinWait=null;
        lastKeys={};
    }
    function resume(){
        if(closed)return;
        activity=Date.now();updateClock();idle();
        if(screen && screen.resume)screen.resume();
    }
    document.addEventListener('keydown',key);
    document.addEventListener('keyup',key);
    document.addEventListener('visibilitychange',()=>document.hidden?suspend():resume());
    document.addEventListener('pointerdown',e=>{if(wake())e.preventDefault();});
    $('shade').onclick=()=>closeRail();
    pane.addEventListener('animationend',e=>{if(e.target===pane)pane.classList.remove('enter');});
    window.addEventListener('resize',resize);
    window.addEventListener('pagehide',e=>{
        suspend();
        if (!e.persisted) {
            closed=true; if(target&&target.unmount)target.unmount();
            if(context.vault)context.vault.close();
            for(const m of modules)if(m.reset)m.reset();
        }
    });
    window.addEventListener('pageshow',resume);
    if(native && root.tizen.tvinputdevice) try {
        const input=root.tizen.tvinputdevice;
        const names=['MediaPlay','MediaPause','MediaPlayPause','MediaStop','MediaFastForward','MediaRewind','ChannelUp','ChannelDown','ColorF0Red','ColorF1Green','ColorF2Yellow','ColorF3Blue','Search','Tools','PreviousChannel'];
        const supported=input.getSupportedKeys().filter(k=>names.includes(k.name)||/^\d$/.test(k.name));
        const values=['Play','Pause','Toggle','Stop','FastForward','Rewind','ChannelUp','ChannelDown','Red','Green','Yellow','Blue','Search','Menu','PreviousChannel'];
        supported.forEach(k=>{keys[k.code]=values[names.indexOf(k.name)]||k.name;});
        input.registerKeyBatch(supported.map(k=>k.name));
    } catch (_) { /* The D-pad and Back are mandatory keys. */ }
    init();idle();
})(window);
