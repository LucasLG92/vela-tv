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
    // A check never opens a dialog or steals focus. Use the existing minute tick after startup.
    let updateTimer,started=false;
    const updates=root.VelaUpdates.create({native,read,write,
        ready:()=>!closed&&!document.hidden&&!videoLayer&&!player.active()&&
            $('dialog').hidden&&$('rest').hidden&&$('drawer').hidden&&$('toast').hidden&&
            !shell.classList.contains('open')&&!/^(INPUT|TEXTAREA|SELECT)$/.test(document.activeElement.tagName),
        notify:v=>toast(t('Actualización disponible')+'  ·  Vela '+v+'  ·  '+t('Sistema')),
        changed:()=>{
            if(current==='settings'&&screen&&screen.updateStatus&&!document.hidden&&
                $('dialog').hidden&&!shell.classList.contains('open'))screen.updateStatus();
        }
    });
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
        tv.classList.toggle('dimArt',get('artTone')==='dim');
        tv.classList.toggle('clearArt',get('artTone')==='clear');
        resize();
    }
    // Keep navigation and the editor on a single allowlist. Settings, Home and
    // the profile stay anchored, and the app drawer remains reachable.
    function railRows(draft=get(lite()?'railLite':'railFull',{})){
        const keys=lite()?['antenna','inputs','apps','search']:['live','movies','series','library','fav','inputs','antenna','apps','search'];
        return keys.map((key,i)=>{
            const pref=draft&&draft[key]||{};
            return {key,title:t(sections[key]),hidden:key!=='apps'&&pref.hidden===true,
                order:Number.isInteger(pref.order)&&pref.order>=0&&pref.order<keys.length?pref.order:i};
        }).sort((a,b)=>a.order-b.order);
    }
    function railIcon(id){
        const svg=document.createElementNS('http://www.w3.org/2000/svg','svg');
        svg.setAttribute('viewBox','0 0 24 24');svg.setAttribute('aria-hidden','true');
        const path=document.createElementNS(svg.namespaceURI,'path');
        path.setAttribute('d',shape[id]||shape.apps);svg.appendChild(path);
        return svg;
    }
    function refreshRail() {
        const before=routes,ids=['home',...railRows().filter(r=>!r.hidden).map(r=>r.key)];
        routes=ids.map(id=>({id,title:t(sections[id])}));
        if(device && device.pins) routes.push(...device.pins().slice(0,12).map((obj,i)=>({...obj,id:'pin'+i})));
        routes.unshift({id:'profiles',title:profileName(profile),profile});
        routes.push({id:'settings',title:t(sections.settings)});
        // Background updates replace callbacks, but only rebuild the SVGs and
        // reload pinned icons when the visible navigation actually changes.
        if(before.length===routes.length&&routes.every((r,i)=>{
            const old=before[i];
            return r.id===old.id&&r.title===old.title&&r.image===old.image&&r.profile===old.profile;
        })){
            routes.forEach((route,n)=>{
                const b=rail.children[n],selected=route.id===current;
                if(selected===b.classList.contains('current'))return;
                b.classList.toggle('current',selected);
                if(selected)b.setAttribute('aria-current','page');
                else b.removeAttribute('aria-current');
            });
            revealPin(-1);return;
        }
        rail.classList.toggle('short',routes.length<11);
        rail.style.height=routes.length<8?(routes.length*68+72)+'px':'';
        rail.classList.toggle('busy',routes.length>=14);
        rail.textContent='';
        routes.forEach((route,n)=>{
            const b=document.createElement('button');
            b.dataset.key='nav'+n; b.setAttribute('aria-label',route.title);
            if(current===route.id){b.className='current';b.setAttribute('aria-current','page');}
            b.append(railIcon(route.id),document.createElement('span'));
            if(route.id==='profiles'){
                const avatar=document.createElement('b');
                avatar.textContent=Array.from(route.title.trim())[0]||'V';
                if(profile!=='guest'&&route.title===t('Perfil')+' '+profile)avatar.textContent=profile;
                b.firstChild.replaceWith(avatar);
            }else if(route.image && /^(file:|blob:|data:image\/|https:)/i.test(route.image)){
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
        const count=routes.length-offset-1,slots=15-offset-1;
        if(count<=slots)return;
        const start=Math.min(count-slots,Math.max(0,position-offset-Math.floor(slots/2)));
        for(let i=0;i<count;i++){
            const item=rail.children[offset+i];
            item.hidden=i<start||i>=start+slots;
            item.classList.toggle('more-above',i===start&&start>0);
            item.classList.toggle('more-below',i===start+slots-1&&start+slots<count);
        }
    }
    let previewTimer,pinWait,editPin,disposeStory;
    const peek=$('peek');
    function endPreview(){
        clearTimeout(previewTimer);
        if(disposeStory){disposeStory();disposeStory=null;}
        peek.hidden=true;peek.textContent='';peek.className='';
        $('shade').classList.remove('hasPeek');
    }
    const editable=r=>r&&(r.id==='home'||(lite()&&r.id==='inputs'));
    function preview(route) {
        endPreview();
        const pin=route.id.startsWith('pin');
        if(!pin && (!get('peek',true)||get('performance')==='eco'))return;
        previewTimer=setTimeout(()=>{
            if(!shell.classList.contains('open'))return;
            if(['settings','inputs','apps','live'].includes(route.id)){
                const preview=document.createElement('section'), content=document.createElement('section');
                preview.className='railDestination';preview.setAttribute('aria-hidden','true');
                preview.setAttribute('inert','');
                const heading=document.createElement('h1');
                heading.textContent=route.id==='live'?t('Guía'):route.title;
                preview.append(heading,content);$('shade').append(preview);
                $('shade').classList.add('hasPeek');
                const cleanup=route.id==='live'?root.VelaLive.previewGuide(content):
                    route.id==='settings'?root.VelaHub.previewSettings(content):
                    device.previewPanel(content,route.id);
                for(const node of content.querySelectorAll('button,input,[tabindex]'))node.tabIndex=-1;
                disposeStory=()=>{if(cleanup)cleanup();preview.remove();};
                return;
            }
            const objects=pin?[]:root.VelaHub.peek(route.id);
            const panel=['movies','series','library'].includes(route.id);
            if(!pin&&!objects.length&&!editable(route)&&!panel)return;
            peek.hidden=false;
            if(!pin && (objects.length||panel)){
                $('shade').classList.add('hasPeek');
                disposeStory=root.VelaHub.renderPeek(peek,route,objects,editable(route),railIcon(route.id),
                    !tv.classList.contains('still'));
                return;
            }
            const label=document.createElement('h2');
            label.textContent=route.title;peek.append(label);
            if(pin&&routes.length>15){
                const start=routes.findIndex(r=>r.id.startsWith('pin'));
                label.textContent+='   ·   '+(routes.indexOf(route)-start+1)+' / '+(routes.length-start-1);
            }
            if(pin&&!editPin){
                $('shade').classList.add('hasPeek');
                peek.className='railStory';
                const copy=document.createElement('section');copy.className='storyCopy';
                const tag=document.createElement('p');tag.className='kind';tag.textContent=t('Aplicaciones');
                const hint=document.createElement('p');hint.textContent='OK  ·  '+t('Abrir')+'     /     '+t('Mantén OK para mover');
                copy.append(tag,label,hint);peek.append(copy);
                const badge=document.createElement('strong');badge.className='storyBadge';
                badge.textContent=route.title.slice(0,1);peek.append(badge);
                if(/^(media\/|blob:|file:|data:image\/|icon\.png$)/i.test(route.image||'')){
                    const pic=document.createElement('img');pic.className='storyApp';pic.alt='';
                    pic.onload=()=>{badge.hidden=true;};pic.src=route.image;peek.append(pic);
                }
                return;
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
            if(editable(route)){
                const hint=document.createElement('p');
                hint.textContent=t('Mantén OK para editar Inicio');peek.append(hint);
            }
        },pin?0:210);
    }
    function openRail(pos){
        if(!shell.classList.contains('open')){
            focusReturn=document.activeElement;
            if(screen&&screen.blur)screen.blur();
        }
        shell.classList.add('open');pane.classList.remove('enter');
        if(pos==null)pos=routes.findIndex(r=>r.id===current);
        if(pos<0)pos=1;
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
            if(current==='settings'&&screen&&screen.updateStatus)screen.updateStatus();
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
            if(current==='home')root.VelaHub.updateWidgets();
        },140);
    }
    function dismissDialog(){
        $('dialog').hidden=true;$('dialog').textContent='';shell.removeAttribute('aria-hidden');
    }
    let testingStart=false;
    function back(){
        if(shell.classList.contains('open'))return closeRail();
        if(testingStart&&$('dialog').hidden&&$('drawer').hidden)return go('settings',{replace:true,restore:true});
        if(screen&&screen.back&&screen.back())return;
        if(history.length)return go(history.pop(),{replace:true,restore:true});
        if(current!=='home')return go('home',{replace:true});
        if(!native)return openRail();
        if(root.confirm(t('¿Salir de Vela?')))root.tizen.application.getCurrentApplication().exit();
    }
    // A Samsung power-on can be a new process or a return to the existing one.
    // Remember a section id only, never a programme, query or login screen.
    const allStarts=['home','live','antenna','inputs','apps','movies','series','library','fav'];
    const liteStarts=['home','antenna','inputs','apps'];
    const destinations=()=>lite()?liteStarts:allStarts;
    let lastSection='home',wasHidden=document.hidden;
    function startSection(){
        const choice=get('start','home');
        const page=choice==='last'?lastSection:choice;
        return destinations().includes(page)?page:'home';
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
        testingStart=options.previewStart===true;
        pane.textContent='';pane.className='';shell.className='';
        $('heading').textContent=t(sections[current]);
        refreshRail();
        if(current==='home'&&get('inputRows',true)&&device.refreshInputs)device.refreshInputs();
        const generation=++session;
        screen=current==='live'?target.mount(context,options):target.mount(context,current,options);
        if(generation!==session)return;
        if(destinations().includes(current)){
            lastSection=current;
            if(get('start','home')==='last'&&get('lastSection','')!==current)set('lastSection',current);
        }
        if(testingStart)toast(t('Atrás para volver a Ajustes'));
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
        lastSection=get('start','home')==='last'?get('lastSection','home'):'home';
        style();
        context={
            pane,native,updates,profileId:profile,profileName,profiles:ids,selectProfile,
            get:(k,d)=>read(fixed+'.'+k,d),set:(k,v)=>write(fixed+'.'+k,v),
            destinations,startSection,
            saveStart(value){
                set('start',value);
                set('lastSection',value==='last'&&destinations().includes(lastSection)?lastSection:'home');
            },
            switchMode(value){set('lite',value);set('start','home');set('lastSection','home');selectProfile(profile,true);},
            get lang(){return language;}, get section(){return current;},
            t,go,back,toast,rail:()=>openRail(),changed,fullscreen,style,lite,sources,
            play:o=>{if(fixed===profile){wake();player.play(o);}},
            playFile:(uri,title)=>{if(native&&fixed===profile)player.play({url:uri,title,usb:true});},
            search:q=>go('search',{query:q}),rest:()=>startRest(true),
            labels:sections, railRows, railIcon, refreshRail, refreshClock:updateClock,canAutoTune
        };
        const owner=context;
        context.vault=native && fixed!=='guest' ? root.VelaVault(fixed,()=>!closed&&context===owner&&owner.get('remember',false)) : null;
        if(!player)player=root.VelaPlayback({t,fullscreen,toast,changed,native,get,set});
        activity=Date.now();
        modules.forEach(m=>{if(m.init&&(!lite()||m===device||m===root.VelaHub))m.init(context);});
        go(startSection(),{replace:true});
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
        $('clockBlock').hidden=$('clock').hidden&&!$('today').textContent;
        const owner=context;
        if(root.VelaHub.weather)root.VelaHub.weather($('meteo')).then(()=>{
            if(context===owner&&restFrame)restForecast();
        });
        root.VelaHub.updateWidgets();
        if(!$('rest').hidden)drawRest(now);
        else if(screen&&screen.tick&&current==='home'&&!player.active()&&!shell.classList.contains('open'))screen.tick();
        if(started)updates.tick();
        minuteTimer=setTimeout(updateClock,60050-Date.now()%60000);
    }
    // Share the minute tick and the existing weather result, including late arrivals.
    // Only keep the current slide mounted. Never persist or fetch private posters here.
    let restFrame=null;
    function restForecast(){
        const box=$('restWeather'),weather=$('meteo');
        if(box.firstChild&&weather.firstChild&&box.dataset.observed===weather.dataset.observed)return;
        box.textContent='';
        for(const child of weather.children)box.append(child.cloneNode(true));
        box.dataset.observed=weather.dataset.observed||'';
        box.hidden=!box.firstChild;
    }
    function restImage(frame){
        const mode=get('restStyle','art');
        if(mode==='art'){
            const film=root.VELA_FILMS[frame%root.VELA_FILMS.length];
            return film.id===6?'media/sintel.jpg':'media/p'+film.id+'.jpg';
        }
        if(mode!=='library'||lite()||profile==='guest'||!root.VelaLibrary)return '';
        const posters=new Set();
        for(const row of root.VelaLibrary.home(true)){
            for(const item of row.items){
                if(/^blob:/.test(item.image))posters.add(item.image);
                if(posters.size===24)break;
            }
            if(posters.size===24)break;
        }
        return posters.size?Array.from(posters)[frame%posters.size]:'';
    }
    function drawRest(now){
        const rest=$('rest');
        if(!restFrame){
            rest.innerHTML='<div id="restInfo"><time></time><div id="restDate"></div><div id="restWeather"></div></div>';
            restFrame={at:0,index:-1};
        }
        rest.querySelector('time').textContent=$('clock').textContent;
        $('restDate').textContent=now.toLocaleDateString(language==='en'?'en-GB':language,{weekday:'long',day:'numeric',month:'long'});
        restForecast();
        if(restFrame.index>=0&&Math.abs(now-restFrame.at)<30000)return;
        restFrame.at=now.getTime();
        const frame=++restFrame.index,src=restImage(frame);
        const prior=rest.querySelector('img');
        if(prior)prior.remove();
        rest.dataset.corner=String(frame%4);
        rest.className='';
        if(!src)return;
        rest.className=src==='media/sintel.jpg'?'landscape':'gallery';
        const image=document.createElement('img');
        image.alt='';
        image.onerror=()=>{
            if(image.parentNode===rest){image.remove();rest.className='';}
        };
        rest.prepend(image);image.src=src;
    }
    function clearRest(){
        restFrame=null;
        const rest=$('rest');
        rest.textContent='';rest.className='';
    }
    function wake(){
        activity=Date.now();
        if($('rest').hidden)return false;
        $('rest').hidden=true;clearRest();shell.hidden=false;
        if(current==='home'&&screen&&screen.tick)screen.tick();
        if(screen&&screen.focus)screen.focus();
        return true;
    }
    function startRest(manual=false){
        if(player.active()||videoLayer||!$('dialog').hidden||document.hidden||closed)return;
        if(!manual && (/^(INPUT|TEXTAREA)$/.test(document.activeElement.tagName)||!get('idle',0)))return;
        const rest=$('rest');
        if(shell.classList.contains('open'))closeRail(false);
        shell.hidden=true; rest.hidden=false;
        drawRest(new Date());
    }
    function idle(){
        clearTimeout(saveTimer);
        if(closed||document.hidden)return;
        if($('rest').hidden && get('idle',0)>0 && Date.now()-activity>get('idle',0)*60000)startRest();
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
        if(!up&&testingStart&&k!=='Back'){testingStart=false;toast('');}
        if(!up&&wake()){lastKeys[k]={woke:true};e.preventDefault();return;}
        if(lastKeys[k]&&lastKeys[k].woke&&(up||e.repeat)){
            if(up)delete lastKeys[k];
            e.preventDefault();return;
        }
        if(/^(INPUT|TEXTAREA|SELECT)$/.test(e.target.tagName)||e.defaultPrevented)return;
        if(!up&&k!=='OK'&&pinWait){clearTimeout(pinWait);pinWait=null;}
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
            if(k==='OK'&&(editable(routes[i])||routes[i]&&routes[i].id.startsWith('pin'))){
                const route=routes[i],button=lastKeys[k].button=rail.children[i];
                pinWait=setTimeout(()=>{
                    pinWait=null;
                    if(document.activeElement!==button||!shell.classList.contains('open'))return;
                    if(editable(route)){
                        go('settings',{tab:'rows',quick:true});return;
                    }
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
        if(wasHidden)return;
        wasHidden=true;
        clearTimeout(minuteTimer);clearTimeout(saveTimer);clearTimeout(updateTimer);
        started=true;updates.cancel();
        if(restFrame)clearRest();
        player.close(true);
        if (screen && screen.suspend)screen.suspend();
        endPreview();
        clearTimeout(pinWait);pinWait=null;
        lastKeys={};
    }
    function resume(){
        if(closed||document.hidden||!wasHidden)return;
        wasHidden=false;
        activity=Date.now();
        const start=startSection();
        // Keep an active editor, sign-in or setup dialog intact. A bare pageshow
        // on first load, or a duplicate resume, must not redirect another time.
        if(get('returnStart',false)===true&&$('dialog').hidden&&$('drawer').hidden&&
            !pane.querySelector('.editHome,input,textarea')&&!editPin){
            if(!$('rest').hidden)wake();
            history=[];
            if(current!==start||shell.classList.contains('open')){
                go(start,{replace:true});idle();return;
            }
        }
        updateClock();idle();
        if(shell.classList.contains('open')){
            const i=Array.from(rail.children).indexOf(document.activeElement);
            if(routes[i])preview(routes[i]);
        }
        if(current==='home'&&get('inputRows',true)&&device.refreshInputs)device.refreshInputs(true);
        if(screen && screen.resume)screen.resume();
    }
    document.addEventListener('keydown',key);
    document.addEventListener('keyup',key);
    document.addEventListener('visibilitychange',()=>document.hidden?suspend():resume());
    document.addEventListener('pointerdown',e=>{
        if(testingStart){testingStart=false;toast('');}
        if(wake())e.preventDefault();
    });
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
    updateTimer=setTimeout(()=>{started=true;updates.tick();},12000);
})(window);
