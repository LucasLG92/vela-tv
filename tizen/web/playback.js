(function (root) {
    'use strict';
    // A single decoder and one resident drawer, also for channel changes.
    root.VelaPlayback=function(ctx) {
        const $=id=>document.getElementById(id);
        const box=$('playback'), video=$('film'), picture=$('picture'), drawer=$('drawer');
        const t=ctx.t, player=new root.VelaPlayer(video, update);
        const fmt=x=>[Math.floor(x/3600)||null,Math.floor(x/60)%60,Math.floor(x%60)].filter(n=>n!==null)
            .map((n,i)=>i?String(n).padStart(2,'0'):n).join(':');
        let item=null, streams=[], attempt=0, state='', hide, poll, snooze, lastSec, resume, start, owner;
        let entries=[], index=0, page=-1, title='', fill=false, paused=false;
        let minute=-1, mode='', group=0, hold, tabFocus=false, tile=0;
        let zapTimer, zapIndex=-1, digits='', numbered=null, lastZap=-Infinity, trackPoll=0, trackSnapshot='';
        let candidates=[], retried=false, hint=-1, lastSample, lastClock, lastAdvance, healthy=0, learned=false;
        let waited=false, waitUntil=0, networkReady=0;
        const groups=['all','favorites','recent'];
        function make(tag,classname,value){
            const node=document.createElement(tag);node.className=classname;
            if(value!=null)node.textContent=value;
            return node;
        }
        const stamp=make('span','osd-start'), nextLabel=make('span','osd-next'), nextTitle=make('span','osd-title');
        const number=make('span','osd-number'),timeline=make('div','osd-timeline');
        timeline.append(stamp,$('progress'),$('remaining').parentNode);
        $('strip').append(number,timeline,nextLabel,nextTitle);
        // The bundled sample in the guide previews the live layout. It remains a
        // finite, silent film and never goes through the live retry/timeshift path.
        const livePanel=()=>item&&(item.live||item.demoLive);
        const clock=ms=>{const d=new Date(ms);return [d.getHours(),d.getMinutes()].map(n=>String(n).padStart(2,'0')).join(':');};
        function label(node,text){if(node.textContent!==text)node.textContent=text;}
        function syncLive(at,delay){
            const data=typeof item.metadata==='function'?item.metadata(at)||{title:item.subtitle||t('En directo')}:item;
            const name=data.title||item.title||data.subtitle||t('En directo');
            label($('now'),name);
            $('now').classList.toggle('osd-long',name.length>27);
            const extras=item.demoLive?t('Fragmento de prueba')+'   ·   '+t('Sin sonido'):delay?'−'+fmt(delay):t('En emisión');
            label($('source'),data.subtitle&&data.subtitle!==data.title?data.subtitle+'   ·   '+extras:extras);
            label($('remaining'),data.remaining||'');
            const next=data.next||'', time=next.match(/^(\d{1,2}:\d\d)\s+·\s+/);
            label(nextLabel,next?t('A continuación')+(time?'   ·   '+time[1]:''):'');
            label(nextTitle,time?next.slice(time[0].length):next);
            $('strip').classList.toggle('osd-solo',!next);
            label(stamp,data.startTime?clock(data.startTime):'');
            if(mode==='tiles')label(drawer.querySelector('h2 span'),name);
            return data;
        }
        const preferences=()=>{
            if(!item||!item.tuningKey)return {};
            return ctx.get('signalOptions',{})[item.tuningKey]||{};
        };
        function remember(key,value) {
            if(!item||!item.tuningKey)return;
            const id=item.tuningKey,data=ctx.get('signalOptions',{}),entry=data[id]||{};
            entry[key]=value;
            const keys=Object.keys(data);
            if(!data[id]&&keys.length>=80)delete data[keys[0]];
            data[id]=entry;ctx.set('signalOptions',data);
        }
        // Save only the slot of a working backup for ten minutes. Never store stream URLs.
        // Reopening an already preferred signal must not extend its lifetime.
        function preferredSignal(){
            if(!item.live||streams.length<2||!item.tuningKey)return -1;
            const rec=ctx.get('signalHints',{})[item.tuningKey],now=Date.now();
            return rec && Number.isInteger(rec.slot) && rec.slot>0 && rec.slot<streams.length &&
                rec.count===streams.length && rec.until>now && rec.until<=now+600000 ? rec.slot:-1;
        }
        function saveSignal(slot){
            if(!item.tuningKey||!item.live||streams.length<2||slot===hint)return;
            const table=ctx.get('signalHints',{}),now=Date.now();
            delete table[item.tuningKey];
            for(const id of Object.keys(table)) if(table[id].until<=now)delete table[id];
            if(slot>0){
                const ids=Object.keys(table);
                if(ids.length>=32)delete table[ids[0]];
                table[item.tuningKey]={slot,count:streams.length,until:now+600000};
            }
            hint=slot;
            ctx.set('signalHints',table);
        }
        function renew(){
            retried=waited=false;
            candidates=streams.map((_,i)=>i).filter(i=>i!==attempt);
        }
        function resetClock(){
            lastClock=null;lastSample=lastAdvance=Date.now();healthy=0;
        }
        function liveClock(seconds){
            if(!Number.isFinite(seconds))return false;
            const now=Date.now();
            // A sleeping TV, missing timestamps or a corrected wall clock aren't a stalled decoder.
            if(lastClock==null||now<lastSample||now-lastSample>5000){
                lastClock=seconds;lastAdvance=lastSample=now;healthy=0;
                return false;
            }
            lastSample=now;
            if(seconds!==lastClock){
                const elapsed=now-lastAdvance;
                if(seconds>lastClock&&elapsed>0&&elapsed<=5000)
                    healthy+=Math.min(elapsed,1000*(seconds-lastClock));
                else healthy=0;
                lastClock=seconds;lastAdvance=now;
                if(!learned&&healthy>=5000){
                    learned=true;
                    if(attempt>0)saveSignal(attempt);
                }
                if(healthy>=60000){renew();healthy=0;}
            }else if(now-lastAdvance>=12000){
                player.stop();
                update('error','','stall');
                return true;
            }
            return false;
        }
        let restored=false;
        function restore(){
            const saved=preferences();
            if(saved.fill)fill=true;
            for(const type of ['TEXT','AUDIO']){
                if(saved[type]===-1&&type==='TEXT')player.track(type,-1);
                else if(saved[type]){
                    const option=saved[type];
                    const matching=player.tracks(type).filter(row=>row.label===(option.label||option));
                    const track=matching.find(row=>row.id===option.id)||matching[0];
                    if(track)player.track(type,track.id);
                }
            }
        }
        function safe(fn,...args) { try { if (typeof fn==='function') fn(...args); } catch (_) {} }
        function reveal() {
            if (!item) return;
            const visible=picture.classList.contains('quiet');
            picture.classList.remove('quiet');
            if(visible && livePanel())tick();
            clearTimeout(hide);
            if (state==='playing' && drawer.hidden) hide=setTimeout(()=>picture.classList.add('quiet'),4200);
        }
        function update(next,detail,reason) {
            if (!item) return;
            if(item.live&&(next==='error'||next==='ended')&&(paused||document.hidden))next='failed';
            if(next==='error' && item.live && !waited && root.navigator.onLine===false &&
                    (reason==='network'||reason==='timeout'||reason==='stall')){
                // AVPlay has already closed. Keep the candidate list until connectivity returns.
                waited=true;waitUntil=Date.now()+60000;networkReady=0;
                next='offline';detail='Sin conexión. Esperando a que vuelva la red…';
            }
            if(digits&&(next==='error'||next==='failed'||next==='offline'||next==='ended'))cancelZap();
            if(next==='error'||(next==='ended'&&item.live)){
                if(hint===attempt)saveSignal(-1);
                if(candidates.length){
                    ctx.toast(t('Probando otra señal'));
                    attempt=candidates.shift();
                    openSignal();
                    return;
                }
                if(item.live&&streams.length===1&&!retried&&start&&['stall','timeout','network'].includes(reason)){
                    retried=true;
                    ctx.toast(t('Reconectando al directo…'));
                    openSignal();
                    return;
                }
            }
            if (next==='ended' && !item.live) {
                const end=item.onEnd;
                close(false,true);
                safe(end);
                return;
            }
            if (next==='ended'||next==='failed') next='error';
            if((next==='error'||next==='offline')&&!drawer.hidden){state=next;dismiss();}
            if (next==='playing') {
                if (state!=='playing') resetClock();
                if (resume>0 && player.seek(resume)) resume=0;
                if(!restored) {restored=true;restore();}
                if (fill) player.picture(true);
                if (!start) {start=true;safe(item.onStart);}
            }
            if(start && (next==='playing'||next==='paused') && paused!==(next==='paused')){
                paused=next==='paused';
                if(!item.live)safe(item.onPause,paused,(player.progress()||{}).seconds);
            }
            if(state!==next&&drawer.hidden)cancelHold();
            state=next;
            $('status').textContent=next==='error'?t('No se pudo reproducir. Pulsa OK para reintentar.'):t(detail||'');
            $('pause').hidden=next==='loading';
            $('pause').textContent=t(next==='error'||next==='offline'?'Reintentar':next==='playing'?'Pausa':'Reproducir');
            if(drawer.hidden)(next==='loading'?$('leave'):$('pause')).focus({preventScroll:true});
            box.classList.toggle('needs-action',next==='paused'||next==='error'||next==='offline');
            if(livePanel()&&next==='playing')tick();
            reveal();
        }
        function tick(final=false) {
            if(!item||(!final&&document.hidden)) return;
            if(!final&&state==='offline'){
                const now=Date.now();
                if(now>=waitUntil || waitUntil-now>60000)return update('failed');
                if(root.navigator.onLine===false)networkReady=0;
                else if(!networkReady)networkReady=now;
                else if(now-networkReady>=750)return openSignal();
            }
            if(!final&&!drawer.hidden && ['tiles','AUDIO','TEXT'].includes(mode)&&Date.now()>=trackPoll)refreshTracks();
            const snap=player.progress(item.live);
            if(!snap && !item.live) return;
            let {seconds,duration}=snap||{};
            if(item.live && state==='playing' && !final && liveClock(seconds))return;
            if (!final && !item.live && resume>0 && state==='playing' && duration>resume && player.seek(resume)) resume=0;
            if (!item.live && !resume && seconds>0 && (final||Math.abs(lastSec-seconds)>=5)) {
                lastSec=seconds;
                safe(item.onProgress,seconds,duration);
            }
            if(!final && !drawer.hidden && !Array.isArray(entries) && minute!==Math.floor(Date.now()/60000)) {
                minute=Math.floor(Date.now()/60000);
                if(!hold)refreshChannels();else minute=-1;
            }
            if (final||drawer.hidden&&picture.classList.contains('quiet')) return;
            if (!drawer.hidden&&(mode!=='tiles'||!livePanel())) return;
            if(livePanel()) {
                const range=item.live&&player.liveWindow&&player.liveWindow();
                const gap=range&&seconds>=range.start&&seconds<=range.end?range.end-seconds:0;
                const delay=gap>10?Math.floor(gap):0,at=Date.now()-delay*1000;
                const data=syncLive(at,delay);
                if(!drawer.hidden)return;
                duration=data.endTime-data.startTime;
                seconds=at-data.startTime;
            } else {
                $('remaining').textContent=(duration?fmt(seconds)+' / '+fmt(duration):'')+(item.url==='media/demo.mp4'?'   ·   '+t('Sin sonido'):'');
            }
            $('progress').hidden=!(duration>0);
            if(duration>0) $('progress').firstChild.style.width=Math.max(0,Math.min(100,seconds*100/duration))+'%';
        }
        function openSignal() {
            if(!item) return;
            learned=restored=false;
            resetClock();
            player.open(streams[attempt],item.usb,item.live&&candidates.length>0);
        }
        function play(source) {
            if(!source || (source.private && !(root.webapis&&root.webapis.avplay))) {
                ctx.toast(t('Se necesita la aplicación instalada en la TV')); return;
            }
            const candidates=Array.from(new Set([source.url].concat(source.alternatives||[])))
                .filter(url=>typeof url==='string' && (url==='media/demo.mp4'||/^https:\/\//i.test(url)||
                    (ctx.native&&source.usb&&url.startsWith('file:///')))).slice(0,6);
            if(!candidates.length) { ctx.toast(t('Emisión no compatible'));return; }
            const oldOwner=item&&owner;
            close(true);
            ctx.fullscreen(false);
            item=source;
            group=tile=0;picture.hidden=false;list.hidden=!(item.channelList&&item.channelList.length);
            box.classList.toggle('osd-live',!!livePanel());
            extra.textContent='←  '+t('Controles');
            list.textContent=t('Canales')+'  →';
            owner=oldOwner||document.activeElement;minute=Math.floor(Date.now()/60000);
            streams=candidates;
            hint=preferredSignal();
            attempt=hint<0?0:hint;renew();
            lastSec=0; start=paused=false; resume=source.live?0:Number(source.start)||0;
            $('now').textContent=source.title||t('Reproducir');
            $('source').textContent=source.subtitle||(source.live?t('En directo'):'Vela');
            $('remaining').textContent='';$('following').textContent='';$('progress').hidden=true;
            const badge=$('channelBadge');
            const ordinal=livePanel()&&item.channelList?item.channelList.index+1:0;
            number.textContent=ordinal>0?String(ordinal):'';
            number.hidden=!number.textContent;
            badge.hidden=true;badge.removeAttribute('src');$('strip').classList.toggle('branded',!number.hidden);
            if(livePanel()&&item.image&&/^https:\/\//i.test(item.image)){
                badge.onload=()=>{if(item===source){badge.hidden=false;number.hidden=true;$('strip').classList.add('branded');}};
                badge.src=item.image;
            }
            if(livePanel())syncLive(Date.now(),0);
            $('leave').textContent='‹   '+t('Volver');
            $('leave').onclick=()=>close();
            $('pause').onclick=toggle;
            $('shell').hidden=true;box.hidden=false;
            extra.setAttribute('aria-label',t('Reproducción'));list.setAttribute('aria-label',t('Canales'));
            document.documentElement.classList.add('video-open');
            poll=setInterval(tick,1000);
            openSignal();
        }
        function close(quiet=false,ended=false) {
            if (!item) return;
            if(!ended)tick(true);
            const old=item;
            clearTimeout(hide);clearInterval(poll);clearTimeout(snooze);cancelHold();cancelZap();
            item=null; streams=[]; candidates=[]; state=''; entries=[];lastZap=-Infinity;trackSnapshot='';
            drawer.hidden=true;drawer.textContent='';page=-1;
            video.style.objectFit='contain';fill=false;
            const badge=$('channelBadge');badge.onload=null;badge.removeAttribute('src');badge.hidden=true;
            player.stop();box.hidden=true;
            box.className='';mode='';drawer.className='';
            for(const node of [$('now'),$('source'),$('status'),$('remaining'),$('following'),stamp,nextLabel,nextTitle,number])label(node,'');
            $('strip').classList.remove('osd-solo');
            $('now').classList.remove('osd-long');
            document.documentElement.classList.remove('video-open');
            $('shell').hidden=false;
            if(!quiet && owner && owner.isConnected) owner.focus({preventScroll:true});
            owner=null;
            safe(old.onClose,quiet);
            if(!quiet) ctx.changed();
        }
        function toggle() {
            if(state==='offline')openSignal();
            else if(state==='error') {
                if(!item.live && lastSec>0)resume=lastSec;
                attempt=0;renew();openSignal();
            }
            else if(player.toggle()===false)ctx.toast(t('No disponible'));
            reveal();
        }
        function dismiss() {
            cancelHold();mode='';drawer.className='';box.classList.remove('with-drawer');
            entries=[];drawer.textContent='';drawer.hidden=true;
            picture.hidden=false;page=-1;tick();
            ($('pause').hidden?$('leave'):$('pause')).focus();
            reveal();
        }
        function entryAt(i) {
            if(Array.isArray(entries))return entries[i];
            const channel=entries.at(i);
            if(!channel)return null;
            return Object.assign({},channel,{open:()=>changeChannel(channel)});
        }
        function changeChannel(channel) {
            if(!channel) {ctx.toast(t('No disponible'));return;}
            if(channel.current) {
                if(!drawer.hidden)dismiss();else reveal();
                if(state==='error'||state==='offline')toggle();
                return;
            }
            // play() will close the previous source only when the new one is valid.
            if(!drawer.hidden)dismiss();
            safe(channel.open);
        }
        function draw() {
            if(mode==='channels')return drawChannels();
            if(mode==='tiles')return drawTiles();
            const first=Math.floor(index/6)*6;
            if (page!==first) {
                page=first;drawer.textContent='';
                const head=document.createElement('h2');
                head.textContent=title;
                const b=document.createElement('button');b.textContent='×';b.onclick=dismiss;b.setAttribute('aria-label',t('Volver'));
                head.appendChild(b);drawer.appendChild(head);
                const rows=[];
                for(let i=first;i<Math.min(entries.length,first+6);i++){
                    const opt=entryAt(i);
                    if(!opt){dismiss();ctx.toast(t('No disponible'));return;}
                    rows.push(opt);
                }
                rows.forEach((entry,n)=>{
                    const row=document.createElement('button'); row.className='drawer-item';
                    if(entry.image && /^(https:|blob:|media\/)/.test(entry.image)){
                        const logo=document.createElement('img');logo.src=entry.image;logo.alt='';row.appendChild(logo);
                    }
                    const body=document.createElement('span');
                    body.textContent=(entry.current?'▮▏  ':'')+entry.title;
                    if(entry.subtitle) {
                        const sub=document.createElement('small');sub.textContent=entry.subtitle;body.appendChild(sub);
                    }
                    row.appendChild(body);
                    row.onclick=()=>{index=n+first;entry.open();};
                    drawer.appendChild(row);
                });
                const footer=document.createElement('small');
                footer.textContent=(first+1)+'–'+Math.min(first+6,entries.length)+' / '+entries.length;drawer.appendChild(footer);
            }
            const rows=drawer.querySelectorAll('.drawer-item');
            if(rows[index-first]) rows[index-first].focus({preventScroll:true});
        }
        function menu(label,items,n=0,kind='options') {
            if (!items.length) {ctx.toast(t('No disponible'));return;}
            cancelHold();mode=kind;drawer.className='osd-'+mode;box.classList.add('with-drawer');
            title=label;entries=items;index=Math.max(n,0);page=-1;
            drawer.hidden=false;picture.hidden=true;clearTimeout(hide);draw();
        }
        function cancelZap(){
            clearTimeout(zapTimer);
            zapIndex=-1;digits='';numbered=null;
            box.classList.remove('pending-zap');
            label(zapTitle,'');label(zapInfo,'');
        }
        function tuneIndex(list,n){
            cancelZap();
            if(!item||document.hidden||item.channelList!==list)return;
            changeChannel(list.at(n));
            lastZap=Date.now();
        }
        const zapLabel=make('div','osd-zapping');
        const zapTitle=make('span',''),zapInfo=make('small','');
        zapLabel.setAttribute('role','status');zapLabel.append(zapTitle,zapInfo);box.append(zapLabel);
        function previewZap(position,channel,confirm){
            label(zapTitle,position+'   ·   '+(channel?channel.title:t('Sin resultados'))+(confirm&&channel?'   ·   OK':''));
            label(zapInfo,channel&&channel.programme?
                channel.programme+(channel.remaining?'   ·   '+channel.remaining:''):'');
            box.classList.add('pending-zap');
        }
        // Positions refer to the current channel order, not provider IDs. Typing
        // never opens a signal. Only OK can tune, and expiry leaves playback intact.
        function numberKey(digit){
            const list=item.channelList;
            if(zapIndex>=0)cancelZap();
            clearTimeout(zapTimer);
            if(digits.length>=Math.max(3,String(list.length).length))digits='';
            digits+=digit;
            const pos=Number(digits)-1;
            numbered=pos>=0&&pos<list.length?list.at(pos):null;
            previewZap(digits,numbered,true);
            zapTimer=setTimeout(cancelZap,4000);
        }
        function channels(dir=0,repeat=false) {
            const list=item.channelList;
            if(!list||!list.length){reveal();return;}
            if(!dir)return showGroup(0);
            const pos=zapIndex>=0?zapIndex:list.index;
            const n=(pos+dir+list.length)%list.length;
            // First press tunes immediately. During a burst only the final choice opens a decoder.
            if(!repeat && zapIndex<0 && Date.now()-lastZap>=300)return tuneIndex(list,n);
            clearTimeout(zapTimer);
            zapIndex=n;
            const target=list.at(n);
            if(target)previewZap(n+1,target,false);
            zapTimer=setTimeout(()=>tuneIndex(list,n),120);
        }
        function cancelHold(){clearTimeout(hold);hold=null;}
        function showGroup(n,keep=false,offset=0){
            const list=item.channelGroup?item.channelGroup(groups[n]):item.channelList;
            if(!list){dismiss();ctx.toast(t('No disponible'));return;}
            group=n;tabFocus=!list.length;
            if(!list.length){
                cancelHold();entries=list;page=-1;index=0;mode='channels';drawChannels();
                return;
            }
            const target=keep?index:Math.max(0,list.index)+offset;
            menu(t('Canales'),list,Math.min(list.length-1,Math.max(0,target)),'channels');
        }
        function showNext(channel){
            const footer=drawer.querySelector('.osd-follow');
            if(!footer)return;
            label(footer.firstChild,channel&&channel.nextTitle?t('A continuación')+(channel.nextTime?'   ·   '+channel.nextTime:''):'');
            label(footer.lastChild,channel&&channel.nextTitle||'');
        }
        function updateRow(row,entry,n){
            const head=row.querySelector('span');
            label(head.firstChild,(entry.favorite?'★  ':'')+entry.title);
            label(head.lastChild,entry.remaining||'');
            label(row.querySelector('strong'),entry.programme||entry.subtitle||t('En directo'));
            const indicator=row.querySelector('i');
            indicator.hidden=entry.progress==null;
            indicator.firstChild.style.width=Math.max(0,Math.min(100,(entry.progress||0)*100))+'%';
            const badge=row.querySelector('.osd-logo');
            if(badge.dataset.url!==(entry.image||'')){
                badge.dataset.url=entry.image||'';
                badge.textContent=String(n+1);
                if(entry.image&&/^(https:|blob:|media\/)/.test(entry.image)){
                    const img=make('img','');img.alt='';img.referrerPolicy='no-referrer';
                    img.onerror=()=>{if(badge.firstChild===img)badge.textContent=String(n+1);};
                    badge.textContent='';badge.append(img);img.src=entry.image;
                }
            }
            row.classList.toggle('on-air',!!entry.current);
            if(entry.current)row.setAttribute('aria-current','true');else row.removeAttribute('aria-current');
        }
        function refreshChannels(){
            const rows=drawer.querySelectorAll('.osd-channel');
            for(let i=0;i<rows.length;i++){
                const e=entries.at(page+i);
                if(!e){dismiss();ctx.toast(t('No disponible'));return;}
                updateRow(rows[i],e,page+i);
                if(page+i===index)showNext(e);
            }
        }
        function drawChannels(){
            const first=Math.floor(index/6)*6;
            if(first!==page){
                page=first;drawer.textContent='';
                const head=make('h2','',t('Canales'));
                const prev=item.previousChannel&&item.previousChannel();
                if(prev){
                    const b=make('button','osd-prev',t('Canal anterior'));
                    b.onclick=()=>changeChannel(prev);head.append(b);
                }
                const close=make('button','osd-x','×');close.onclick=dismiss;close.setAttribute('aria-label',t('Volver'));
                head.append(close);drawer.append(head);
                const count=make('p','osd-count',group===0?item.groupTitle||t('Lista'):t(group===1?'Favoritos':'Recientes'));
                count.append(make('span','',entries.length?(first+1)+'–'+Math.min(first+6,entries.length)+' / '+entries.length:''));
                drawer.append(count);
                const tabs=make('div','osd-tabs');
                ['Lista','★ Favoritos','Recientes'].forEach((caption,n)=>{
                    const b=make('button',group===n?'chosen':'',n===1?'★ '+t('Favoritos'):t(caption));
                    b.onclick=()=>showGroup(n);tabs.append(b);
                });
                drawer.append(tabs);
                for(let i=first;i<Math.min(entries.length,first+6);i++){
                    const row=make('button','osd-channel'),head=make('span',''),bar=make('i','');
                    head.append(make('b',''),make('em',''));bar.append(make('div',''));
                    row.append(make('div','osd-logo'),head,make('strong',''),bar);
                    row.onclick=()=>{const channel=entryAt(i);if(channel)channel.open();};
                    drawer.append(row);
                }
                const tail=make('div','osd-follow');tail.append(make('span',''),make('strong',''));
                drawer.append(tail,make('p','osd-help',t('OK para ver  ·  Mantén OK para favoritos')));
                if(!entries.length)drawer.append(make('p','osd-empty',t('Sin resultados')));
                refreshChannels();
                if(drawer.hidden)return;
            }
            const active=tabFocus?drawer.querySelector('.chosen'):drawer.querySelectorAll('.osd-channel')[index-first];
            if(active)active.focus({preventScroll:true});
            showNext(!tabFocus&&entries.at(index));
        }
        function channelKey(k,e){
            if(k==='Back')return dismiss();
            if(k==='PreviousChannel'&&item.previousChannel)return changeChannel(item.previousChannel());
            if(k==='Left'||k==='Right'){
                if(k==='Left'&&!tabFocus)return dismiss();
                if(k==='Left'&&group===0)return dismiss();
                return showGroup((group+(k==='Left'?-1:1)+3)%3);
            }
            if(k==='OK'){
                if(tabFocus){
                    const prev=drawer.querySelector('.osd-prev');
                    if(prev&&prev===document.activeElement)return prev.click();
                    if(entries.length){tabFocus=false;drawChannels();}
                    return;
                }
                if(hold||e&&e.repeat)return;
                const current=entryAt(index);
                if(!current)return dismiss();
                if(!e||!current.toggleFavorite)return current.open();
                hold=setTimeout(()=>{
                    hold=null;
                    if(document.hidden||mode!=='channels')return;
                    const entry=entryAt(index);
                    if(!entry)return dismiss();
                    ctx.toast(t(entry.toggleFavorite()?'Añadido a favoritos':'Eliminado de favoritos'));
                    if(group===1)showGroup(1,true);else refreshChannels();
                },650);
                return;
            }
            if(tabFocus){
                const prev=drawer.querySelector('.osd-prev');
                if(k==='Up'&&prev)return prev.focus({preventScroll:true});
                if(k==='Down'&&prev&&prev===document.activeElement)return drawChannels();
            }
            if(!entries.length)return;
            if(k==='Up'&&!index){tabFocus=true;}
            else if(k==='Down'&&tabFocus)tabFocus=false;
            else if(['Down','Up','ChannelUp','ChannelDown'].includes(k)){
                tabFocus=false;
                index=Math.min(entries.length-1,Math.max(0,index+({Up:-1,Down:1,ChannelUp:-6,ChannelDown:6}[k]||0)));
            }
            drawChannels();
        }
        const trackName=type=>t(type==='AUDIO'?'Audio':'Subtítulos');
        function trackLists(){
            const tracks={AUDIO:player.tracks('AUDIO'),TEXT:player.tracks('TEXT')};
            if(tracks.TEXT.length)tracks.TEXT.unshift({id:-1,label:t('Desactivado'),current:!tracks.TEXT.some(c=>c.current)});
            return tracks;
        }
        function refreshTracks(){
            trackPoll=Date.now()+2000;
            const lists=trackLists(),stamp=JSON.stringify(lists);
            if(trackSnapshot===stamp)return;
            // AVPlay can add, remove or re-index tracks after initial preparation.
            if(mode==='tiles')controls(lists);
            else if(lists[mode]&&lists[mode].length)pickTrack(mode,lists,entries[index].id);
            else controls(lists);
        }
        function selectTrack(type,choice){
            if(!player.tracks(type).some(row=>choice.id===-1||row.id===choice.id&&row.label===choice.label)){
                ctx.toast(t('No disponible'));refreshTracks();return;
            }
            if(player.track(type,choice.id))remember(type,choice.id===-1?-1:{id:choice.id,label:choice.label.slice(0,48)});
            else ctx.toast(t('No disponible'));
            dismiss();
        }
        function pickTrack(type,lists,highlight){
            trackPoll=Date.now()+2000;trackSnapshot=JSON.stringify(lists);
            const choices=lists[type];
            const selected=choices.find(c=>c.id===highlight)||choices.find(c=>c.current);
            menu(trackName(type),choices.map(choice=>({
                id:choice.id,
                title:(choice.current?'✓   ':'')+choice.label+
                    (choices.some(c=>c.id!==choice.id&&c.label===choice.label)?'   ·   '+(choice.id+1):''),
                open:()=>selectTrack(type,choice)
            })),Math.max(0,choices.indexOf(selected)),type);
        }
        function controls(lists=trackLists()){
            trackPoll=Date.now()+2000;trackSnapshot=JSON.stringify(lists);
            const options=[];
            for(const type of ['AUDIO','TEXT']){
                const name=trackName(type),choices=lists[type];
                const ready=!!choices.length;
                const selected=choices.find(c=>c.current);
                options.push({title:name,disabled:!ready,subtitle:!ready?t('No disponible'):selected?selected.label:t('Automática'),
                    open:()=>pickTrack(type,lists)});
            }
            options.push({title:t('Imagen'),subtitle:t(fill?'Rellenar':'Ajustar'),open:()=>{
                if(player.picture(!fill)){fill=!fill;remember('fill',fill);}else ctx.toast(t('No disponible'));dismiss();
            }});
            options.push({title:t('Más'),subtitle:t('Señal y reproducción'),open:more});
            if(options[tile].disabled)tile=options.findIndex(option=>!option.disabled);
            menu(t('Reproducción'),options,tile,'tiles');
        }
        function drawTiles(){
            if(page===-1){
                page=0;drawer.textContent='';
                const bar=make('h2','');
                const badge=$('channelBadge');
                if(!badge.hidden){const img=make('img','');img.alt='';img.src=badge.src;bar.append(img);}
                const back=make('button','',t('Volver'));back.onclick=dismiss;
                bar.append(make('span','',$('now').textContent),back);
                drawer.append(bar);
                const buttons=make('div','osd-buttons');
                const paths=['M3 9H7L12 5V19L7 15H3ZM16 8Q20 12 16 16M19 5Q25 12 19 19','M2 5H22V19H2ZM6 12H10M14 12H18M6 15H15','M2 5H22V19H2ZM6 15L10 11M14 13L18 9','M4 12H5M11 12H12M18 12H19'];
                entries.forEach((opt,i)=>{
                    const b=make('button','osd-tile');
                    b.innerHTML='<svg viewBox="0 0 24 24" aria-hidden="true"><path d="'+paths[i]+'"/></svg>';
                    const caption=make('span','',opt.title);
                    caption.append(make('small','',opt.subtitle));b.append(caption);b.disabled=!!opt.disabled;
                    b.onclick=()=>{tile=i;opt.open();};buttons.append(b);
                });
                drawer.append(buttons);
            }
            drawer.querySelectorAll('.osd-tile')[tile].focus({preventScroll:true});
        }
        function tileKey(k){
            if(k==='Back'||k==='Down')return dismiss();
            if(k==='OK')return entries[tile].open();
            if(k!=='Left'&&k!=='Right')return;
            const step=k==='Right'?1:-1;
            let next=tile+step;
            while(entries[next]&&entries[next].disabled)next+=step;
            if(entries[next]){tile=index=next;drawTiles();}
        }
        function more() {
            const result=[];
            if(item.live&&(state==='playing'||state==='paused'))result.push({title:t(state==='playing'?'Pausa':'Reproducir'),open:()=>{
                dismiss();toggle();
            }});
            const prev=item.previousChannel&&item.previousChannel();
            if(prev)result.push({title:t('Canal anterior'),subtitle:prev.title,open:()=>changeChannel(prev)});
            const range=item.live&&player.liveWindow&&player.liveWindow();
            if(range)result.push({title:t('Volver al directo'),open:()=>{seek(Infinity);dismiss();}});
            if(range||(!item.live && (player.progress()||{}).duration)) {
                for(const delta of [-30,30]) result.push({title:(delta>0?'+':'')+delta+' s',open:()=>{seek(delta);dismiss();}});
            }
            if(item.live && streams.length>1) result.push({title:t('Cambiar señal'),subtitle:(attempt+1)+' / '+streams.length,open:()=>{
                attempt=(attempt+1)%streams.length;
                if(hint>0)saveSignal(-1);
                renew();resetClock();dismiss();openSignal();
            }});
            if(item.live&&hint>0)result.push({title:t('Olvidar señal preferida'),open:()=>{
                saveSignal(-1);learned=true;dismiss();
            }});
            result.push({title:t('Temporizador'),open:()=>menu(t('Temporizador'),[0,15,30,60,90].map(minutes=>({
                title:minutes?minutes+' min':t('Desactivado'),open:()=>{
                    clearTimeout(snooze);if(minutes)snooze=setTimeout(()=>close(),minutes*60000);dismiss();
                }
            })))});
            if(player.information) {
                const data=player.information();
                if(data)result.push({title:t('Información técnica'),subtitle:data,open:dismiss});
            }
            result.push({title:t('Volver'),open:dismiss});
            menu(t('Más'),result);
        }
        function seek(delta) {
            const now=player.progress();
            let target=now&&now.seconds+delta;
            if(delta===Infinity&&item.live&&player.liveWindow)target=(player.liveWindow()||{}).end;
            if(!now||!Number.isFinite(target)||!player.seek(target,item.live))ctx.toast(t('No disponible'));
            else resetClock();
            reveal();
        }
        function hideInfo(){
            clearTimeout(hide);
            picture.classList.add('quiet');
        }
        function infoPress(e){
            if(hold||e&&e.repeat)return;
            const list=item.channelList;
            const row=list&&list.at(list.index);
            if(!e||!row||!row.toggleFavorite)return picture.classList.contains('quiet')?reveal():hideInfo();
            // Hold the current visibility until release, even at the auto-hide boundary.
            clearTimeout(hide);
            hold=setTimeout(()=>{
                hold=null;
                if(!item||document.hidden||item.channelList!==list||!drawer.hidden)return;
                const current=list.at(list.index);
                if(current&&current.current&&current.toggleFavorite)
                    ctx.toast(t(current.toggleFavorite()?'Añadido a favoritos':'Eliminado de favoritos'));
                reveal();
            },650);
        }
        function key(k,e) {
            if(e&&e.type==='keyup'){
                if(k==='OK'&&hold){
                    cancelHold();
                    if(drawer.hidden)return picture.classList.contains('quiet')?reveal():hideInfo();
                    const entry=entryAt(index);if(entry)entry.open();else dismiss();
                }
                return;
            }
            if(k!=='OK'&&hold){cancelHold();if(drawer.hidden&&!picture.classList.contains('quiet'))reveal();}
            if(/^\d$/.test(k)&&drawer.hidden&&item.channelList&&item.channelList.length){
                if(!e||!e.repeat)numberKey(k);
                return;
            }
            if(digits){
                const candidate=numbered;
                cancelZap();
                if(k==='OK'){
                    if(candidate&&!document.hidden)changeChannel(candidate);
                    return;
                }
                if(k==='Back')return;
            }
            if(zapIndex>=0&&k!=='ChannelUp'&&k!=='ChannelDown'){
                if(k==='OK')return tuneIndex(item.channelList,zapIndex);
                cancelZap();
                if(k==='Back')return;
            }
            if(!drawer.hidden) {
                if(k==='Stop')return close();
                if(mode==='channels')return channelKey(k,e);
                if(mode==='tiles')return tileKey(k);
                if(k==='Back'||k==='Left')return controls();
                if(k==='OK'){const action=entryAt(index);if(action)action.open();else dismiss();}
                else {
                    index=Math.min(entries.length-1,Math.max(0,index+({Up:-1,Down:1,ChannelUp:-6,ChannelDown:6}[k]||0)));
                    draw();
                }
                return;
            }
            if(k==='Back'&&item.live&&state==='playing'&&!picture.classList.contains('quiet'))return hideInfo();
            if(k==='Back'||k==='Stop')return close();
            if(k==='PreviousChannel'&&item.previousChannel)return changeChannel(item.previousChannel());
            if(k==='ChannelUp'||k==='ChannelDown')return channels(k==='ChannelUp'?1:-1,e&&e.repeat);
            if(k==='Right'&&item.channelList&&item.channelList.length)return channels();
            if((k==='Up'||k==='Down')&&item.channelList&&item.channelList.length)
                return showGroup(0,false,k==='Up'?-1:1);
            if(k==='Menu'||k==='Left'&&!picture.classList.contains('quiet'))return controls();
            if(k==='Rewind'||k==='FastForward')return seek(k==='Rewind'?-15:15);
            if(k==='Toggle'||k==='Play'&&state==='paused'||k==='Pause'&&state==='playing')return toggle();
            if(k==='OK'&&item.live&&state==='playing')return infoPress(e);
            if(k==='OK'&&!picture.classList.contains('quiet')){
                if(state==='loading'&&document.activeElement!==$('leave'))return;
                if(document.activeElement===$('leave'))return close();
                return toggle();
            }
            if(k==='Up') $('leave').focus();
            else if(!$('pause').hidden) $('pause').focus();
            tick();reveal();
        }
        picture.onclick=event=>{if(item&&!event.target.closest('button'))reveal();};
        picture.onmousemove=()=>{if(item&&picture.classList.contains('quiet'))reveal();};
        const extra=$('extra')||document.createElement('button');extra.id='extra';extra.textContent='•••';
        extra.onclick=()=>controls();extra.setAttribute('aria-label',t('Reproducción'));
        const list=$('chList')||document.createElement('button');list.id='chList';list.textContent='☷';
        list.setAttribute('aria-label',t('Canales'));list.onclick=()=>channels();
        const actions=make('div','osd-actions');actions.append(extra,list);picture.append(actions);
        return {play,
            close,key,active:()=>!!item,live:()=>!!item&&item.live};
    };
})(window);
