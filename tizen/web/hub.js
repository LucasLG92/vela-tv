(function(w){
    'use strict';
    const $=id=>document.getElementById(id);
    const films=w.VELA_FILMS,clip='media/demo.mp4',device=w.VelaDevice;
    let ctx,pane,active,section,generation=0,layer=null;
    let weatherCache,request;
    const positions=new Map();
    const t=s=>ctx.t(s);
    function element(type,cls,text) {
        const node=document.createElement(type);
        node.className=cls||'';
        if(text!=null)node.textContent=text;
        return node;
    }
    function button(text,run,cls='pill') {
        const b=element('button',cls,text);
        b.onclick=run;
        return b;
    }
    function focus(b) {
        if(b&&b.isConnected)b.focus({preventScroll:true});
    }
    function image(url) {
        const img=element('img');img.alt='';img.referrerPolicy='no-referrer';
        if(typeof url==='string' && /^(icon\.png$|media\/|https:|blob:|file:|data:image\/)/i.test(url))img.src=url;
        img.onerror=()=>{img.hidden=true;};
        return img;
    }
    const saved=()=>ctx.get('saved',[]);
    const actions=(...buttons)=>{const a=element('div','actions');a.append(...buttons);return a;};
    function close(){
        if(!layer)return;
        const old=layer;layer=null;
        $('dialog').textContent='';$('dialog').hidden=true;$('shell').removeAttribute('aria-hidden');
        if(old.el&&old.el.isConnected)focus(old.el);
        else if(active) active.focus();
        if(active&&active.updateStatus)active.updateStatus();
    }
    function popup(title,body,options) {
        const el=layer?layer.el:document.activeElement;
        const box=element('div','box'),content=element('div','popupContent');
        const head=element('h2','',title);head.id='dialogTitle';content.append(head);
        if(body)content.append(element('p','',body));
        const dlg=$('dialog');dlg.textContent='';dlg.className=options.input?'entry':'';
        if(options.poster){const art=image(options.poster);art.className='art';box.append(art);}
        box.append(content);
        if(options.input)content.append(options.input);
        const buttons=options.buttons.slice();
        buttons.push(button(t('Volver'),close));
        content.append(actions(...buttons));dlg.append(box);
        layer={el,buttons:options.input?[options.input,...buttons]:buttons};
        dlg.hidden=false; focus(layer.buttons[0]);
        $('shell').setAttribute('aria-hidden','true');
    }
    function input(title,description,value,submit,kind='text',limit=96) {
        const field=element('input');
        field.autocomplete='off';field.spellcheck=false;field.type=kind;field.maxLength=limit;
        field.value=value;field.setAttribute('aria-label',title);
        const accept=button(t('Aceptar'),()=>{
            const val=field.value.trim();
            if(!val || val.length>limit){ctx.toast(t('Revisa el valor'));focus(field);return;}
            if(submit(val)===false){focus(field);return;}
            if(layer&&layer.buttons[0]===field) close();
        });
        field.onkeydown=e=>{
            if(e.isComposing)return;
            if([13,40,65376,9,10009,27].includes(e.keyCode)){
                e.preventDefault();e.stopPropagation();
                if([10009,27].includes(e.keyCode))close();else focus(accept);
            }
        };
        popup(title,description,{input:field,buttons:[accept]});
    }
    function url(){
        input(t('Abrir emisión'),t('Enlace directo HTTPS público a un vídeo MP4 o HLS. No uses contraseñas.'),'',value=>{
            let u;
            try{u=new URL(value);}catch(_){}
            if(!u||!w.VelaLive.publicURL(value)||u.protocol!=='https:'||u.username||u.password||/\.(m3u|xml|json)$/i.test(u.pathname)||
              /[?&](username|password|token|key|auth)=/i.test(u.search)){
                ctx.toast(t('Revisa el enlace HTTPS'));return false;
            }
            close();ctx.play({url:u.href,title:t('Emisión externa')});
        },'url',1800);
    }
    function demo(){
        close();
        const c=ctx;
        ctx.play({url:clip,title:'Sintel',subtitle:'Blender Foundation · HD',start:c.get('clip',0),
            onProgress:(sec,d)=>{if(sec<d-1){c.set('clip',Math.floor(sec));c.changed();}},
            onEnd:()=>{c.set('clip',0);c.changed();}});
    }
    function details(f){
        const ids=saved(),exists=ids.includes(f.id);
        const star=button(t(exists?'Quitar de mi lista':'Guardar'),()=>{
            ctx.set('saved',exists?ids.filter(id=>id!==f.id):ids.concat(f.id));
            close();ctx.changed();
            if(section==='fav')ctx.go('fav',{replace:true});
            ctx.toast(t(exists?'Eliminado de mi lista':'Guardado'));
        });
        popup(f.title,[f.year,t(f.genre),f.id===6?t('Fragmento local · 40 s · Sin sonido'):t('Ficha de muestra · Vídeo no incluido')].join(' · ')+
            '\n'+t(f.description),{poster:'media/p'+f.id+'.jpg',buttons:f.id===6?[button(t('Ver prueba'),demo),star]:[star]});
    }
    function remaining(item) {
        if(item.nextEpisode)return t('Siguiente episodio');
        if(!item.secondsLeft)return '';
        if(item.secondsLeft<60)return Math.ceil(item.secondsLeft)+' s';
        const minutes=Math.ceil(item.secondsLeft/60);
        return ((minutes>=60?Math.floor(minutes/60)+' h ':'')+(minutes%60?minutes%60+' min':'')).trim();
    }
    function mediaLine(item){
        if(!item.metadata)return item.subtitle||'';
        return [item.service,item.metadata,item.episodeTitle].filter(Boolean).join('   ·   ');
    }
    function movie(f){
        return {id:'sample-'+f.id,title:f.title,subtitle:f.year+'  ·  '+t(f.genre),image:'media/p'+f.id+'.jpg',saved:saved().includes(f.id),
            description:t(f.description),landscape:f.id===6?'media/sintel.jpg':'',open:()=>details(f),sample:true};
    }
    // The row editor and Home share the same ordering. Never store artwork, actions or server ids.
    function shelves(preview=false,draft=null){
        const groups=[],lite=ctx.lite(),editing=!!draft;
        const get=(k,d)=>draft && Object.prototype.hasOwnProperty.call(draft,k)?draft[k]:ctx.get(k,d);
        const merge=get('mergeResume',true);
        if(!lite&&get('libRows',true)){
            const library=w.VelaLibrary.home(preview,{includeHiddenResume:editing});
            const resume=[];
            for(const r of library){
                if(r.section==='resume'){
                    const service=r.items[0]&&r.items[0].service;
                    if(service&&!get('resume'+service,true))continue;
                    if(merge){resume.push(r.items);continue;}
                }
                groups.push(r);
            }
            if(resume.length){
                // Providers order their own queues. Interleave them without guessing viewing timestamps.
                const items=[],count=Math.max(...resume.map(list=>list.length));
                for(let i=0;i<count;i++)for(const list of resume)if(list[i])items.push(list[i]);
                groups.unshift({id:'continue',title:t('Seguir viendo'),section:'resume',items});
            }
        }
        if(!lite&&get('tvRows',true))groups.push(...w.VelaLive.home(draft));
        if(get('inputRows',true)){
            const inputs=device.home();
            if(inputs.length)groups.push({id:'inputs',title:t('Entradas HDMI'),items:inputs,compact:true});
        }
        if(get('appRows',true)){
            const pins=device.pins();
            if(pins.length)groups.push({id:'apps',title:t('Aplicaciones'),items:pins,compact:true});
        }
        if(!lite&&get('samples',!ctx.native)){
            const sec=ctx.get('clip',0);
            if(sec>0&&sec<39&&!groups.length){
                const item=movie(films[0]);
                Object.assign(item,{landscape:'media/sintel.jpg',progress:sec/40,secondsLeft:40-sec,
                    subtitle:t('Fragmento local · 40 s · Sin sonido'),play:demo});
                groups.push({id:'demo-resume',title:t('Seguir viendo'),section:'resume',items:[item]});
            }
            groups.push({id:'demo',title:t('Cortos de Blender'),items:films.map(movie),sample:true});
        }
        const data=get('shelves',{}),limit=get('performance')==='eco'?12:30;
        return groups.map((r,i)=>{
            const key=r.id||r.title,pref=data[key]||{};
            return {key,title:pref.label||r.title,hidden:!!pref.hidden,live:r.section==='live',
                resume:r.section==='resume',compact:pref.small==null?!!r.compact:!!pref.small,order:pref.order==null?i:pref.order,
                sample:r.sample,items:(r.items||[]).filter(Boolean).slice(0,limit)};
        }).filter(r=>r.items.length).sort((a,b)=>a.order-b.order);
    }
    function home(fav,restore){
        let rows=[],ri=-1,ci=0,first=0,top=[],cells=[],heading,hero,strip;
        let sample=false,hold=null,rotator=false,heroIndex=0,artTimer,artGeneration=0,queue;
        let launch=0,pending=false,minute=-1;
        const rowFocus=new Map();
        function rememberRow(){
            if(ri>=0&&rows[ri])rowFocus.set(rows[ri].key||rows[ri].title,{id:identity(rows[ri].items[ci]),ci});
        }
        function changeRow(index){
            rememberRow();
            if(index<0||rotator&&index===0){ri=-1;ci=0;refresh();return;}
            ri=index;
            const r=rows[ri],last=rowFocus.get(r.key||r.title);
            ci=last?locate(r.items,last.id,last.ci):0;
            render();select();
        }
        const identity=item=>item&&(item.id!=null?String(item.id):[item.service,item.title,item.subtitle].join('|'));
        function stopPlay(){
            launch++;pending=false;
            if(w.VelaLibrary.cancelQuickPlay)w.VelaLibrary.cancelQuickPlay();
        }
        function locate(items,id,fallback){
            const i=id==null?-1:items.findIndex(v=>identity(v)===id);
            return i<0?Math.max(0,Math.min(fallback,items.length-1)):i;
        }
        function releaseArt() {
            clearTimeout(artTimer);artGeneration++;
            w.VelaLibrary.clearBackdrop();
        }
        function paint(item){
            const art=pane.querySelector('.focusArt');
            if(!art)return;
            clearTimeout(artTimer);
            const ticket=++artGeneration;
            art.classList.remove('panorama');
            art.hidden=!item.image;
            if(item.image && item.image!==art.getAttribute('src'))art.src=item.image;
            else if(!item.image)art.removeAttribute('src');
            if(item.landscape&&item.sample){
                releaseArt();art.classList.add('panorama');art.hidden=false;art.src=item.landscape;return;
            }
            if(!item.loadBackdrop || ctx.get('performance')==='eco'){releaseArt();return;}
            artTimer=setTimeout(async()=>{
                if(ticket!==artGeneration||!art.isConnected||document.hidden||$('shell').classList.contains('open'))return;
                let url;
                try {url=await item.loadBackdrop();}catch(_){return;}
                if(ticket!==artGeneration||!art.isConnected||!url||!url.startsWith('blob:'))return;
                art.classList.add('panorama');art.hidden=false;art.src=url;
            },180);
        }
        function rememberFeatured(){
            const item=rows[0].items[heroIndex];
            positions.set(section,{featured:heroIndex,id:identity(item)});
            return item;
        }
        function openFeatured(){
            if(pending)return;
            const item=rememberFeatured();
            if(!item.play)return item.open();
            playNow(item,top[0],item.play);
        }
        function playNow(item,button,play){
            if(pending)return;
            const attempt=++launch;
            pending=true;
            Promise.resolve(play()).catch(()=>false).then(ok=>{
                if(attempt!==launch)return;
                pending=false;
                if(ok===false&&button.isConnected&&document.activeElement===button)item.open();
            });
        }
        function headingFor(r,i){
            const heading=$('heading');
            heading.textContent=r.title;
            if(r.items.length<2)return;
            const marks=element('span','steps');
            marks.setAttribute('aria-hidden','true');
            const start=Math.min(Math.max(0,i-2),Math.max(0,r.items.length-5));
            for(let n=start;n<Math.min(start+5,r.items.length);n++)
                marks.append(element('i',n===i?'on':''));
            heading.append(marks);
        }
        function feature(){
            const r=rows[0],item=r.items[heroIndex];
            stopPlay();
            headingFor(r,heroIndex);
            hero.classList.add('featured');
            hero.querySelector('.kind').textContent='';
            top[0].textContent=item.play?'▶   '+t(item.nextEpisode?'Reproducir':'Continuar'):t('Abrir');
            hero.querySelector('h1').textContent=item.title;
            hero.querySelector('p').textContent=mediaLine(item);
            paint(item);
            let line=hero.querySelector('.resumeProgress');
            if(!line){line=element('div','resumeProgress');hero.querySelector('.actions').append(line);}
            line.textContent='';
            if(item.progress>0){
                const track=element('span'),bar=element('i');
                bar.style.width=Math.min(100,item.progress*100)+'%';
                track.append(bar);line.append(track);
            }
            line.append(element('strong','',remaining(item)));
            queue.textContent='';
            const count=r.items.length;
            for(let d=1;d<=Math.min(count-1,3);d++){
                const index=(heroIndex+d)%count,next=r.items[index];
                const b=button('',()=>{heroIndex=index;feature();focus(top[0]);},'upNext');
                b.setAttribute('aria-label',next.title);
                if(next.image)b.append(image(next.image));
                else b.append(element('span','ellipsis',next.title));
                b.append(element('small','',next.service||''),element('small','',remaining(next)));
                if(next.progress>0){const line=element('i');line.style.width=(next.progress*100)+'%';b.append(line);}
                queue.append(b);
            }
        }
        function cancelHold(){if(hold)clearTimeout(hold.timer);hold=null;}
        function confirmWatched(item){
            const account=ctx;
            const detail=item.play?[button(t('Ver ficha'),()=>{
                close();if(rotator&&ri<0)rememberFeatured();item.open();
            })]:[];
            popup(item.title,item.subtitle,{buttons:[button(t('Marcar como visto'),async()=>{
                close();
                const ok=await item.markWatched().catch(()=>false);
                if(ctx===account)ctx.toast(t(ok?'Marcado como visto':'No se pudo marcar como visto'));
            }),...detail]});
        }
        function makeHero(){
            queue=null;
            $('heading').textContent=t(ctx.labels[section]);
            hero=element('section','hero');
            let a,b,meta;
            const cover=rows.find(r=>!r.sample);
            const firstItem=cover&&cover.items[0];
            const library=firstItem&&!fav&&!ctx.lite();
            const hdmi=ctx.lite()&&!fav&&rows.find(r=>r.key==='inputs'&&r.items.length===1);
            rotator=!!(library && rows[0].resume);
            if(rotator)heroIndex=Math.min(heroIndex,rows[0].items.length-1);
            sample=!library&&!fav&&!ctx.lite()&&rows.some(r=>r.sample);
            $('shell').className=sample?'home':'';
            if(sample){
                hero.append(element('div','kind','Blender Foundation'),element('h1','','Sintel'));
                meta=t('Fragmento')+'  ·  40 s  ·  HD  ·  '+t('Sin sonido');
                a=button('▶   '+t(ctx.get('clip',0)?'Continuar':'Reproducir prueba'),demo);
                b=button(t('Abrir emisión'),url);
                const art=image('');art.hidden=true;art.className='focusArt';pane.append(art);
            } else if(hdmi){
                const entry=hdmi.items[0];
                hero.dataset.hdmi=entry.port;
                hero.append(element('div','kind',t('Conectado')),element('h1','ellipsis',entry.title));
                meta=entry.subtitle;
                a=button(t('Entradas HDMI'),entry.open);
                b=button(t('Antena'),()=>ctx.go('antenna'));
            } else if(library) {
                hero.append(element('div','kind',cover.title),element('h1','ellipsis',firstItem.title));
                meta=mediaLine(firstItem);
                const art=image(firstItem.image);
                art.hidden=!firstItem.image;
                art.className='focusArt';pane.append(art);
                a=button(t('Abrir'),()=>firstItem.open());
                b=button(t('Buscar'),()=>ctx.search(''));
            } else {
                const lite=ctx.lite();
                hero.append(element('div','kind',ctx.profileName(ctx.profileId)),element('h1','ellipsis',t(fav?'Tus guardados':lite?'Tu televisión':'Tu biblioteca')));
                meta=t(fav?(rows.length?'Guardados en este perfil':'Guarda títulos desde tu biblioteca o desde Inicio para verlos aquí.'):lite?'Entradas, antena y aplicaciones':'Conecta Plex o Jellyfin y elige qué ver.');
                a=button(t(fav?'Inicio':lite?'Entradas HDMI':'Biblioteca'),()=>ctx.go(fav?'home':lite?'inputs':'library'));
                b=button(t(lite?'Antena':'TV en directo'),()=>ctx.go(lite?'antenna':'live'));
            }
            top=rotator?[a]:[a,b];
            hero.append(element('p','info ellipsis',meta),element('p','heroIntro'),actions(...top));pane.append(hero);
            if(rotator){
                queue=element('section','queue');pane.append(queue);
                a.onclick=openFeatured;
                feature();
            }else if(library)paint(firstItem);
            else releaseArt();
        }
        function render(){
            strip.textContent='';cells=[];
            const currentRow=ri<0?(rotator?1:0):ri;
            strip.classList.toggle('selected',ri>=0);
            const r=rows[currentRow];if(!r)return;
            if(queue)queue.hidden=ri>=0;
            const line=element('div','line');
            heading=element('span','hint');
            line.append(element('h2','ellipsis',r.title),heading,element('span','shelfHint'));strip.append(line);
            const list=element('div','cards'+(r.compact?' compact':''));
            const size=r.compact?5:7;
            first=Math.floor(ci/size)*size;
            r.items.slice(first,first+size).forEach((item,i)=>{
                const b=button('',()=>{
                    ri=currentRow;ci=first+i;select();
                    positions.set(section,{row:r.key||r.title,index:ci,id:identity(item),featuredId:rotator?identity(rows[0].items[heroIndex]):null});
                    item.open();
                },'card');
                b.setAttribute('aria-label',item.title);
                if(item.port)b.dataset.hdmi=item.port;
                if(r.live){
                    b.classList.add('onAir');
                    if(item.programmeArt)b.classList.add('withArt');
                    if(item.image)b.append(image(item.image));
                    const caption=element('span','onAirMeta');
                    caption.append(element('strong','ellipsis',item.title),
                        element('small','ellipsis',item.service||item.subtitle||''));
                    if(item.secondsLeft>0)caption.append(element('small','timeLeft',remaining(item)));
                    b.append(caption);
                    b.setAttribute('aria-label',[item.title,item.subtitle].filter(Boolean).join(' · '));
                }else{
                    b.append(element('span','fallback',item.title));
                    if(item.image)b.append(image(item.image));
                }
                if(!r.live&&!item.port&&r.key!=='apps'){
                    const action=element('span','posterAction ellipsis',t('Ver ficha'));
                    action.setAttribute('aria-hidden','true');b.append(action);
                }
                if(item.saved)b.append(element('span','saved','★'));
                if(r.resume) b.append(element('small','cardService',item.service||''),element('small','cardTime',remaining(item)));
                if(item.progress>0 && item.progress<1){
                    const p=element('i');p.style.width=(item.progress*100)+'%';b.append(p);
                }
                list.append(b);cells.push(b);
            });
            strip.append(list);
            if(rows.length>1){
                const controls=element('div','shelfNav');
                const focusRow=n=>changeRow(Math.max(0,Math.min(rows.length-1,n)));
                const up=button('↑',()=>focusRow(currentRow-1)),down=button('↓',()=>focusRow(currentRow+1));
                up.disabled=currentRow===0;down.disabled=currentRow===rows.length-1;
                controls.append(up,element('span','',(currentRow+1)+' / '+rows.length),down);
                line.append(controls);
            }
            if(r.items.length>size)line.append(button('›',()=>{ri=currentRow;ci=(first+size)%r.items.length;render();select();},'nextpage'));
        }
        function select(){
            if(ri<0){focus(top[ci]||top[0]);return;}
            if(!cells[ci-first])render();
            const r=rows[ri],item=r.items[ci];
            if(queue)queue.hidden=true;
            strip.classList.add('selected');
            focus(cells[ci-first]);
            heading.textContent=(ci+1)+' / '+r.items.length;
            const hint=strip.querySelector('.shelfHint');
            hint.textContent=item.markWatched?t('Mantén OK para marcar como visto'):
                !fav&&item.playFromHome?t('Pulsa Play para reproducir'):'';
            rememberRow();
            if(hero&&!fav&&!ctx.lite()){
                stopPlay();
                const above=ri>0?rows[ri-1].title:t(ctx.labels[section]);
                $('heading').textContent='↑  '+above;
                hero.classList.remove('featured');
                hero.classList.add('browsing');
                hero.querySelector('.actions').hidden=true;
                hero.querySelector('h1').classList.add('ellipsis');
                hero.querySelector('h1').textContent=item.title;
                if(sample)$('shell').classList.remove('home');
                top[0].textContent=t(item.sample?'Ver ficha':'Abrir');
                hero.querySelector('.kind').textContent='';
                hero.querySelector('p').textContent=mediaLine(item);
                hero.querySelector('.heroIntro').textContent=item.description||'';
                top[0].onclick=()=>{
                    positions.set(section,{row:r.key||r.title,index:ci,id:identity(item)});
                    item.open();
                };
                const progress=hero.querySelector('.resumeProgress');
                if(progress)progress.remove();
                paint(item);
            }
        }
        function refresh(){
            if(layer||hold||pending||!pane||$('shell').hidden||document.hidden||$('widgets').contains(document.activeElement))return;
            minute=Math.floor(Date.now()/60000);
            const previous=rows[ri],selected=previous&&previous.items[ci];
            const activeRow=previous&&(previous.key||previous.title);
            const featured=rotator&&ri<0?identity(rows[0].items[heroIndex]):null;
            pane.textContent='';
            rows=fav?[
                {title:t('Biblioteca'),items:w.VelaLibrary.saved()},
                {title:t('Cortos guardados'),items:films.filter(f=>saved().includes(f.id)).map(movie)}
            ].filter(r=>r.items.length):shelves().filter(r=>!r.hidden);
            if(activeRow){
                const found=rows.findIndex(r=>(r.key||r.title)===activeRow);
                if(found>=0){
                    ri=found;ci=locate(rows[ri].items,identity(selected),ci);
                }
            }
            if(featured&&rows[0]&&rows[0].resume)heroIndex=locate(rows[0].items,featured,heroIndex);
            if(restore){
                const prior=positions.get(section);
                if(prior&&prior.featured!=null&&rows.length)heroIndex=locate(rows[0].items,prior.id,prior.featured);
                else if(prior) {
                    ri=rows.findIndex(r=>(r.key||r.title)===prior.row);
                    if(prior.featuredId&&rows[0]&&rows[0].resume)heroIndex=locate(rows[0].items,prior.featuredId,heroIndex);
                    if(ri>=0) ci=locate(rows[ri].items,prior.id,prior.index);
                }
                restore=false;
            }
            ri=Math.min(ri,rows.length-1);
            ci=Math.min(ci,ri<0?1:rows[ri].items.length-1);
            makeHero();
            if(rotator&&ri<=0){ri=-1;ci=0;}
            strip=element('section','shelf');pane.append(strip);render();select();
        }
        refresh();
        return {focus:select,refresh,
            tick(){
                const visible=rows[ri<0?(rotator?1:0):ri];
                if(visible&&visible.live&&minute!==Math.floor(Date.now()/60000))refresh();
            },
            blur(){stopPlay();cancelHold();},
            dispose(){stopPlay();cancelHold();releaseArt();},
            suspend(){stopPlay();cancelHold();releaseArt();},resume:refresh,back(){
            stopPlay();
            cancelHold();
            if($('widgets').contains(document.activeElement)){select();return true;}
            if(ri>=0){changeRow(-1);return true;}return false;
        },key(k,e){
            if(e.type==='keyup') {
                if(k!=='OK'||!hold)return false;
                const current=hold.button;cancelHold();
                if(current===document.activeElement)current.click();
                return true;
            }
            if(!fav&&(k==='Play'||k==='Toggle')&&!$('widgets').contains(document.activeElement)){
                if(pending||hold||e.repeat)return true;
                if(ri<0&&rotator){openFeatured();return true;}
                const row=rows[Math.max(ri,0)],item=row&&row.items[ri<0?0:ci];
                if(ri<0&&ci!==0)return true;
                if(item&&(item.play||item.playFromHome)){
                    if(ri>=0)positions.set(section,{row:row.key||row.title,index:ci,id:identity(item)});
                    playNow(item,document.activeElement,item.play||item.playFromHome);
                }else if(item&&item.id==='sample-6')demo();
                else if(item&&(row.live||item.section==='series'))item.open();
                return true;
            }
            if(k!=='OK'){stopPlay();cancelHold();}
            if(!fav&&ri<0&&(k==='Up'||$('widgets').contains(document.activeElement))){
                const items=Array.from($('widgets').querySelectorAll('button:not([hidden]):not(:disabled)'));
                const n=items.indexOf(document.activeElement);
                if(n<0){if(items.length)focus(items[0]);return true;}
                if(k==='OK'&&!e.repeat)items[n].click();
                if(k==='Left'&&n===0)return false;
                if(k==='Left'||k==='Right')focus(items[n+(k==='Left'?-1:1)]);
                if(k==='Down')select();
                return true;
            }
            if(k==='OK'){
                if(pending||e.repeat||hold)return true;
                const button=document.activeElement,item=ri>=0?rows[ri].items[ci]:rotator?rows[0].items[heroIndex]:null;
                if(!item||!item.markWatched)button.click();
                else hold={button,timer:setTimeout(()=>{
                    hold=null;
                    if(!document.hidden&&document.activeElement===button&&button.isConnected)confirmWatched(item);
                },650)};
                return true;
            }
            if(k==='Menu'){ctx.go('settings',{tab:'rows',quick:true});return true;}
            if(rotator&&ri<0){
                if(k==='Left'&&heroIndex===0)return false;
                if(k==='Right'||k==='Left'){
                    heroIndex=(heroIndex+(k==='Left'?-1:1))%rows[0].items.length;
                    feature();return true;
                }
                if(k==='Down'&&rows.length>1)changeRow(1);
                return true;
            }
            if(k==='Left' && ci===0)return false;
            if(k==='Down'&&ri<rows.length-1){changeRow(ri+1);return true;}
            if(k==='Up'&&ri>=0){changeRow(ri-1);return true;}
            if(k==='Right')ci=Math.min(ri<0?1:rows[ri].items.length-1,ci+1);
            if(k==='Left')ci--;
            select();return true;
        }};
    }
    const norm=s=>String(s||'').normalize('NFD').replace(/[\u0300-\u036f]/g,'').trim().toLowerCase();
    function search(opts){
        const field=element('input'),line=element('div','searchLine'),filters=element('div','searchFilters'),
            results=element('section','results'),msg=element('span','hint');
        const prior=opts.restore?positions.get('search'):null;
        const limits=6,types=ctx.lite()?['all','apps']:['all','movies','series','live','apps'];
        const ports=device.home();
        if(ports.length)types.push('inputs');
        const foot=element('div','searchFoot'),status=element('span','hint'),back=button('↩  '+t('Volver'),()=>ctx.back(),'searchBack');
        status.setAttribute('role','status');
        foot.append(status,back);
        field.maxLength=80;field.placeholder=t(ctx.lite()?'Buscar aplicaciones':'Buscar películas, series y canales');
        field.autocomplete='off';field.setAttribute('aria-label',t('Buscar'));field.value=prior?prior.term:opts.query||'';
        const voice=button(t('Voz'),()=>ctx.go('voice'));
        const box=element('label','searchBox');
        box.innerHTML='<svg viewBox="0 0 24 24" aria-hidden="true"><circle cx="10" cy="10" r="8"/><path d="M16 16L22 22"/></svg>';
        voice.insertAdjacentHTML('afterbegin','<svg viewBox="0 0 24 24" aria-hidden="true"><rect x="9" y="2" width="6" height="13" rx="3"/><path d="M5 10v2a7 7 0 0014 0v-2M12 19v3"/></svg>');
        box.append(field);line.append(box,voice);pane.append(line,filters,results,foot);
        // Non-card focus positions are -1 field, -2 voice, -3 filters and -4 return.
        let all=[],pool=[],index=-1,timer,version=0,from=0,waiting=0,auto=!!prior,restore=prior;
        let filter=prior&&types.includes(prior.filter)?prior.filter:'all';
        let visible=[],last=0;
        const typeOf=source=>source===device?'apps':source===w.VelaLive?'live':'movies';
        const tabs=types.map(key=>{
            const b=button(t(key==='all'?'Todo':ctx.labels[key]),()=>changeFilter(key),'searchTab');
            filters.append(b);return b;
        });
        filters.append(msg);
        const keyOf=it=>[it.scope,it.id||it.title,it.service||''].join('|');
        function changeFilter(to){
            filter=to;index=-3;last=0;auto=false;restore=null;draw();select(-3);
        }
        function open(item){
            positions.set('search',{term:field.value,filter,id:keyOf(item)});
            item.open();
        }
        function tile(item,pos){
            const poster=item.scope==='movies'||item.scope==='series';
            const b=button('',()=>open(item),'result '+(poster?'posterResult':'iconResult'));
            b.onfocus=()=>{index=pos;last=pos;auto=false;restore=null;};
            const art=element('span','searchArt');
            const letters=item.port?'HDMI '+item.port:Array.from(item.title.trim()).slice(0,2).join('').toUpperCase();
            const initials=element('span','searchInitials');initials.dataset.letters=letters;
            initials.setAttribute('aria-hidden','true');
            art.append(initials);
            if(item.image){
                const pic=image(item.image);
                if(pic.hasAttribute('src')){
                    pic.onload=()=>{initials.hidden=true;};
                    art.append(pic);
                }
            }
            if(item.progress>0&&item.progress<1){
                const track=element('span','searchProgress'),fill=element('i');
                fill.style.width=(100*item.progress)+'%';track.append(fill);art.append(track);
                if(item.secondsLeft>0)art.append(element('span','searchLeft',remaining(item)));
            }
            const details=item.subtitle||t(ctx.labels[item.scope]);
            b.setAttribute('aria-label',item.title+' · '+details);
            b.append(art,element('strong','searchName',item.title),element('small','ellipsis',details));
            return b;
        }
        function draw(){
            const current=all[index],wasFocused=results.contains(document.activeElement);
            all=filter==='all'?pool:pool.filter(it=>it.scope===filter);
            if(current)index=all.indexOf(current);
            if(restore){
                const found=all.findIndex(it=>keyOf(it)===restore.id);
                if(found>=0||!waiting){index=Math.max(0,found);restore=null;}
            }
            if(index>=all.length)index=-1;
            from=Math.floor((index>=0?index:last)/limits)*limits;
            // Keep the focused node and its decoded poster when later sources append matches.
            const page=all.slice(from,from+limits);
            results.classList.toggle('hasPosters',page.some(it=>it.scope==='movies'||it.scope==='series'));
            for(let i=0;i<page.length;i++){
                if(visible[i]===page[i])continue;
                const b=tile(page[i],from+i),old=results.children[i];
                if(old)old.replaceWith(b);else results.append(b);
            }
            while(results.children.length>page.length)results.lastChild.remove();
            visible=page;
            tabs.forEach((b,i)=>{
                b.classList.toggle('chosen',filter===types[i]);b.setAttribute('aria-pressed',String(filter===types[i]));
            });
            const range=all.length?(from+1)+'–'+Math.min(from+limits,all.length)+' / '+all.length:'';
            msg.textContent=waiting?t('Buscando…'):'';
            status.textContent=range||(!waiting?(field.value.trim()?t('Sin resultados'):t('Escribe para buscar')):'');
            if(all.length>limits)status.textContent+='     ·     '+(from?'↑ ':'')+(from+limits<all.length?'↓':'');
            if(layer||$('shell').hidden||$('shell').classList.contains('open'))return;
            if(auto&&!restore&&all.length){auto=false;select(index>=0?index:0);}
            else if(wasFocused)select(index);
        }
        function run(){
            timer=null;
            const seq=++version,term=field.value.trim(),gen=generation,q=norm(term);
            const sources=term?ctx.sources().concat(device):[];
            waiting=sources.length;pool=[];all=[];last=0;
            const ranked=(it,scope)=>{
                const title=norm(it.title);
                return {...it,scope,rank:title===q?0:title.startsWith(q)?1:2};
            };
            if(!ctx.lite()&&ctx.get('samples',!ctx.native))
                pool=films.filter(f=>norm(f.title).includes(q)).map(f=>ranked(movie(f),'movies'));
            // Suggestions use only the current profile's visible shelves and connected devices.
            if(!term){
                if(!ctx.lite()&&ctx.get('libRows',true)){
                    const seen=new Set(),recent=[];
                    for(const row of w.VelaLibrary.home(true)){
                        if(recent.length===limits)break;
                        for(const it of row.items){
                            if(row.section==='resume'&&!ctx.get('resume'+it.service,true))continue;
                            const card=ranked(it,it.section==='series'||row.section==='series'?'series':'movies');
                            const key=keyOf(card);
                            if(seen.has(key))continue;
                            seen.add(key);recent.push(card);
                            if(recent.length===limits)break;
                        }
                    }
                    pool.unshift(...recent);
                }
                for(const it of device.pins())pool.push(ranked(it,'apps'));
            }
            for(const port of ports){
                const number='hdmi '+port.port;
                if(norm(port.title).includes(q)||number.replace(' ','').startsWith(q.replace(' ','')))
                    pool.push(ranked(port,'inputs'));
            }
            draw();
            for(const source of sources) (async()=>{
                let matches;
                try{matches=await source.search(term);}catch(_){matches=[];}
                if(gen!==generation||seq!==version||field.value.trim()!==term)return;
                waiting--;
                for(const it of (matches||[]).slice(0,48)){
                    pool.push(ranked(it,it.section==='series'?'series':typeOf(source)));
                }
                // Late network results must not take focus from an app or a channel.
                if(index<0&&last===0)pool.sort((a,b)=>a.rank-b.rank);
                draw();
            })();
        }
        function select(i){
            index=Math.max(-4,Math.min(all.length-1,i));
            if(index<0){focus(index===-4?back:index===-3?tabs[types.indexOf(filter)]:index===-1?field:voice);return;}
            if(index<from||index>=from+limits)draw();
            focus(results.children[index-from]);
        }
        field.onfocus=()=>{index=-1;};
        voice.onfocus=()=>{index=-2;};
        back.onfocus=()=>{index=-4;};
        field.oninput=()=>{
            clearTimeout(timer);version++;pool=[];all=[];visible=[];results.textContent='';status.textContent='';index=-1;last=0;
            auto=false;restore=null;waiting=0;
            msg.textContent=t('Buscando…');timer=setTimeout(run,290);
        };
        field.onkeydown=e=>{
            if(e.isComposing)return;
            if([13,40,65376,9,27,10009].includes(e.keyCode)){
                e.preventDefault();e.stopPropagation();
                if(e.keyCode===27||e.keyCode===10009){ctx.back();return;}
                auto=true;restore=null;
                if(timer){clearTimeout(timer);run();}
                if(all.length){auto=false;select(0);}
                else if(!waiting||e.keyCode===40){auto=false;select(-3);}
            }else if(e.keyCode===37&&!field.selectionStart){e.preventDefault();auto=false;ctx.rail();}
            else if(e.keyCode===39&&field.selectionStart===field.value.length){e.preventDefault();auto=false;select(-2);}
        };
        run();
        return {focus:()=>select(index),dispose:()=>{version++;clearTimeout(timer);},key(k,e){
            if(e.type==='keyup')return false;
            auto=false;restore=null;
            if(k==='OK'){if(!e.repeat){if(index===-3&&all.length)select(last);else document.activeElement.click();}return true;}
            if(index===-4){
                if(k==='Up')select(all.length?last:-3);
                else if(k==='Left')ctx.rail();
                return true;
            }
            if(index===-2){if(k==='Left')select(-1);else if(k==='Down')select(-3);return true;}
            if(index===-3){
                const pos=types.indexOf(filter);
                if(k==='Left'&&!pos)ctx.rail();
                else if(k==='Left'||k==='Right')changeFilter(types[pos+(k==='Left'?-1:1)]||filter);
                else if(k==='Up')select(-1);
                else if(k==='Down')select(all.length?last:-4);
                return true;
            }
            if(k==='Left'&&index===0){ctx.rail();return true;}
            if(k==='Up')select(index<limits?-3:index-limits);
            else if(k==='Down')select(from+limits<all.length?index+limits:-4);
            else if(k==='Left'||k==='Right')select(index+(k==='Left'?-1:1));
            return true;
        }};
    }
    const settingsKeys=['start','clock','date','units','idle','performance','large','margin','contrast','motion','dense','language','libRows','tvRows','appRows','samples','inputRows','peek','resumePlex','resumeJellyfin','clean','mergeResume','liveNow','liveTonight','liveView','artTone','shortcut','upcoming','returnStart'];
    function backup(){
        const values={clock:true,libRows:true,tvRows:true,appRows:true,samples:!ctx.native,inputRows:true,peek:true,resumePlex:true,resumeJellyfin:true,
            artTone:'normal',shortcut:'off',upcoming:true,mergeResume:true,liveView:ctx.get('live',{}).mode||'guide',start:'home',units:'C',idle:0,performance:'normal',margin:0,language:'es'};
        const data=settingsKeys.map(k=>ctx.get(k,values[k]===undefined?false:values[k]));
        // No names, credentials, source-specific keys or activity leave a profile.
        const str='V2-'+btoa(JSON.stringify(data));
        input(t('Copiar o restaurar'),t('Copia este código o pega el de otro perfil. Aceptar aplica sus ajustes de pantalla e inicio.'),str,val=>{
            try{
                if(!val.startsWith('V2-'))throw Error();
                const data=JSON.parse(atob(val.slice(3)));
                if(!Array.isArray(data)||![19,20,25,28,settingsKeys.length].includes(data.length))throw Error();
                data.forEach((v,i)=>{
                    const allowed={
                        start:['home','live','inputs','antenna','apps','movies','series','library','fav','last'],units:['C','F'],idle:[0,5,10,20],
                        shortcut:['off','live','now','movies','series','inputs','antenna','apps','search','fav','library','settings'],
                        artTone:['dim','normal','clear'],liveView:['guide','list'],performance:['normal','eco','cinema'],margin:[0,2,4,6],language:['es','en','de','fr','pt','it']
                    }[settingsKeys[i]]||[true,false];
                    if(v!==null&&!allowed.includes(v))throw Error();
                });
                data.forEach((v,i)=>{
                    if(v===null)return;
                    if(settingsKeys[i]==='start')ctx.saveStart(v==='last'||ctx.destinations().includes(v)?v:'home');
                    else ctx.set(settingsKeys[i],v);
                });
                close();ctx.style();ctx.go('settings',{replace:true});ctx.toast(t('Preferencias restauradas'));
            }catch(_){ctx.toast(t('Código no válido'));return false;}
        },'text',700);
        if(layer)layer.buttons[0].select();
    }
    function firstRun(){
        // Let the owner choose on the installed TV. Browser previews start on the sample.
        const choose=lite=>{close();ctx.switchMode(lite);};
        popup(t('Modo de Vela'),[
            t('Completa')+'   ·   Plex, Jellyfin, M3U, Xtream, HDMI, '+t('Antena'),
            'Lite   ·   HDMI, '+t('Antena')+', '+t('Aplicaciones')
        ].join('\n'),{buttons:[button(t('Completa'),()=>choose(false)),button('Lite',()=>choose(true))]});
    }
    function previewSettings(container){settings({container});}
    function settings(opts) {
        const lite=ctx.lite();
        const groups=[
            ['layout','Inicio y aspecto','M3 4H21V20H3ZM3 10H21M9 10V20'],
            ['widgets','Widgets','M21 12A9 9 0 1 1 3 12A9 9 0 1 1 21 12M12 6V12L16 14'],
            ['sources','Fuentes y cuentas','M2 5H22V18H2ZM8 21H16M10 9L15 12L10 15Z'],
            ['keys','Mando y voz','M9 2H15Q18 2 18 5V19Q18 22 15 22H9Q6 22 6 19V5Q6 2 9 2M15 8A3 3 0 1 1 9 8A3 3 0 1 1 15 8M10 15H14M10 18H14'],
            ['profiles','Perfiles','M16 7A4 4 0 1 1 8 7A4 4 0 1 1 16 7M4 21Q4 14 12 14T20 21'],
            ['system','Sistema','M3 6H21M3 12H21M3 18H21M8 4V8M16 10V14M10 16V20']
        ];
        const parent={reading:'layout',rows:'layout',long:'keys',short:'keys',tvPrefs:'sources',updates:'system',startup:'system'};
        let tab=!opts.container&&section==='profiles'?'profiles':opts.tab||'layout',pos=0,rows=[],selections=[];
        let atMenu=!!opts.container||section==='settings'&&!opts.tab;
        const saved=atMenu&&opts.restore&&positions.get('settings');
        if(!opts.container)positions.delete('settings');
        if(saved){
            tab=saved.tab;pos=saved.pos;selections=saved.selections;atMenu=false;
        }
        const main=element('section','settings preferences'),desc=element('article'),list=element('div','options');
        const index=()=>groups.findIndex(g=>g[0]===(parent[tab]||tab));
        function openGroup(i,enter){
            tab=groups[i][0];pos=0;selections=[];atMenu=!enter;draw();
        }
        (opts.container||pane).append(main);main.append(desc,list);
        function add(label,value,run,adjust){
            rows.push({label:t(label),value,run,adjust});
        }
        function change(k,v){
            if(k==='start')ctx.saveStart(v);
            else ctx.set(k,v);
            ctx.style();ctx.refreshRail();draw();ctx.refreshClock();
        }
        function cycle(label,k,values,labels,d){
            const idx=Math.max(0,values.indexOf(ctx.get(k,d)));
            const step=dir=>change(k,values[(idx+values.length+dir)%values.length]);
            add(label,t(labels[idx]),()=>step(1),step);
            rows[rows.length-1].key=k;
        }
        function startupChoice(){
            const starts=[...ctx.destinations(),'last'];
            cycle('Al abrir Vela','start',starts,starts.map(k=>k==='last'?'Última sección':ctx.labels[k]),'home');
        }
        function toggle(label,k,d=false){cycle(label,k,[true,false],['Sí','No'],d);}
        function sub(label,next,value='›'){add(label,value,()=>{selections.push(pos);pos=0;tab=next;draw();});}
        function dest(label,id,options){add(label,'›',()=>{
            positions.set('settings',{tab,pos,selections:selections.slice()});
            ctx.go(id,options);
        });}
        function changeLog(release,n=0){
            const more=release.notes.length>1;
            const label=t('Novedades')+' · '+release.id+(more?' · '+(n+1)+' / '+release.notes.length:'');
            const buttons=more?[button(t('Siguiente'),()=>changeLog(release,(n+1)%release.notes.length))]:[];
            popup(label,release.notes[n]||t('Sin notas de versión'),{buttons});
            $('dialog').classList.add('releaseNotes');
        }
        let saving=false;
        function connections(){
            if(saving)return;
            const owner=ctx,vault=ctx.vault,erase=ctx.get('remember',false)||ctx.get('erasePending',false);
            const confirm=async()=>{
                close();saving=true;
                let warning=false;
                try {
                    if(erase){
                        owner.set('erasePending',true);owner.set('remember',false);
                        if(!lite)w.VelaLive.clearSaved();
                        if(await vault.clear())owner.set('erasePending',false);
                        else warning=true;
                    }else if(await vault.ready()&&ctx===owner&&main.isConnected){
                        owner.set('remember',true);
                        if(!lite){
                            const [,ok]=await Promise.all([w.VelaLive.remember(),w.VelaLibrary.persist()]);
                            warning=!ok;
                        }
                    }else warning=true;
                }catch(_){warning=true;}
                saving=false;
                if(ctx!==owner)return;
                if(main.isConnected&&tab==='sources'&&!layer)draw();
                if(warning)owner.toast(t(erase?'No se pudo borrar. Vuelve a intentarlo.':'Algunas conexiones solo estarán disponibles durante esta sesión.'));
            };
            popup(t('Recordar conexiones'),t(erase?'Se borrarán las conexiones guardadas de este perfil.':'Se guardarán las fuentes y las sesiones de este perfil en la TV. Cualquiera que lo abra podrá usarlas sin PIN.'),
                {buttons:[button(t(erase?'Borrar conexiones':'Activar'),confirm)]});
        }
        let editor;
        function editHome(sidebar=false){
            main.hidden=true;
            const finish=()=>{
                if(!editor)return;
                editor.dispose();editor=null;
                main.hidden=false;
                if(opts.quick){tab='layout';atMenu=true;ctx.back();return;}
                tab='layout';pos=selections.pop()||0;draw();
            };
            editor=w.VelaEditor({ctx,element,button,focus,input,close,image,pane,shelves,finish,t,sidebar});
        }
        function draw(){
            rows=[];list.textContent='';desc.textContent='';
            let title='Ajustes',description='Personaliza Vela para este perfil.';
            const jump=(l,id)=>dest(l,id);
            switch(tab){
            case 'layout':
                title='Inicio y aspecto';description='Elige qué aparece al abrir Vela y cómo se ve cada fila.';
                startupChoice();
                sub('Organizar filas','rows');
                sub('Lectura y movimiento','reading');
                cycle('Intensidad del fondo','artTone',['dim','normal','clear'],['Suave','Equilibrado','Intensa'],'normal');
                sub('Barra lateral','sidebar');
                cycle('Vista de HDMI','hdmiStyle',['cards','monitor','cinema'],['Tarjetas','Monitor','Cine'],'cards');
                if(!lite){toggle('Filas de biblioteca','libRows',true);toggle('Filas de TV','tvRows',true);toggle('Cortos de muestra','samples',!ctx.native);}
                toggle('Aplicaciones ancladas','appRows',true);
                toggle('Entradas en Inicio','inputRows',true);
                toggle('Vista previa en la barra','peek',true);
                break;
            case 'rows':editHome();return;
            case 'sidebar':editHome(true);return;
            case 'reading':
                title='Lectura y movimiento';description='Ajusta los textos, los carteles y los márgenes de pantalla.';
                toggle('Texto grande','large');toggle('Más contraste','contrast');toggle('Reducir movimiento','motion');
                toggle('Vista compacta','dense');toggle('Carteles limpios','clean');
                cycle('Márgenes','margin',[0,2,4,6],['0 %','2 %','4 %','6 %'],0);
                cycle('Rendimiento','performance',['eco','normal','cinema'],['Esencial','Equilibrado','Cinemático'],'normal');
                break;
            case 'widgets':
                title='Widgets';description='Pulsa arriba en Inicio para ver tus accesos. El tiempo usa Open-Meteo.';
                toggle('Hora','clock',true);toggle('Fecha','date');
                add('Ciudad',ctx.get('city','')||t('Desactivado'),()=>input(t('Ciudad'),t('Se consulta Open-Meteo. Escribe el nombre o un guion para borrar.'),ctx.get('city',''),value=>{
                    weatherCache=null;close();change('city',value==='-'?'':value);
                },'text',52));
                cycle('Temperatura','units',['C','F'],['°C','°F'],'C');
                cycle('Salvapantallas','idle',[0,5,10,20],['Desactivado','5 min','10 min','20 min'],0);
                add('Vista previa','›',()=>ctx.rest());
                const styles=['art','dark'],styleLabels=['Arte de muestra','Reloj oscuro'];
                if(!lite&&ctx.profileId!=='guest'){styles.push('library');styleLabels.push('Biblioteca');}
                cycle('Fondo del salvapantallas','restStyle',styles,styleLabels,'art');
                const shortcutsForHome=shortcutChoices();
                cycle('Acceso rápido','shortcut',shortcutsForHome,shortcutsForHome.map(shortcutName),'off');
                if(!lite)toggle('Próximo programa','upcoming',true);
                break;
            case 'sources':
                title='Fuentes y cuentas';
                description=ctx.vault&&ctx.get('remember',false)?'Las conexiones se guardan en este perfil de la TV.':'Las conexiones se mantienen solo durante esta sesión.';
                if(ctx.vault&&(!lite||ctx.get('remember',false)||ctx.get('erasePending',false)))
                    add(ctx.get('erasePending',false)?'Borrar conexiones':'Recordar conexiones',t(ctx.get('remember',false)?'Sí':'No'),connections);
                if(!lite){
                    sub('TV en directo','tvPrefs');
                    jump('Plex y Jellyfin','library');
                    dest('Lista M3U','live',{source:'m3u'});dest('Xtream','live',{source:'xc'});
                    add('Abrir emisión','HTTPS',url);
                }
                jump('Antena','antenna');jump('Entradas HDMI','inputs');jump('Aplicaciones','apps');break;
            case 'tvPrefs':
                title='TV en directo';description='Elige la vista inicial y qué programas aparecen en Inicio.';
                cycle('Vista inicial','liveView',['guide','list'],['Guía','Lista'],ctx.get('live',{}).mode||'guide');
                toggle('Filas de TV','tvRows',true);
                toggle('Ahora en TV','liveNow');toggle('Esta noche','liveTonight');
                dest('Qué ver','live',{discover:'now'});
                dest('Explorar esta noche','live',{discover:'tonight'});break;
            case 'keys':
                title='Mando y voz';description='Las funciones dependen de las teclas disponibles en tu mando.';
                jump('Voz','voice');sub('Pulsación corta','short');sub('Pulsación larga','long');break;
            case 'long':case 'short':
                title=tab==='long'?'Pulsación larga':'Pulsación corta';
                const shortcuts=ctx.get('bindings',{}), choices=Object.keys(ctx.labels).filter(k=>k!=='demo'&&(!lite||!['live','movies','series','library','fav'].includes(k)));
                ['Red','Green','Yellow','Blue'].forEach((name,i)=>{
                    const k=name+(tab==='long'?'Long':'');
                    const v=shortcuts[k]||shortcuts[name]||[lite?'antenna':'live','search',lite?'apps':'fav','settings'][i];
                    const step=d=>{shortcuts[k]=choices[(choices.indexOf(v)+choices.length+d)%choices.length];change('bindings',shortcuts);};
                    add(['Rojo','Verde','Amarillo','Azul'][i],t(ctx.labels[v]),()=>step(1),step);
                });break;
            case 'profiles':
                title='Perfiles';description='Cambiar de perfil cierra las sesiones y libera sus datos. Los ajustes del invitado son temporales.';
                ctx.profiles.forEach(id=>add(ctx.profileName(id),ctx.profileId===id?'✓':'›',()=>{
                    if(ctx.profileId!==id)ctx.selectProfile(id);
                    else if(id!=='guest') input(t('Nombre'),'',ctx.profileName(id),v=>{close();change('name',v);},'text',26);
                }));
                if(ctx.profileId!=='guest')add('Nombre',ctx.profileName(ctx.profileId),()=>input(t('Nombre'),'',ctx.profileName(ctx.profileId),v=>{close();change('name',v);},'text',26));
                add('Copiar o restaurar','›',backup);break;
            case 'system':
                title='Sistema';description='La edición para Samsung se instala por separado. Las actualizaciones de Android no son compatibles.';
                add('Modo de Vela',t(lite?'Lite':'Completa'),()=>{
                    popup(t('Modo de Vela'),t('Cambiar de modo cierra las sesiones activas.'),{buttons:[button(t('Cambiar'),()=>{
                        close();ctx.switchMode(!lite);
                    })]});
                });
                cycle('Idioma','language',['es','en','pt','fr','it','de'],['Español','English','Português','Français','Italiano','Deutsch'],'es');
                sub('Actualizaciones','updates',ctx.updates.state().available||'›');
                sub('Inicio en Samsung','startup');
                add('Prueba de vídeo','40 s',demo);add('Acerca de Vela',w.VelaUpdates.version,()=>{
                    popup('Vela · Samsung TV',t('Sintel y los carteles son muestras de Blender. El fragmento no incluye sonido. La TV necesita permisos para algunas funciones.')+'\n© Blender Foundation · CC BY 3.0/4.0 · Inter OFL 1.1 · Open-Meteo.',{buttons:[]});
                });break;
            case 'startup': {
                title='Inicio en Samsung';
                description='Elige qué abrir en Vela. El botón Inicio sigue abriendo Smart Hub.';
                startupChoice();
                cycle('Al volver a Vela','returnStart',[false,true],['Continuar','Pantalla inicial'],false);
                dest('Probar inicio',ctx.startSection(),{replace:true,previewStart:true});
                const help=(label,body)=>add(label,'›',()=>popup(t(label),t(body),{buttons:[]}));
                help('Al encender la TV','En la TV, abre Todos los ajustes → General y privacidad → Opción de pantalla Inicio. Activa «Ejecutar automáticamente la última aplicación». Apaga la TV con Vela abierta. Samsung puede omitir esta opción para algunas apps.');
                help('Fijar en Smart Hub','En Apps, abre los ajustes de Vela Beta y selecciona «Añadir a Inicio» si está disponible. Mantén OK sobre el icono y elige «Mover» para colocarlo primero.');
                help('Abrir desde Windows','En Actualizar-Samsung.cmd, la opción 7 abre Vela. La 8 permite abrirla al recuperar la conexión con la TV. Una caída de red podría interrumpir otra app. La 9 desactiva esta opción.');
                break;
            }
            case 'updates': {
                title='Actualizaciones';
                description='Vela consulta GitHub. El PC firma e instala las versiones de Samsung.';
                const info=ctx.updates.state();
                const status=info.busy?t('Buscando…'):info.failed?t('No se pudo comprobar'):
                    info.available?t('Disponible')+' · '+info.available:
                    info.history.length?t('Al día'):'GitHub';
                add('Comprobar ahora',status,ctx.updates.check);
                add('Comprobación diaria',t(info.enabled?'Sí':'No'),ctx.updates.toggle,ctx.updates.toggle);
                add('Cómo actualizar','›',()=>popup(t('Cómo actualizar'),
                    t('Configura el actualizador en el PC con el certificado de tu televisor. El PC y la TV deben estar encendidos en la misma red. La comprobación diaria solo controla los avisos de Vela.'),{buttons:[]}));
                for(const release of info.history)add('Novedades',release.id+'   ›',()=>changeLog(release));
                break;
            }
            }
            const current=index();
            desc.append(element('h1','',t(title)),element('p','',t(description)));
            const choices=element('div','groups');
            groups.forEach(([id,label,icon],i)=>{
                const b=button('',()=>openGroup(i,true),'row groupButton');
                b.innerHTML='<svg viewBox="0 0 24 24" aria-hidden="true"><path d="'+icon+'"/></svg>';
                b.append(element('strong','ellipsis',t(label)));
                if(i===current){
                    b.classList.add('chosen');b.setAttribute('aria-current','true');
                    if(atMenu)b.dataset.sel='1';
                }
                choices.append(b);
            });
            const foot=element('div','prefOwner');
            foot.append(element('span','ellipsis',ctx.profileName(ctx.profileId)),element('span','','Vela '+w.VelaUpdates.version.split('-')[0]+'  ·  '+t(lite?'Lite':'Completa')));
            desc.append(choices,foot);
            list.setAttribute('aria-label',t(title));
            pos=Math.min(pos,rows.length-1);
            const first=Math.max(0,Math.min(pos-3,rows.length-8));
            // Both miniature layouts are real choices. Selecting the active one is idempotent.
            rows.slice(first,first+8).forEach((r,i)=>{
                const n=first+i;
                if(r.key==='liveView'){
                    const selectors=element('div','viewChoices'),mode=ctx.get('liveView',ctx.get('live',{}).mode||'guide');
                    for(const value of ['guide','list']){
                        const selected=value===mode;
                        const b=button('',()=>{atMenu=false;pos=n;change('liveView',value);},'viewChoice');
                        b.setAttribute('aria-pressed',String(selected));
                        const drawing=element('div','sketch '+value);
                        drawing.setAttribute('aria-hidden','true');
                        for(let j=0;j<9;j++)drawing.append(element('i'));
                        b.append(drawing,element('strong','ellipsis',t(value==='guide'?'Guía':'Lista')),element('span','',selected?'✓':''));
                        if(!atMenu&&selected&&n===pos)b.dataset.sel='1';
                        selectors.append(b);
                    }
                    list.append(selectors);return;
                }
                const b=button('',()=>{
                    atMenu=false;pos=n;
                    for(const sel of main.querySelectorAll('[data-sel]'))delete sel.dataset.sel;
                    b.dataset.sel='1';r.run();
                },'row prefRow');
                b.append(element('strong','ellipsis',r.label),element('span','ellipsis',r.value));
                if(r.key)b.dataset.pref=r.key;
                if(!atMenu&&n===pos)b.dataset.sel='1';
                list.append(b);
            });
            const hints=element('div','prefFooter');
            hints.append(element('span','ellipsis',t(atMenu?'← Menú de Vela     → Opciones':'Atrás para volver')));
            if(rows.length>8)hints.append(element('span','',(pos+1)+' / '+rows.length+'   ↑ ↓'));
            list.append(hints);
            if(!opts.container)focus(main.querySelector('[data-sel]'));
        }
        function back(){
            if(editor)return editor.back();
            if(atMenu||section==='profiles'&&tab==='profiles')return false;
            if(parent[tab]){tab=parent[tab];pos=selections.pop()||0;}
            else {atMenu=true;pos=0;}
            draw();return true;
        }
        draw();
        return {focus:()=>editor?editor.focus():focus(main.querySelector('[data-sel]')),back,
            updateStatus(){if(main.isConnected&&!layer&&(tab==='updates'||tab==='system'))draw();},
            resume(){this.updateStatus();},
            dispose(){if(editor)editor.dispose();},
            suspend(){if(editor)editor.cancelHold();},
            key(k,e){
            if(editor)return editor.key(k,e);
            if(e.type==='keyup')return false;
            if(atMenu){
                if(k==='Left')return false;
                if(k==='Up'||k==='Down')openGroup(Math.max(0,Math.min(groups.length-1,index()+(k==='Up'?-1:1))),false);
                if((k==='OK'||k==='Right')&&!e.repeat){atMenu=false;draw();}
                return true;
            }
            if(k==='OK'){
                if(!e.repeat){
                    if(rows[pos].key==='liveView')document.activeElement.click();
                    else rows[pos].run();
                }
                return true;
            }
            if(k==='Up'||k==='Down'){
                const next=Math.max(0,Math.min(rows.length-1,pos+(k==='Up'?-1:1)));
                if(next!==pos){
                    pos=next;
                    // Keep the option controls mounted while the window has not moved.
                    if(rows.length>8)draw();
                    else{
                        const targets=main.querySelectorAll('.prefRow,.viewChoice[aria-pressed="true"]');
                        const previous=main.querySelector('[data-sel]');
                        if(previous)delete previous.dataset.sel;
                        targets[pos].dataset.sel='1';focus(targets[pos]);
                    }
                }
                return true;
            }
            if((k==='Left'||k==='Right')&&rows[pos].adjust){
                if(rows[pos].key==='liveView'){
                    const mode=ctx.get('liveView',ctx.get('live',{}).mode||'guide');
                    if(k==='Left'&&mode==='guide')return back();
                    if(k==='Right'&&mode==='list')return true;
                }
                rows[pos].adjust(k==='Left'?-1:1);return true;
            }
            if(k==='Left')return back();
            if(k==='Right'&&!e.repeat)rows[pos].run();
            return true;
        }};
    }
    function shortcutChoices(){
        const common=['inputs','antenna','apps','search','settings'];
        return ['off'].concat(ctx.lite()?[]:['live','now','movies','series','fav','library'],common);
    }
    const shortcutName=id=>id==='now'?'Qué ver':id==='off'?'Desactivado':ctx.labels[id];
    function updateWidgets(){
        const home=ctx.section==='home',shortcut=$('shortcut'),upcoming=$('upcoming'),meteo=$('meteo');
        const prior=document.activeElement;
        const id=home&&ctx.get('shortcut','off');
        shortcut.hidden=!home||id==='off'||!shortcutChoices().includes(id);
        shortcut.textContent=shortcut.hidden?'':t(shortcutName(id));
        shortcut.onclick=shortcut.hidden?null:()=>id==='now'?ctx.go('live',{discover:'now'}):ctx.go(id);
        const next=home&&!ctx.lite()&&ctx.get('upcoming',true)&&w.VelaLive.nextNotice();
        upcoming.hidden=!next;
        upcoming.textContent='';
        if(next){
            const time=new Date(next.start).toLocaleTimeString(ctx.lang==='en'?'en-GB':ctx.lang,{hour:'2-digit',minute:'2-digit'});
            upcoming.append(element('strong','ellipsis',next.title),element('small','ellipsis',time+' · '+next.station));
        }
        upcoming.onclick=!next?null:()=>{
            const current=w.VelaLive.nextNotice();
            if(current&&current.id===next.id&&current.start===next.start)
                ctx.go('live',{id:current.id,appointment:current.start});
            else updateWidgets();
        };
        meteo.disabled=!home||!weatherCache||!weatherCache.days||!weatherCache.days.length||!meteo.firstChild;
        meteo.onclick=meteo.disabled?null:openForecast;
        if(home&&$('widgets').contains(prior)&&(prior.hidden||prior.disabled)&&active&&!layer)active.focus();
    }
    function openForecast(){
        if(!weatherCache||!weatherCache.days||!weatherCache.days.length)return;
        popup(weatherCache.place,weatherCache.temperature+'   ·   Open-Meteo',{buttons:[]});
        const strip=element('div','forecastStrip'),bar=$('dialog').querySelector('.actions');
        for(const day of weatherCache.days){
            const row=element('div','day');
            const date=new Date(day.date+'T12:00:00').toLocaleDateString(ctx.lang,{weekday:'long',day:'numeric'});
            row.append(element('strong','ellipsis',date),weatherSymbol(day.icon),element('span','',day.max+'°  /  '+day.min+'°'));
            strip.append(row);
        }
        bar.before(strip);
    }
    function weatherIcon(code,day=true){
        return code===0?(day?'sun':'night'):code<=3?'cloud':code<50?'fog':code>=95?'storm':
            (code>=71&&code<=77)||code===85||code===86?'snow':'rain';
    }
    // A single SVG in the header avoids mangled fallback glyphs on TV firmware.
    function showForecast(node,report){
        if(!report.place){node.textContent='';return;}
        if(node.firstChild&&node.dataset.observed===String(report.until))return;
        node.textContent='';node.dataset.observed=String(report.until);
        const lines=element('span','weatherPlace');
        lines.append(element('strong','',report.temperature+' '),element('small','ellipsis',report.place));
        node.append(weatherSymbol(report.icon),lines);
    }
    function weatherSymbol(icon){
        const symbol=element('span','weatherIcon');
        const cloud='M7 17a4 4 0 0 1-1-8 6.2 6.2 0 0 1 12 1 3.5 3.5 0 0 1-.5 7H7Z';
        const shapes={sun:'M12 2v2m0 16v2M2 12h2m16 0h2M5 5l1 1m12 12 1 1M5 19l1-1M18 6l1-1M7 12a5 5 0 1 0 10 0 5 5 0 1 0-10 0',
            night:'M19 16A9 9 0 0 1 8 4a9 9 0 1 0 11 12Z',cloud,
            fog:'M2 7h15m-11 5h16M2 17h15',rain:cloud+' M9 20l-1 2m6-2-1 2',
            snow:'M12 3v18M4 8l16 8m-16 0 16-8M9 5l3 2 3-2M9 19l3-2 3 2',
            storm:'M14 2 4 14h7l-1 8 10-13h-7Z'};
        symbol.innerHTML='<svg aria-hidden="true" viewBox="0 0 24 24"><path d="'+shapes[icon]+'"/></svg>';
        return symbol;
    }
    async function weather(node){
        const city=ctx.get('city',''),unit=ctx.get('units','C'),key=city+'|'+unit,prof=ctx;
        if(!city){node.textContent='';if(request)request.abort();weatherCache=null;return;}
        if(request&&request.query===key)return;
        if(weatherCache&&weatherCache.key===key&&Date.now()<weatherCache.until){showForecast(node,weatherCache);return;}
        if(request)request.abort();
        const job=request=new AbortController();job.query=key;node.textContent='';
        const timeout=setTimeout(()=>job.abort(),12000);
        const load=async path=>{
            const r=await fetch(path,{signal:job.signal,credentials:'omit',referrerPolicy:'no-referrer'});
            if(!r.ok)throw Error();return r.json();
        };
        weatherCache={key,text:'',until:Date.now()+60000};
        node.textContent='';
        try{
            const geo=await load('https://geocoding-api.open-meteo.com/v1/search?count=1&name='+encodeURIComponent(city)+'&language='+ctx.lang);
            const place=geo.results[0];
            const data=await load('https://api.open-meteo.com/v1/forecast?latitude='+Number(place.latitude)+'&longitude='+Number(place.longitude)+'&current=temperature_2m,weather_code,is_day&daily=weather_code,temperature_2m_min,temperature_2m_max&timezone=auto&forecast_days=3&temperature_unit='+(unit==='F'?'fahrenheit':'celsius'));
            if(ctx!==prof||request!==job||ctx.get('city','')!==city)return;
            const val=data.current,c=val.weather_code;
            if(!Number.isFinite(val.temperature_2m)||!Number.isFinite(c)||!place.name)throw Error();
            const icon=weatherIcon(c,!!val.is_day),d=data.daily||{},days=[];
            if(Array.isArray(d.time))d.time.slice(0,3).forEach((date,i)=>{
                const min=(d.temperature_2m_min||[])[i],max=(d.temperature_2m_max||[])[i],code=(d.weather_code||[])[i];
                if([min,max,code].every(Number.isFinite)&&/^\d{4}-\d{2}-\d{2}$/.test(date)&&Number.isFinite(Date.parse(date)))
                    days.push({date,min:Math.round(min),max:Math.round(max),icon:weatherIcon(code)});
            });
            weatherCache={key,icon,days,temperature:Math.round(val.temperature_2m)+' °'+unit,place:String(place.name).slice(0,32),until:Date.now()+1800000};
            showForecast(node,weatherCache);updateWidgets();
        }catch(_){
            if(request===job&&ctx===prof)weatherCache={key,text:'',until:Date.now()+300000};
        }finally{clearTimeout(timeout);if(request===job)request=null;}
    }
    // The expanded rail only consults already loaded metadata. It never fetches posters.
    function peek(id) {
        if(id==='inputs')return device.home();
        if(id==='apps')return device.pins();
        if(id==='fav')return w.VelaLibrary.saved().concat(films.filter(f=>saved().includes(f.id)).map(movie));
        if(id==='live')return w.VelaLive.home().sort((a,b)=>Number(b.id==='live-recent')-Number(a.id==='live-recent')).flatMap(row=>row.items);
        if(id==='home')return shelves(true).filter(r=>!r.hidden).flatMap(r=>r.items);
        if(['movies','series','library'].includes(id)){
            const rows=w.VelaLibrary.home(true);
            const titles=rows.filter(row=>row.section!=='resume').flatMap(row=>row.items);
            if(!rows.length&&id!=='series'&&ctx.get('samples',!ctx.native))return films.slice(0,3).map(movie);
            return titles.filter(item=>id==='library'||item.section===id).sort((a,b)=>(b.added||0)-(a.added||0));
        }
        return [];
    }
    // The shell owns the lifetime of this passive scene, including pending artwork.
    function renderPeek(box,route,objects,editable,symbol,motion){
        box.className='railStory';
        const cards=[],seen=new Set();
        for(const it of objects){
            if(!it.title||seen.has(it.title))continue;
            cards.push(it);seen.add(it.title);
            if(cards.length===3)break;
        }
        const carousel=route.id==='movies'||route.id==='series';
        const local=src=>src&&/^(media\/|blob:|file:|data:image\/|icon\.png$)/i.test(src)?src:'';
        if(!cards.length){
            const panel=element('section','storyCopy');
            symbol.classList.add('storySymbol');
            panel.append(element('h2','',route.title));box.append(symbol,panel);
            if(editable)panel.append(element('p','storyHint',t('Mantén OK para editar Inicio')));
            return;
        }
        let timer,release;
        function show(index){
            if(release){release();release=null;}
            box.textContent='';
            const item=cards[index];
            const same=section==='home'&&pane.querySelector('.hero h1');
            const art=same&&same.textContent===item.title&&pane.querySelector('.focusArt.panorama:not([hidden])');
            const wide=local(art&&art.getAttribute('src'))||local(item.landscape);
            const src=wide||local(item.image);
            if(src){
                const pic=image(src);
                pic.className=wide?'storyBackdrop':'storyPoster';
                box.append(pic);
            }
            const copy=element('section','storyCopy');
            if(!wide && item.railArt && (carousel||route.id==='library')){
                release=item.railArt(url=>{
                    const pic=image(url);pic.className='storyBackdrop';
                    const poster=box.querySelector('.storyPoster');
                    if(poster)poster.remove();
                    box.insertBefore(pic,box.firstChild);
                });
            }
            const label=carousel?route.title+'    /    '+t('Últimas subidas'):route.title;
            copy.append(element('div','kind ellipsis',label),element('h2','',item.title));
            const subtitle=mediaLine(item);
            if(subtitle)copy.append(element('p','ellipsis',subtitle));
            if(!carousel&&route.id!=='library'&&(item.progress>0||item.secondsLeft>0)){
                const progress=element('div','storyProgress');
                if(item.progress>0){
                    const track=element('span'),fill=element('i');
                    fill.style.width=Math.min(100,item.progress*100)+'%';
                    track.append(fill);progress.append(track);
                }
                progress.append(element('strong','',remaining(item)));copy.append(progress);
            }else if(item.description)copy.append(element('p','storyDescription',item.description));
            const reel=(carousel||route.id==='home')&&cards.length>1&&cards.every(it=>local(it.landscape)||local(it.image));
            box.classList.toggle('withReel',reel);
            if(reel){
                const strip=element('section','storyReel');
                cards.forEach((it,i)=>{
                    const frame=element('figure',i===index?'selected':'');
                    frame.append(image(local(it.landscape)||local(it.image)),element('figcaption','ellipsis',it.title));
                    strip.append(frame);
                });
                box.append(strip);
            }
            if(carousel&&cards.length>1){
                const dots=element('section','storyDots');
                cards.forEach((_,i)=>dots.append(element('i',i===index?'selected':'')));
                if(!reel)copy.append(dots);
                if(motion)timer=setTimeout(()=>show((index+1)%cards.length),6500);
            }else if(!reel&&cards.length>1){
                const rest=element('div','storyMore');
                for(const it of cards.slice(1)){
                    const info=element('div','storyRow');
                    info.append(element('span','ellipsis',it.title),element('small','ellipsis',remaining(it)||it.subtitle));
                    rest.append(info);
                }
                copy.append(rest);
            }
            if(editable)copy.append(element('p','storyHint',t('Mantén OK para editar Inicio')));
            box.append(copy);
        }
        show(0);
        return ()=>{clearTimeout(timer);if(release)release();};
    }
    function unmount(){
        generation++;
        if(active&&active.dispose)active.dispose();
        active=null;layer=null;pane=null;
    }
    function reset(){positions.clear();unmount();if(request)request.abort();request=weatherCache=null;}
    function init(application){ctx=application;}
    function mount(application,id,opts={}){
        init(application);pane=ctx.pane;section=id;
        active=id==='home'||id==='fav'?home(id==='fav',!!opts.restore):id==='search'?search(opts):settings(opts);
        return {
            focus(){if(active)active.focus();},
            refresh(){if(active&&active.refresh)active.refresh();},
            updateStatus(){if(active&&active.updateStatus)active.updateStatus();},
            tick(){if(active&&active.tick)active.tick();},
            blur(){if(active&&active.blur)active.blur();},
            suspend(){if(active&&active.suspend)active.suspend();},
            resume(){if(active&&active.resume&&!$('shell').classList.contains('open')&&!$('shell').hidden)active.resume();},
            back(){if(layer){close();return true;}return !!(active&&active.back&&active.back());},
            key(k,e){
                if(layer){
                    if(e.type==='keyup')return true;
                    const i=layer.buttons.indexOf(document.activeElement);
                    if(k==='OK'){if(!e.repeat&&i>=0)layer.buttons[i].click();}
                    else if(['Right','Left','Down','Up','Tab'].includes(k))focus(layer.buttons[i+(k==='Left'||k==='Up'?-1:1)]);
                    return true;
                }
                return active&&active.key(k,e);
            }
        };
    }
    w.VelaHub={previewSettings,init,mount,unmount,reset,weather,updateWidgets,peek,renderPeek,firstRun,demo};
})(window);
