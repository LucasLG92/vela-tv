// Home customization is a local draft. The preview reuses artwork already in memory.
(function(root) {
    'use strict';
    root.VelaEditor=function({ctx,element,button,focus,input,close,image,pane,shelves,finish,t,sidebar=false}){
        const lite=ctx.lite(),storage=sidebar?(lite?'railLite':'railFull'):'shelves';
        const draft={shelves:{}};
        if(sidebar){
            // Copy only known section ids and layout fields into the draft.
            for(const {key,order,hidden} of ctx.railRows())draft.shelves[key]={order,hidden};
        }else draft.shelves=ctx.get(storage,{});
        const fields=lite?[]:[
            ['libRows','Filas de biblioteca',true],
            ['mergeResume','Unir «Seguir viendo»',true],
            ['resumePlex','Seguir viendo · Plex',true],
            ['resumeJellyfin','Seguir viendo · Jellyfin',true],
            ['tvRows','Filas de TV',true],
            ['liveNow','Ahora en TV',false],
            ['liveTonight','Esta noche',false]
        ];
        fields.push(['inputRows','Entradas en Inicio',true],['appRows','Aplicaciones ancladas',true]);
        if(!lite)fields.push(['samples','Cortos de muestra',!ctx.native]);
        if(!sidebar)for(const [key,,fallback] of fields)draft[key]=ctx.get(key,fallback);
        const box=element('section','editHome'),head=element('div','editHead'),tabs=element('div','editTabs');
        const left=element('div','editRows'),right=element('div','editTools'),foot=element('div','editFoot');
        const hint=element('span','hint'),counter=element('span','hint');
        head.append(element('h1','',t(sidebar?'Barra lateral':'Tu inicio')),counter);
        const body=element('div','editBody');body.append(left,right);
        box.append(head,tabs,body,foot);pane.append(box);
        let rows=[],area='list',tab=0,pos=0,tool=0,choice=0,hold=null,drag=null,items=[],tools=[];
        const pref=key=>draft.shelves[key]||(draft.shelves[key]={});
        const list=()=>tab?fields:rows;
        function cancelHold(){if(hold)clearTimeout(hold.timer);hold=null;}
        function activate(n){
            cancelHold();stopMove(false);tab=n;pos=tool=0;area='list';draw();
        }
        const sections=(sidebar?['Restablecer orden y visibilidad']:['Organizar filas','Contenido']).map((label,i)=>{
            const b=button(t(label),()=>{
                if(sidebar)draft.shelves={};
                activate(i);
            },'editTab');tabs.append(b);return b;
        });
        if(sidebar)tabs.append(element('span','hint',t('Inicio y Ajustes permanecen fijos.')));
        function save(){
            if(sidebar){
                ctx.set(storage,draft.shelves);ctx.refreshRail();
            }else for(const k of Object.keys(draft))ctx.set(k,draft[k]);
            finish();
        }
        const buttons=[button(t('Guardar cambios'),save),button(t('Cancelar'),finish)];
        foot.append(...buttons,hint);
        function stopMove(undo){
            if(!drag)return;
            if(undo){draft.shelves=drag.before;pos=drag.position;}
            drag=null;
        }
        function startMove(){
            if(tab||rows.length<2)return;
            drag={before:JSON.parse(JSON.stringify(draft.shelves)),position:pos};
            area='list';draw();
        }
        function move(step){
            const to=pos+step;
            if(to<0||to>=rows.length)return;
            const prev=rows[pos];rows.splice(pos,1);rows.splice(to,0,prev);
            rows.forEach((r,n)=>{pref(r.key).order=n;});pos=to;draw();
        }
        function pick(i){
            const old=pos;pos=i;
            if(drag){pos=old;move(i-old);stopMove(false);draw();return;}
            if(tab){const key=fields[pos][0];draft[key]=!draft[key];area='list';}
            else {tool=0;area='tools';}
            draw();
        }
        function focusActive(){
            const target=area==='tabs'?sections[tab]:area==='foot'?buttons[choice]:
                area==='tools'?tools[tool]:items[pos];
            focus(target||sections[tab]);
        }
        function add(label,value,run){
            const b=button('',run,'editTool');
            b.append(element('span','ellipsis',t(label)),element('small','ellipsis',value||''));
            right.append(b);tools.push(b);
        }
        function railPreview(r){
            const strip=element('div','editRail');
            for(const key of ['home',...rows.filter(x=>!x.hidden).map(x=>x.key),'settings']){
                const icon=ctx.railIcon(key);
                if(key===r.key)icon.classList.add('selected');
                strip.append(icon);
            }
            right.append(element('h2','',t('Vista previa')),strip);
            add('Mover','↑  ↓',startMove);
            if(r.key!=='apps')add(r.hidden?'Mostrar':'Ocultar','',()=>{pref(r.key).hidden=!r.hidden;draw();});
            else right.append(element('p','hint',t('Aplicaciones siempre está disponible.')));
        }
        function preview(r){
            const art=element('div','editArt'+(r.compact?' wide':''));
            for(const it of r.items.slice(0,4)){
                const tile=element('div','');
                if(it.image&&/^(media\/|blob:|file:|data:image\/)/i.test(it.image))tile.append(image(it.image));
                else tile.append(element('span','ellipsis',String(it.title||'').slice(0,12)));
                art.append(tile);
            }
            right.append(art);
            add(r.hidden?'Mostrar':'Ocultar','',()=>{pref(r.key).hidden=!r.hidden;draw();});
            add('Tamaño',t(r.compact?'Compacta':'Normal'),()=>{pref(r.key).small=!r.compact;draw();});
            add('Nombre',r.title,()=>input(t('Nombre'),'',r.title,value=>{
                pref(r.key).label=value;close();draw();
            },'text',34));
            if(rows.length>1)add('Mover','↑  ↓',startMove);
        }
        function draw(){
            items=[];tools=[];left.textContent='';right.textContent='';
            rows=sidebar?ctx.railRows(draft.shelves):shelves(true,draft);
            const data=list();
            pos=Math.max(0,Math.min(data.length-1,pos));
            if(!data.length&&area!=='foot')area='tabs';
            sections.forEach((b,i)=>b.classList.toggle('chosen',tab===i));
            counter.textContent=data.length?(pos+1)+' / '+data.length:'';
            hint.textContent=t(drag?'↑ ↓ Mover   ·   OK Guardar   ·   Atrás Cancelar':
                tab?'Los cambios se aplican al guardar.':'Mantén OK para mover');
            const from=Math.max(0,Math.min(pos-3,data.length-6));
            if(!data.length){
                left.append(element('p','',t('Aún no hay filas disponibles.')));
                right.append(element('p','',t('Activa una fuente en Contenido o conecta una biblioteca para mostrar sus filas.')));
                const b=button(t('Contenido'),()=>activate(1));right.append(b);
                items.push(b);
            }
            data.slice(from,from+6).forEach((item,n)=>{
                const i=from+n;
                const b=button('',()=>pick(i),'editRow'+(drag&&i===pos?' moving':''));
                const label=tab?t(item[1]):item.title;
                b.append(element('span','handle',tab?'':drag&&i===pos?'↕':'⠿'),
                    element('strong','ellipsis',label),
                    element('small','',tab?t(draft[item[0]]?'Sí':'No'):item.hidden?t('Oculta'):item.compact?t('Compacta'):''));
                b.classList.toggle('chosen',i===pos);b.setAttribute('aria-label',label);
                items[i]=b;left.append(b);
            });
            if(tab){
                right.append(element('h2','',t('Vista previa')));
                const visible=rows.filter(r=>!r.hidden);
                if(!visible.length)right.append(element('p','',t('Aún no hay filas disponibles.')));
                for(const r of visible.slice(0,5))right.append(element('div','previewRow ellipsis',r.title));
                right.append(element('p','hint',t('Solo aparecen filas cuando hay contenido disponible.')));
            } else if(sidebar)railPreview(rows[pos]);
            else if(data.length)preview(rows[pos]);
            focusActive();
        }
        function back(){
            cancelHold();
            if(drag){stopMove(true);draw();}
            else if(area==='tools'||area==='foot'){area='list';draw();}
            else finish();
            return true;
        }
        draw();
        return {focus:focusActive,cancelHold,back,dispose(){cancelHold();box.remove();},
            key(k,e){
                if(e.type==='keyup'){
                    if(k==='OK'&&hold){
                        const selected=hold.at;cancelHold();
                        if(selected===document.activeElement)selected.click();
                    }
                    return true;
                }
                if(k!=='OK')cancelHold();
                const delta=k==='Down'||k==='Right'?1:-1;
                if(drag){
                    if(k==='Up'||k==='Down')move(delta);
                    else if(k==='OK'&&!e.repeat){stopMove(false);draw();}
                    return true;
                }
                if(k==='OK'){
                    if(e.repeat||hold)return true;
                    if(area==='list'&&!tab&&rows.length>1){
                        const at=document.activeElement;
                        hold={at,timer:setTimeout(()=>{
                            hold=null;
                            if(!document.hidden&&at.isConnected&&at===document.activeElement)startMove();
                        },650)};
                    }else document.activeElement.click();
                    return true;
                }
                if(area==='tabs'){
                    if(!sidebar&&(k==='Left'||k==='Right')){activate(1-tab);area='tabs';}
                    else if(k==='Down')area=list().length?'list':'foot';
                    else if(k==='Up')area='foot';
                }else if(area==='foot'){
                    if(k==='Left'||k==='Right')choice=1-choice;
                    else if(k==='Up')area=list().length?'list':'tabs';
                    else if(k==='Down')area='tabs';
                }else if(area==='tools'){
                    if(k==='Left')area='list';
                    else if(k==='Up'||k==='Down'){
                        if(tool+delta<0)area='tabs';
                        else if(tool+delta>=tools.length){choice=0;area='foot';}
                        else tool+=delta;
                    }
                }else{
                    if(k==='Left')area='tabs';
                    else if(k==='Right'){
                        if(tab){pick(pos);return true;}
                        area='tools';tool=0;
                    }else if(k==='Up'||k==='Down'){
                        const next=pos+delta;
                        if(next<0)area='tabs';
                        else if(next>=list().length){choice=0;area='foot';}
                        else {pos=next;draw();return true;}
                    }
                }
                focusActive();return true;
            }};
    };
})(window);
