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
            onProgress:(sec,d)=>{if(sec<d-1)c.set('clip',Math.floor(sec));},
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
    function movie(f){
        return {title:f.title,subtitle:f.year+'  ·  '+t(f.genre),image:'media/p'+f.id+'.jpg',saved:saved().includes(f.id),
            open:()=>details(f),sample:true};
    }
    function shelves(preview=false){
        const groups=[];
        const channels=ctx.lite()?[]:w.VelaLive.home();
        const library=ctx.lite()?[]:w.VelaLibrary.home(preview);
        if(ctx.get('libRows',true))groups.push(...library);
        if(ctx.get('tvRows',true))groups.push(...channels);
        if(ctx.get('inputRows',true)){
            const inputs=device.home();
            if(inputs.length)groups.push({id:'inputs',title:t('Entradas HDMI'),items:inputs,compact:true});
        }
        if(ctx.get('appRows',true)){
            const pins=device.pins();
            if(pins.length)groups.push({id:'apps',title:t('Aplicaciones'),items:pins,compact:true});
        }
        if(!ctx.lite() && ctx.get('samples',!ctx.native))groups.push({id:'demo',title:t('Cortos de Blender'),items:films.map(movie),sample:true});
        const data=ctx.get('shelves',{});
        return groups.map((r,i)=>{
            const key=r.id||r.title,pref=data[key]||{};
            return {key,title:pref.label||r.title,hidden:!!pref.hidden,
                resume:r.section==='resume',compact:pref.small==null?!!r.compact:!!pref.small,order:pref.order==null?i:pref.order,
                sample:r.sample,items:(r.items||[]).filter(Boolean).slice(0,ctx.get('performance')==='eco'?12:30)};
        }).filter(r=>r.items.length).sort((a,b)=>a.order-b.order);
    }
    function home(fav,restore){
        let rows=[],ri=-1,ci=0,first=0,top=[],cells=[],heading,hero,strip;
        let sample=false,hold=null,rotator=false,heroIndex=0,artTimer,artGeneration=0,queue;
        function remaining(item) {
            if(item.nextEpisode)return t('Siguiente episodio');
            if(!item.secondsLeft)return '';
            const minutes=Math.ceil(item.secondsLeft/60);
            return (minutes>=60?Math.floor(minutes/60)+' h ':'')+(minutes%60?minutes%60+' min':'');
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
            if(!item.loadBackdrop || ctx.get('performance')==='eco'){releaseArt();return;}
            artTimer=setTimeout(async()=>{
                if(ticket!==artGeneration||!art.isConnected||document.hidden||$('shell').classList.contains('open'))return;
                let url;
                try {url=await item.loadBackdrop();}catch(_){return;}
                if(ticket!==artGeneration||!art.isConnected||!url||!url.startsWith('blob:'))return;
                art.classList.add('panorama');art.hidden=false;art.src=url;
            },180);
        }
        function openFeatured(){
            positions.set(section,{featured:heroIndex});
            rows[0].items[heroIndex].open();
        }
        function feature(){
            const r=rows[0],item=r.items[heroIndex];
            hero.querySelector('.kind').textContent=r.title+'    ·    '+(heroIndex+1)+' / '+r.items.length;
            hero.querySelector('h1').textContent=item.title;
            hero.querySelector('p').textContent=item.subtitle||'';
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
            popup(item.title,item.subtitle,{buttons:[button(t('Marcar como visto'),async()=>{
                close();
                const ok=await item.markWatched().catch(()=>false);
                if(ctx===account)ctx.toast(t(ok?'Marcado como visto':'No se pudo marcar como visto'));
            })]});
        }
        function makeHero(){
            hero=element('section','hero');
            let a,b,meta;
            const cover=rows.find(r=>!r.sample);
            const firstItem=cover&&cover.items[0];
            const library=firstItem&&!fav&&!ctx.lite();
            rotator=!!(library && rows[0].resume && rows.length>1);
            if(rotator)heroIndex=Math.min(heroIndex,rows[0].items.length-1);
            sample=!library&&!fav&&!ctx.lite()&&rows.some(r=>r.sample);
            $('shell').className=sample?'home':'';
            if(sample){
                hero.append(element('div','kind','Blender Foundation'),element('h1','','Sintel'));
                meta=t('Fragmento')+'  ·  40 s  ·  HD  ·  '+t('Sin sonido');
                a=button('▶   '+t(ctx.get('clip',0)?'Continuar':'Reproducir prueba'),demo);
                b=button(t('Abrir emisión'),url);
            } else if(library) {
                hero.append(element('div','kind',cover.title),element('h1','ellipsis',firstItem.title));
                meta=firstItem.subtitle||'';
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
            hero.append(element('p','info ellipsis',meta),actions(...top));pane.append(hero);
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
            const r=rows[currentRow];if(!r)return;
            if(queue)queue.hidden=ri>=0;
            const line=element('div','line');
            heading=element('span','hint');
            line.append(element('h2','ellipsis',r.title),heading);strip.append(line);
            const list=element('div','cards'+(r.compact?' compact':''));
            const size=r.compact?5:7;
            first=Math.floor(ci/size)*size;
            r.items.slice(first,first+size).forEach((item,i)=>{
                const b=button('',()=>{
                    ri=currentRow;ci=first+i;select();
                    positions.set(section,{row:r.key||r.title,index:ci});
                    item.open();
                },'card');
                b.setAttribute('aria-label',item.title);
                b.append(element('span','fallback',item.title));
                if(item.image)b.append(image(item.image));
                if(item.saved)b.append(element('span','saved','♥'));
                if(r.resume) b.append(element('small','cardService',item.service||''),element('small','cardTime',remaining(item)));
                if(item.progress>0 && item.progress<1){
                    const p=element('i');p.style.width=(item.progress*100)+'%';b.append(p);
                }
                list.append(b);cells.push(b);
            });
            strip.append(list);
            if(rows.length>1){
                const controls=element('div','shelfNav');
                const focusRow=n=>{
                    if(rotator&&n===0){ri=-1;ci=0;refresh();return;}
                    ri=Math.max(0,Math.min(rows.length-1,n));ci=0;render();select();
                };
                controls.append(button('↑',()=>focusRow(currentRow-1)),element('span','',(currentRow+1)+' / '+rows.length),button('↓',()=>focusRow(currentRow+1)));
                line.append(controls);
            }
            if(r.items.length>size)line.append(button('›',()=>{ri=currentRow;ci=(first+size)%r.items.length;render();select();},'nextpage'));
        }
        function select(){
            if(ri<0){focus(top[ci]||top[0]);return;}
            if(!cells[ci-first])render();
            const r=rows[ri],item=r.items[ci];
            focus(cells[ci-first]);
            heading.textContent=item.title+'   ·   '+(ci+1)+' / '+r.items.length;
            if(item.markWatched)heading.textContent+='     ·     '+t('Mantén OK para marcar como visto');
            if(!sample&&hero&&!fav&&!ctx.lite()){
                hero.querySelector('h1').textContent=item.title;
                hero.querySelector('.kind').textContent=r.title;
                hero.querySelector('p').textContent=item.subtitle||'';
                top[0].onclick=()=>item.open();
                const progress=hero.querySelector('.resumeProgress');
                if(progress)progress.remove();
                paint(item);
            }
        }
        function refresh(){
            if(layer||hold||!pane)return;
            pane.textContent='';
            rows=fav?[
                {title:t('Biblioteca'),items:w.VelaLibrary.saved()},
                {title:t('Cortos guardados'),items:films.filter(f=>saved().includes(f.id)).map(movie)}
            ].filter(r=>r.items.length):shelves().filter(r=>!r.hidden);
            if(restore){
                const prior=positions.get(section);
                if(prior&&prior.featured!=null)heroIndex=prior.featured;
                else if(prior) {
                    ri=rows.findIndex(r=>(r.key||r.title)===prior.row);
                    if(ri>=0) ci=prior.index;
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
            dispose(){cancelHold();releaseArt();},
            suspend(){cancelHold();releaseArt();},resume:refresh,back(){
            cancelHold();
            if(ri>=0){ri=-1;ci=0;refresh();return true;}return false;
        },key(k,e){
            if(e.type==='keyup') {
                if(k!=='OK'||!hold)return false;
                const current=hold.button;cancelHold();
                if(current===document.activeElement)current.click();
                return true;
            }
            if(k!=='OK')cancelHold();
            if(k==='OK'){
                if(e.repeat||hold)return true;
                const button=document.activeElement,item=ri>=0?rows[ri].items[ci]:rotator?rows[0].items[heroIndex]:null;
                if(!item||!item.markWatched)button.click();
                else hold={button,timer:setTimeout(()=>{
                    hold=null;
                    if(!document.hidden&&document.activeElement===button&&button.isConnected)confirmWatched(item);
                },650)};
                return true;
            }
            if(k==='Menu'){ctx.go('settings',{tab:'layout'});return true;}
            if(rotator&&ri<0){
                if(k==='Left'&&heroIndex===0)return false;
                if(k==='Right'||k==='Left'){
                    heroIndex=(heroIndex+(k==='Left'?-1:1))%rows[0].items.length;
                    feature();return true;
                }
                if(k==='Down'){ri=1;ci=0;render();select();}
                return true;
            }
            if(rotator&&ri===1&&k==='Up'){ri=-1;ci=0;refresh();return true;}
            if(k==='Left' && ci===0)return false;
            if(k==='Down'&&ri<rows.length-1){ri++;ci=0;render();}
            if(k==='Up'&&ri>=0){ri--;ci=0;if(ri<0){refresh();return true;}render();}
            if(k==='Right')ci=Math.min(ri<0?1:rows[ri].items.length-1,ci+1);
            if(k==='Left')ci--;
            select();return true;
        }};
    }
    const norm=s=>String(s||'').normalize('NFD').replace(/[\u0300-\u036f]/g,'').trim().toLowerCase();
    function search(opts){
        const field=element('input'), row=element('div','searchLine'),results=element('section','results'),msg=element('p','hint');
        field.maxLength=80;field.placeholder=t(ctx.lite()?'Buscar aplicaciones':'Buscar películas, series y canales');field.setAttribute('aria-label',t('Buscar'));
        field.value=opts.query||'';
        const voice=button(t('Voz'),()=>ctx.go('voice'));
        row.append(field,voice);pane.append(row,msg,results);
        let all=[],index=-1,timer,version=0,from=0;
        function draw(){
            from=Math.floor(Math.max(index,0)/10)*10;results.textContent='';
            all.slice(from,from+10).forEach(item=>{
                const b=button('',item.open,'result');
                if(item.image)b.append(image(item.image));
                const cap=element('span','ellipsis',item.title);
                cap.append(element('small','ellipsis',item.subtitle||''));b.append(cap);
                results.append(b);
            });
            msg.textContent=all.length?(from+1)+'–'+Math.min(from+10,all.length)+' / '+all.length:t('Sin resultados');
        }
        async function run(){
            const seq=++version,term=field.value.trim(),gen=generation;
            results.textContent='';all=[];index=-1;
            const local=ctx.lite()||!ctx.get('samples',!ctx.native)?[]:films.filter(f=>norm(f.title).includes(norm(term))).map(movie);
            if(!term){all=local;draw();msg.textContent=t('Escribe para buscar');return;}
            msg.textContent=t('Buscando…');
            const groups=await Promise.all(ctx.sources().concat(device).map(async source=>{
                try{return await source.search(term)||[];}catch(_){return [];}
            }));
            if(gen!==generation||seq!==version||field.value.trim()!==term)return;
            const q=norm(term);
            const rank=it=>norm(it.title)===q?0:norm(it.title).startsWith(q)?1:2;
            all=groups.flat().concat(local).sort((a,b)=>rank(a)-rank(b)).slice(0,100);draw();
        }
        function select(i){
            const next=Math.max(-2,Math.min(all.length-1,i));
            index=next;
            if(index<0){focus(index===-1?field:voice);return;}
            if(index<from||index>=from+10)draw();
            focus(results.children[index-from]);
        }
        field.oninput=()=>{
            clearTimeout(timer);version++;all=[];results.textContent='';index=-1;
            msg.textContent=t('Buscando…');timer=setTimeout(run,380);
        };
        field.onkeydown=e=>{
            if(e.isComposing)return;
            if([13,40,65376,9,27,10009].includes(e.keyCode)){
                e.preventDefault();e.stopPropagation();
                if(e.keyCode===27||e.keyCode===10009)ctx.back();
                else if(all.length && !timerPending())select(0);
                else {
                    clearTimeout(timer);
                    const task=run(),token=version,gen=generation;
                    task.then(()=>{if(version===token&&generation===gen&&document.activeElement===field)select(all.length?0:-2);});
                }
            } else if(e.keyCode===37&&!field.selectionStart){e.preventDefault();ctx.rail();}
            else if(e.keyCode===39&&field.selectionStart===field.value.length){e.preventDefault();select(-2);}
        };
        function timerPending(){return msg.textContent===t('Buscando…');}
        run();
        return {focus:()=>select(index),dispose:()=>{version++;clearTimeout(timer);},key(k,e){
            if(e.type==='keyup')return false;
            if(k==='OK'){if(!e.repeat) document.activeElement.click();return true;}
            if(index===-2){if(k==='Left')select(-1);else if(k==='Down')select(0);return true;}
            if(k==='Left'&&index%2===0){ctx.rail();return true;}
            if(k==='Up'&&index<2)select(-1);
            else if(['Down','Right','Left','Up'].includes(k))select(index+({Down:2,Right:1,Left:-1,Up:-2}[k]));
            return true;
        }};
    }
    const settingsKeys=['start','clock','date','units','idle','performance','large','margin','contrast','motion','dense','language','libRows','tvRows','appRows','samples','inputRows','peek','resumePlex','resumeJellyfin','clean'];
    function backup(){
        const values={clock:true,libRows:true,tvRows:true,appRows:true,samples:!ctx.native,inputRows:true,peek:true,resumePlex:true,resumeJellyfin:true,
            start:'home',units:'C',idle:0,performance:'normal',margin:0,language:'es'};
        const data=settingsKeys.map(k=>ctx.get(k,values[k]===undefined?false:values[k]));
        // No names, credentials, source-specific keys or activity leave a profile.
        const str='V2-'+btoa(JSON.stringify(data));
        input(t('Copiar o restaurar'),t('Copia este código o pega el de otro perfil. Aceptar aplica sus ajustes de pantalla e inicio.'),str,val=>{
            try{
                if(!val.startsWith('V2-'))throw Error();
                const data=JSON.parse(atob(val.slice(3)));
                if(!Array.isArray(data)||![settingsKeys.length-1,settingsKeys.length].includes(data.length))throw Error();
                data.forEach((v,i)=>{
                    const allowed={
                        start:['home','live','inputs','antenna','apps'],units:['C','F'],idle:[0,5,10,20],
                        performance:['normal','eco','cinema'],margin:[0,2,4,6],language:['es','en','de','fr','pt','it']
                    }[settingsKeys[i]]||[true,false];
                    if(v!==null&&!allowed.includes(v))throw Error();
                });
                data.forEach((v,i)=>{if(v!==null)ctx.set(settingsKeys[i],v);});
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
    function settings(opts) {
        const lite=ctx.lite();
        let tab=section==='profiles'?'profiles':opts.tab||'root',pos=0,rows=[],selections=[];
        const main=element('section','settings'),desc=element('article'),list=element('div','options');
        pane.append(main);main.append(desc,list);
        function add(label,value,run,adjust){
            rows.push({label:t(label),value,run,adjust});
        }
        function change(k,v){
            ctx.set(k,v);ctx.style();ctx.refreshRail();draw();
        }
        function cycle(label,k,values,labels,d){
            const idx=Math.max(0,values.indexOf(ctx.get(k,d)));
            const step=dir=>change(k,values[(idx+values.length+dir)%values.length]);
            add(label,t(labels[idx]),()=>step(1),step);
        }
        function toggle(label,k,d=false){cycle(label,k,[true,false],['Sí','No'],d);}
        function sub(label,next){add(label,'›',()=>{selections.push(pos);pos=0;tab=next;draw();});}
        function dest(label,id,options){add(label,'›',()=>ctx.go(id,options));}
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
        function customize(){
            const groups=shelves();
            if(!groups.length)return;
            const data=ctx.get('shelves',{});
            groups.forEach((r,i)=>{
                const pref=()=>data[r.key]||(data[r.key]={});
                const replace=()=>{ctx.set('shelves',data);close();draw();};
                const move=dir=>{
                    const next=Math.max(0,Math.min(groups.length-1,i+dir));
                    groups.splice(i,1);groups.splice(next,0,r);
                    groups.forEach((g,n)=>{data[g.key]=Object.assign({},data[g.key],{order:n});});
                    pos=next;replace();
                };
                add(r.title,r.hidden?t('Oculta'):r.compact?t('Compacta'):t('Normal'),()=>{
                    popup(r.title,t('Usa izquierda o derecha en la lista para cambiar el orden.'),{buttons:[
                        button(t(r.hidden?'Mostrar':'Ocultar'),()=>{pref().hidden=!r.hidden;replace();}),
                        button(t(r.compact?'Normal':'Compacta'),()=>{pref().small=!r.compact;replace();}),
                        button(t('Nombre'),()=>input(t('Nombre'),'',r.title,text=>{pref().label=text;replace();},'text',34))
                    ]});
                },move);
            });
        }
        function draw(){
            rows=[];list.textContent='';desc.textContent='';
            let title='Ajustes',description='Personaliza Vela para este perfil.';
            const jump=(l,id)=>dest(l,id);
            switch(tab){
            case 'root':
                sub('Inicio y aspecto','layout');sub('Reloj y tiempo','widgets');sub('Fuentes y cuentas','sources');
                sub('Mando y voz','keys');sub('Perfiles','profiles');sub('Sistema','system');break;
            case 'layout':
                title='Inicio y aspecto';
                const starts=lite?['home','antenna','inputs','apps']:['home','live','antenna','inputs','apps'];
                cycle('Al abrir Vela','start',starts,starts.map(k=>ctx.labels[k]),'home');
                sub('Organizar filas','rows');
                if(!lite){toggle('Filas de biblioteca','libRows',true);toggle('Filas de TV','tvRows',true);toggle('Cortos de muestra','samples',!ctx.native);}
                toggle('Aplicaciones ancladas','appRows',true);
                toggle('Entradas en Inicio','inputRows',true);
                toggle('Vista previa en la barra','peek',true);
                sub('Lectura y movimiento','reading');break;
            case 'rows':
                title='Organizar filas';description='Usa izquierda o derecha en la lista para cambiar el orden.';customize();break;
            case 'reading':
                title='Lectura y movimiento';
                toggle('Texto grande','large');toggle('Más contraste','contrast');toggle('Reducir movimiento','motion');
                toggle('Vista compacta','dense');toggle('Carteles limpios','clean');
                cycle('Márgenes','margin',[0,2,4,6],['0 %','2 %','4 %','6 %'],0);
                cycle('Rendimiento','performance',['eco','normal','cinema'],['Esencial','Equilibrado','Cinemático'],'normal');
                break;
            case 'widgets':
                title='Reloj y tiempo';description='El tiempo usa la ciudad elegida y los datos de Open-Meteo.';
                toggle('Hora','clock',true);toggle('Fecha','date');
                add('Ciudad',ctx.get('city','')||t('Desactivado'),()=>input(t('Ciudad'),t('Se consulta Open-Meteo. Escribe el nombre o un guion para borrar.'),ctx.get('city',''),value=>{
                    weatherCache=null;close();change('city',value==='-'?'':value);
                },'text',52));
                cycle('Temperatura','units',['C','F'],['°C','°F'],'C');
                cycle('Salvapantallas','idle',[0,5,10,20],['Desactivado','5 min','10 min','20 min'],0);
                add('Vista previa','›',()=>ctx.rest());break;
            case 'sources':
                title='Fuentes y cuentas';
                description=ctx.vault&&ctx.get('remember',false)?'Las conexiones se guardan en este perfil de la TV.':'Las conexiones se mantienen solo durante esta sesión.';
                if(ctx.vault&&(!lite||ctx.get('remember',false)||ctx.get('erasePending',false)))
                    add(ctx.get('erasePending',false)?'Borrar conexiones':'Recordar conexiones',t(ctx.get('remember',false)?'Sí':'No'),connections);
                if(!lite){
                    jump('Plex y Jellyfin','library');
                    dest('Lista M3U','live',{source:'m3u'});dest('Xtream','live',{source:'xc'});
                    add('Abrir emisión','HTTPS',url);
                }
                jump('Antena','antenna');jump('Entradas HDMI','inputs');jump('Aplicaciones','apps');break;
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
                add('Prueba de vídeo','40 s',demo);add('Acerca de Vela','0.3.0 Beta',()=>{
                    popup('Vela · Samsung TV',t('Sintel y los carteles son muestras de Blender. El fragmento no incluye sonido. La TV necesita permisos para algunas funciones.')+'\n© Blender Foundation · CC BY 3.0/4.0 · Inter OFL 1.1 · Open-Meteo.',{buttons:[]});
                });break;
            }
            if(tab!=='root')add('Volver','‹',()=>ctx.back());
            const logo=image('icon.png');desc.append(logo,element('h1','',t(title)),element('p','',t(description)),
                element('span','hint',ctx.profileName(ctx.profileId)+'   ·   Vela 0.3.0 Beta   ·   '+t(lite?'Lite':'Completa')));
            pos=Math.min(pos,rows.length-1);
            const first=Math.max(0,Math.min(pos-3,rows.length-7));
            rows.slice(first,first+7).forEach((r,i)=>{
                const b=button('',()=>{pos=first+i;r.run();},'row');
                b.append(element('strong','ellipsis',r.label),element('span','ellipsis',r.value));
                b.onfocus=()=>{pos=first+i;};
                if(first+i===pos) b.dataset.sel='1';
                list.append(b);
            });
            if(rows.length>7)list.append(element('p','hint',(pos+1)+' / '+rows.length+'   ↑ ↓'));
            focus(list.querySelector('[data-sel]'));
            if(ctx.refreshClock)ctx.refreshClock();
        }
        function back(){
            if(tab==='root'||section==='profiles'&&tab==='profiles')return false;
            const parent={reading:'layout',rows:'layout',long:'keys',short:'keys'};
            tab=parent[tab]||'root';pos=selections.pop()||0;draw();return true;
        }
        draw();
        return {focus:()=>focus(list.querySelector('[data-sel]')),back,key(k,e){
            if(e.type==='keyup')return false;
            if(k==='OK'){if(!e.repeat)rows[pos].run();return true;}
            if(k==='Up'||k==='Down'){pos=Math.max(0,Math.min(rows.length-1,pos+(k==='Up'?-1:1)));draw();return true;}
            if((k==='Left'||k==='Right')&&rows[pos].adjust){rows[pos].adjust(k==='Left'?-1:1);return true;}
            if(k==='Left')return back();
            if(k==='Right'&&!e.repeat)rows[pos].run();
            return true;
        }};
    }
    async function weather(node){
        const city=ctx.get('city',''),unit=ctx.get('units','C'),key=city+'|'+unit,prof=ctx;
        if(!city){node.textContent='';if(request)request.abort();weatherCache=null;return;}
        if(request&&request.query===key)return;
        if(weatherCache&&weatherCache.key===key&&Date.now()<weatherCache.until){node.textContent=weatherCache.text;return;}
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
            const data=await load('https://api.open-meteo.com/v1/forecast?latitude='+Number(place.latitude)+'&longitude='+Number(place.longitude)+'&current=temperature_2m,weather_code,is_day&temperature_unit='+(unit==='F'?'fahrenheit':'celsius'));
            if(ctx!==prof||request!==job||ctx.get('city','')!==city)return;
            const val=data.current,c=val.weather_code;
            const icon=c===0?(val.is_day?'☀':'☾'):c<=3?'☁':c<50?'≋':c>=95?'ϟ':c>=71&&c<=77?'❄':'☂';
            const text=icon+'  '+Math.round(val.temperature_2m)+'°'+unit+'   '+String(place.name).slice(0,22);
            node.textContent=text;weatherCache={key,text,until:Date.now()+1800000};
        }catch(_){
            if(request===job&&ctx===prof)weatherCache={key,text:'',until:Date.now()+300000};
        }finally{clearTimeout(timeout);if(request===job)request=null;}
    }
    // The expanded rail only consults already loaded metadata. It never fetches posters.
    function peek(id) {
        if(id==='inputs')return device.home();
        if(id==='apps')return device.pins();
        if(id==='fav')return w.VelaLibrary.saved().concat(films.filter(f=>saved().includes(f.id)).map(movie));
        if(id==='live')return w.VelaLive.home().reverse().flatMap(row=>row.items);
        if(id==='home')return shelves(true).filter(r=>!r.hidden).flatMap(r=>r.items);
        if(['movies','series','library'].includes(id)){
            const titles=w.VelaLibrary.home(true).flatMap(row=>row.items);
            return titles.filter(item=>id==='library'||item.section===id);
        }
        return [];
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
    w.VelaHub={init,mount,unmount,reset,weather,peek,firstRun};
})(window);
