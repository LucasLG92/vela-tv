/* Samsung Smart TV integrations. Only public Web APIs, tested separately from browser previews. */
(function () {
    'use strict';
    let current, context, catalogue = [], ports = [], appState = '', appRequest = 0, appTimeout;
    const MAX_PINS = 12;
    const none = () => {};
    const norm = s => String(s || '').normalize('NFD').replace(/[\u0300-\u036f]/g, '').trim().toLowerCase();
    const api = key => {
        try { return context && context.native && window.tizen && window.tizen[key]; }
        catch (_) { return null; }
    };
    function element(parent, tag, cls, label) {
        const node = document.createElement(tag);
        node.className = cls;
        if (label != null) node.textContent = label;
        parent.appendChild(node);
        return node;
    }
    const symbols = {
        inputs:'<path d="M3 7h18v6l-4 4H7l-4-4zM7 10v2m3-2v2m4-2v2m3-2v2"/>',
        screen:'<rect x="2" y="4" width="20" height="13" rx="2.5"/><path d="M12 17v3m-5 0h10"/>',
        computer:'<rect x="4" y="4" width="16" height="12" rx="1.5"/><path d="M4 16 2 19h20l-2-3m-9 1h2"/>',
        console:'<path d="M9 7h6c4-3 6 3 7 9 0 4-2.5 4-5.5-.5h-9C4.5 20 2 20 2 16 3 10 5 4 9 7ZM6 11h4m-2-2v4m7-1h.1m2-2h.1"/>',
        box:'<rect x="2" y="6" width="20" height="12" rx="3"/><path d="m10 9 5 3-5 3z"/>',
        antenna:'<path d="M6 4a9 9 0 0 0 0 13M18 4a9 9 0 0 1 0 13M9 7a5 5 0 0 0 0 7M15 7a5 5 0 0 1 0 7M12 12v9m-3 0h6"/><circle cx="12" cy="10.5" r="1.5"/>',
        apps:'<rect x="3" y="3" width="7" height="7" rx="2"/><rect x="14" y="3" width="7" height="7" rx="2"/><rect x="3" y="14" width="7" height="7" rx="2"/><rect x="14" y="14" width="7" height="7" rx="2"/>',
        voice:'<rect x="9" y="2" width="6" height="13" rx="3"/><path d="M5 11a7 7 0 1 0 14 0m-7 7v4m-3 0h6"/>',
        home:'<path d="M3 10 12 3 21 10v11h-6v-8H9v8H3Z"/>',
        folder:'<path d="M3 5h7l3 3h8v11H3Z"/>',
        search:'<circle cx="10.5" cy="10.5" r="7"/><path d="M16 16l5 5"/>',
        video:'<rect x="2" y="5" width="20" height="14" rx="3"/><path d="M10 9v6l5-3z"/>'
    };
    function symbol(parent, name) {
        // Only static SVG paths are placed in markup. TV labels always use textContent.
        element(parent, 'span', 'dv-symbol').innerHTML =
            '<svg viewBox="0 0 24 24" aria-hidden="true">' + symbols[name] + '</svg>';
    }
    function pinnedIds() {
        const ids = context && context.get('pinnedApps', []);
        return Array.isArray(ids) ? Array.from(new Set(ids)) : [];
    }
    function hiddenIds() {
        const ids=context && context.get('hiddenApps',[]);
        return new Set(Array.isArray(ids)?ids:[]);
    }
    function activePins() {
        const hidden=hiddenIds();
        return pinnedIds().filter(id => !hidden.has(id) && catalogue.some(a=>a.id===id)).slice(0,MAX_PINS);
    }
    function movePin(from,to) {
        const ids=activePins();
        if (![from,to].every(i => Number.isInteger(i) && i>=0 && i<ids.length) || from===to) return false;
        ids.splice(to,0,ids.splice(from,1)[0]);
        context.set('pinnedApps',ids);
        context.changed();
        return true;
    }
    function appItems(list) {
        return list.map(app => ({
            title:app.name, subtitle:context.t('Aplicaciones'), image:app.icon,
            open() {
                const c = context;
                const manager = api('application');
                const failed = () => {
                    if (context === c && c) c.toast(c.t('Abre la aplicación desde Smart Hub.'));
                };
                if (!manager || typeof manager.launch !== 'function') { failed(); return; }
                try { manager.launch(app.id, none, failed); }
                catch (_) { failed(); }
            }
        }));
    }
    function scanApps() {
        const manager = api('application'), token = ++appRequest;
        clearTimeout(appTimeout);
        appState = 'loading';
        const finish = (state, result) => {
            if (token !== appRequest) return;
            ++appRequest;
            clearTimeout(appTimeout);
            catalogue = result || [];
            appState = state;
            if (current && current.renderApps) current.renderApps();
            if (context) context.changed();
        };
        if (!manager || typeof manager.getAppsInfo !== 'function') {
            finish('unavailable');
            return;
        }
        let own = 'VelaTVQ80B.Vela';
        try { own = manager.getCurrentApplication().appInfo.id || own; } catch (_) {}
        const fail = () => finish('failed');
        appTimeout = setTimeout(fail, 7000);
        try {
            manager.getAppsInfo(list => {
                if (token !== appRequest) return;
                const unique = new Map();
                for (const app of list || []) {
                    if (!app || app.show === false || !app.id || !app.name || app.id === own || unique.has(app.id)) continue;
                    const path = String(app.iconPath || '');
                    const icon = /^(file:\/\/)?\/[A-Za-z0-9_]/i.test(path) && /\.(png|jpe?g|webp)$/i.test(path)
                        ? (path.startsWith('/') ? 'file://' + path : path) : '';
                    unique.set(app.id, {id:app.id, name:app.name, icon});
                }
                finish('ready', Array.from(unique.values()).sort((a,b) => a.name.localeCompare(b.name)));
            }, fail);
        } catch (_) { fail(); }
    }

    // One focus model across buttons, lists and the four screens. Never replace shell navigation.
    function panel(c, section) {
        const root = element(c.pane, 'section', 'dv dv-' + section);
        const t = text => c.t(text);
        let rows = [], last, requested = false;
        const p = {
            c, t, root, section,
            alive: () => c.preview ? root.isConnected : current === p,
            owns: () => root.contains(document.activeElement),
            clear() {
                requested = requested && p.owns();
                rows = [];
                last = null;
                root.textContent = '';
            },
            row(parent, cls) {
                const row = element(parent, 'div', 'dv-row ' + cls);
                rows.push(row);
                return row;
            },
            button(row, label, action, cls, focus) {
                const b = element(row, 'button', cls || 'dv-action', label);
                b.type = 'button';
                b.onclick = () => { if (p.alive()) action(); };
                b.onfocus = () => { last = b; requested = true; if (focus) focus(); };
                if (requested && !last) b.focus({preventScroll:true});
                return b;
            },
            focus() {
                requested = true;
                const dest = last || root.querySelector('button:not([hidden])');
                if (dest) dest.focus({preventScroll:true});
            },
            select(node) {
                last = node;
                if (requested) p.focus();
            },
            back: () => false,
            key(k, e) {
                if (!p.alive()) return false;
                if (p.intercept && p.intercept(k,e)) return true;
                if (e && e.type === 'keyup') return false;
                if (k === 'Back') return p.back();
                if (k === 'OK') {
                    if (last && !(e && e.repeat)) last.click();
                    return true;
                }
                if (!['Left','Right','Up','Down'].includes(k)) return false;
                const r = rows.findIndex(row => row.contains(last));
                if (r < 0) { p.focus(); return true; }
                const col = Array.prototype.indexOf.call(rows[r].children, last);
                const to = k === 'Down' ? r+1 : k === 'Up' ? r-1 : r;
                const i = k === 'Left' ? col-1 : k === 'Right' ? col+1 : col;
                if (i < 0) c.rail();
                else if (rows[to]) {
                    const cells = rows[to].children;
                    if (to === r && i >= cells.length) return true;
                    const target = cells[Math.min(i, cells.length-1)];
                    if (target) target.focus({preventScroll:true});
                }
                return true;
            }
        };
        return p;
    }
    function hero(p, glyph, kind, title, copy) {
        const wrap = element(p.root, 'div', 'dv-hero');
        const text = element(wrap, 'div', 'dv-copy');
        element(text, 'span', 'kind', kind);
        element(text, 'h1', '', title);
        const description = element(text, 'p', '', copy);
        const actions = p.row(text, 'dv-actions');
        const stage = element(wrap, 'div', 'dv-stage');
        symbol(stage, glyph);
        return {stage, actions, description};
    }
    function tile(p, row, glyph, name, sub, action, focus) {
        const b = p.button(row, '', action, 'dv-tile', focus);
        symbol(b, glyph);
        const labels = element(b, 'span', 'dv-labels');
        element(labels, 'strong', '', name);
        if (sub) element(labels, 'small', '', sub);
        return b;
    }
    function featureGrid(p, options, drawButton, start, columns, rows, selectPage) {
        const count = columns * rows;
        const page = Math.floor(start / count);
        const pages = Math.ceil(options.length / count);
        const grid = element(p.root, 'div', 'dv-grid');
        let initial;
        for (let i=page*count; i<Math.min(options.length,(page+1)*count); i++) {
            if (i % columns === 0) p.row(grid,'dv-cells');
            const button = drawButton(grid.lastChild,options[i],i);
            if (i === start) initial = button;
        }
        if (pages > 1) {
            const bar = p.row(p.root,'dv-pages');
            if (page) p.button(bar,'‹  ' + p.t('Anterior'),() => selectPage((page-1)*count));
            if (page+1 < pages) p.button(bar,p.t('Siguiente') + '  ›',() => selectPage((page+1)*count));
            element(p.root, 'span', 'dv-count', (page+1) + ' / ' + pages);
        }
        if (initial) p.select(initial);
    }
    function applications(p) {
        const {c,t} = p;
        let index = 0, updatePin, hold, handled = false, pressed, apps=[], managing=false, restoring=false, favorites=false;
        function filterPins() {
            const id=apps[index].id;
            favorites=!favorites;
            render(id);
        }
        function setHidden(id,hide) {
            const hidden=hiddenIds();
            if (hide) {
                hidden.add(id);
                c.set('pinnedApps',pinnedIds().filter(n=>n!==id));
            } else hidden.delete(id);
            c.set('hiddenApps',Array.from(hidden));
            managing=false;
            c.changed();
            render();
        }
        function organize(direction=0) {
            const app=apps[index];
            if (!app) return;
            managing=true;
            p.clear();
            const ids=activePins(), pos=ids.indexOf(app.id);
            const note=pos<0?t('Puedes ocultar esta aplicación en tu perfil sin desinstalarla.'):
                t('Posición en la barra')+'   '+(pos+1)+' / '+ids.length;
            const {actions}=hero(p,'apps',t('Organizar'),app.name,note);
            const up=pos>0 && p.button(actions,'↑  '+t('Subir en la barra'),()=>{movePin(pos,pos-1);organize(-1);});
            const down=pos>=0 && pos+1<ids.length && p.button(actions,'↓  '+t('Bajar en la barra'),()=>{movePin(pos,pos+1);organize(1);});
            p.button(actions,t('Ocultar en Vela'),()=>setHidden(app.id,true));
            const back=p.button(actions,t('Volver'),()=>p.back());
            // Repeated OK keeps moving the same app; reaching the end never reverses it.
            if(direction)p.select((direction>0?down:up)||back);
        }
        p.back=()=>{
            if (favorites && !managing && !restoring) {filterPins();return true;}
            if (!managing && !restoring) return false;
            if (restoring) { index=0;favorites=false; }
            const keep=managing && apps[index] && apps[index].id;
            managing=restoring=false;
            render(keep);
            return true;
        };
        function toggle() {
            const app = apps[index];
            if (!app) return;
            if (restoring) return setHidden(app.id,false);
            let ids = activePins();
            if (ids.includes(app.id)) ids = ids.filter(id => id !== app.id);
            else if (ids.length >= MAX_PINS) { c.toast(t('Ya tienes 12 accesos. Desancla una aplicación para añadir otra.'));return; }
            else ids.push(app.id);
            c.set('pinnedApps', ids);
            c.changed();
            render();
        }
        function render(keepId) {
            if (!p.alive()) return;
            clearTimeout(hold);hold=null;
            managing=false;
            p.clear();
            if (!catalogue.length) {
                apps=[];favorites=restoring=false;
                const loading = appState === 'loading';
                const title = loading ? t('Buscando apps…') : t('Smart Hub');
                const copy = !c.native ? t('Abre Vela instalada en tu Samsung para consultar las aplicaciones que comparte el televisor.')
                    : loading ? t('Consultando las aplicaciones del televisor.')
                    : t('El televisor no ha compartido aplicaciones. Pulsa Inicio en el mando y entra en Apps.');
                const {actions} = hero(p, 'apps', t('Aplicaciones'), title, copy);
                p.button(actions,t('Volver a Inicio'),() => c.go('home'));
                if (c.native && !loading) p.button(actions,t('Actualizar'),scanApps);
                return;
            }
            const hidden=hiddenIds();
            const concealed=catalogue.filter(a=>hidden.has(a.id));
            if (!concealed.length) restoring=false;
            const ids=activePins();
            if (!ids.length || restoring) favorites=false;
            apps=restoring?concealed:favorites?ids.map(id=>catalogue.find(a=>a.id===id)):catalogue.filter(a=>!hidden.has(a.id));
            const swap=()=>{restoring=!restoring;index=0;render();};
            if (keepId) {
                const found=apps.findIndex(app=>app.id===keepId);
                if (found>=0 || favorites) index=Math.max(0,found);
            }
            if (!apps.length) {
                const {actions}=hero(p,'apps',t('Aplicaciones'),t('Aplicaciones ocultas'),t('Elige qué aplicaciones volver a mostrar en tu perfil.'));
                p.button(actions,t('Restaurar'),swap);
                return;
            }
            index = Math.min(index,apps.length-1);
            const manager=api('application');
            const canLaunch = manager && typeof manager.launch === 'function';
            const top = element(p.root, 'div', 'dv-top');
            const heading = element(top, 'div', 'dv-overview');
            const headingText=restoring?t('Aplicaciones ocultas'):favorites?t('Favoritos'):t('Tus aplicaciones');
            const selection=element(heading,'h2','');
            p.root.setAttribute('aria-label',headingText+' · '+apps.length);
            element(heading, 'p', '', restoring?t('Elige qué aplicaciones volver a mostrar en tu perfil.'):canLaunch ? t('OK para abrir · Mantén OK para fijar o quitar') : t('Samsung gestiona la apertura desde Smart Hub.'));
            const actions = p.row(top,'dv-actions');
            const pin = p.button(actions, '', toggle);
            if (!restoring) p.button(actions,t('Organizar'),organize);
            if (!restoring && ids.length) {
                const filter=p.button(actions,favorites?t('Ver todas'):'★  '+t('Favoritos'),filterPins);
                filter.setAttribute('aria-pressed',String(favorites));
            }
            if (concealed.length) p.button(actions,restoring?t('Volver'):t('Ocultas')+' · '+concealed.length,swap);
            if (!restoring) p.button(actions, t('Actualizar'),scanApps);
            updatePin = () => {
                selection.textContent=restoring || favorites ? headingText+' · '+apps.length : apps[index].name;
                pin.textContent = restoring?t('Restaurar'):ids.includes(apps[index].id) ? '★  ' + t('Desanclar') : '☆  ' + t('Anclar');
                pin.setAttribute('aria-label',pin.textContent + ' · ' + apps[index].name);
            };
            updatePin();
            featureGrid(p,apps,(row,app,i) => {
                const b = p.button(row,'',() => restoring?setHidden(app.id,false):appItems([app])[0].open(),'dv-app',() => { index=i; updatePin(); });
                b.setAttribute('aria-label',app.name+(ids.includes(app.id)?' · '+t('Posición en la barra')+' '+(ids.indexOf(app.id)+1):''));
                const logo = element(b,'span','dv-logo',Array.from(app.name)[0].toUpperCase());
                if (app.icon) {
                    const img = element(logo,'img','');
                    img.alt = '';
                    img.onload = () => logo.classList.add('has-icon');
                    img.onerror = () => img.remove();
                    img.src = app.icon;
                }
                const caption=element(b,'span','dv-caption');
                if (ids.includes(app.id)) {
                    const star=element(caption,'span','dv-star','★');
                    element(star,'span','',' '+(ids.indexOf(app.id)+1)).hidden=!favorites;
                }
                element(caption,'span','dv-title',app.name);
                return b;
            },index,6,3,i => {index=i; render();});
        }
        p.intercept = (k,e) => {
            if (k==='Menu' && !managing && !restoring && apps.length && (!e || e.type!=='keyup')) {organize();return true;}
            if (k !== 'OK' || !e) {
                if (!e || e.type !== 'keyup') {clearTimeout(hold);hold=null;}
                return false;
            }
            if (e.type === 'keyup' && handled) {
                handled = false;
                if (hold) {clearTimeout(hold);hold=null;if (document.activeElement === pressed) pressed.click();}
                return true;
            }
            if (e.type !== 'keydown' || !document.activeElement.classList.contains('dv-app')) return false;
            if (!e.repeat) {
                handled = true;pressed = document.activeElement;
                clearTimeout(hold);
                hold = setTimeout(() => {
                    hold=null;
                    if (p.alive() && document.activeElement===pressed && p.owns()) toggle();
                },620);
            }
            return true;
        };
        p.cleanup = p.suspend = () => {clearTimeout(hold);hold=null;pressed=null;handled=false;};
        p.renderApps = () => render(apps[index] && apps[index].id);
        render();
        if (appState !== 'loading' && c.native) scanApps();
    }

    function alias(port) {
        const label=context.get('hdmiAlias'+port,'');
        return typeof label==='string'?label.slice(0,32).trim():'';
    }
    // VIDEOSOURCE only identifies the port. A user label can suggest artwork,
    // never a connection, a brand name, or a signal that Samsung did not report.
    function portArt(name) {
        const slug=norm(name);
        if (/\b(nintendo|switch|ps[1-5]?|playstation|xbox|wii|console|consola)\b/.test(slug)) return 'console';
        if (/\b(pc|mac|macbook|imac|laptop|computer|ordenador|portatil)\b/.test(slug)) return 'computer';
        if (/\b(mecool|chromecast|firestick|apple tv|fire tv|roku|shield|box)\b/.test(slug)) return 'box';
        return 'screen';
    }
    // Home, HDMI and antenna share a single SystemInfo lookup. Neither discovering
    // a port nor selecting its card on Home calls TVWindow.show / setSource.
    let inputRequest=null,inputCache=null,inputTime=0;
    function invalidateInputs(){
        if(inputRequest){
            clearTimeout(inputRequest.timer);
            inputRequest.listener=inputRequest.preview=null;
            inputRequest=null;
        }
        ports=[];inputCache=null;inputTime=0;
    }
    document.addEventListener('visibilitychange',()=>{if(document.hidden)invalidateInputs();});
    window.addEventListener('pagehide',invalidateInputs);
    function videoInputs(data){
        if(!data || !Array.isArray(data.connected))return null;
        const found=new Map();
        function add(src,connected){
            if(!src || (src.type!=='HDMI'&&src.type!=='TV'))return;
            if(src.type==='HDMI' && (!Number.isInteger(src.number)||src.number<1||src.number>2147483647))return;
            const key=src.type==='TV'?'TV':'HDMI '+src.number;
            // Samsung reports signal=null in SystemInfo even for a connected cable.
            // Never infer a live picture, and let an explicit disconnected state win.
            if(found.has(key)&&(src.type==='TV'||!found.get(key).connected))return;
            found.set(key,{src,connected:connected && src.signal!==false});
        }
        for(const src of data.connected)add(src,true);
        for(const src of data.disconnected||[])add(src,false);
        return Array.from(found.values()).sort((a,b)=>a.src.number-b.src.number);
    }
    function queryInputs(force,listener){
        if(!context||!context.native||document.hidden)return;
        if(inputRequest){
            // There is at most one visible hardware panel.
            if(listener)inputRequest.listener=listener;
            return;
        }
        const age=Date.now()-inputTime;
        if(!force && inputTime && age>=0 && age<(inputCache?15000:1000)){
            if(listener)listener(inputCache);
            return;
        }
        const c=context,info=api('systeminfo');
        const request=inputRequest={listener};
        const done=data=>{
            if(inputRequest!==request||c!==context)return;
            clearTimeout(request.timer);
            inputRequest=null;
            if(document.hidden)return;
            try {inputCache=videoInputs(data);}catch(_){inputCache=null;}
            inputTime=Date.now();
            const detected=(inputCache||[]).filter(v=>v.src.type==='HDMI'&&v.connected).map(v=>v.src.number);
            const changed=ports.length!==detected.length||ports.some((n,i)=>detected[i]!==n);
            ports=detected;
            const notify=request.listener;request.listener=null;
            if(notify)notify(inputCache);
            if(request.preview)request.preview(inputCache);
            if(changed&&context===c)c.changed();
        };
        if(!info||typeof info.getPropertyValue!=='function'){done(null);return;}
        request.timer=setTimeout(()=>done(null),6000);
        try {info.getPropertyValue('VIDEOSOURCE',done,()=>done(null));}
        catch(_){done(null);}
    }
    function refreshInputs(force=false){
        // pageshow may immediately follow either start or visibilitychange.
        // Hidden views have already invalidated their snapshot, so no delay on wake.
        const age=Date.now()-inputTime;
        if(context&&context.get('inputRows',true))queryInputs(force&&age>=1000);
    }
    function sources(p, initial) {
        const {c,t} = p, aerial = p.section === 'antenna';
        const info = api('systeminfo'), tv = api('tvwindow');
        const discovery=!!(info && typeof info.getPropertyValue==='function');
        const enabled=!!(discovery && tv && typeof tv.show==='function' && typeof tv.setSource==='function' && typeof tv.hide==='function');
        const canList=discovery && (!aerial || enabled);
        let options = [], index = 0, generation = 0, timer, overlayTimer, busy, visible, full;
        let status, display, preview, label, previewing, usb, editing, portKey;
        const normal = () => {
            if (full) c.fullscreen(false);
            full = visible = busy = false;
            p.root.classList.remove('dv-full','dv-previewing');
            if (display) display.hidden = true;
            if (preview) preview.textContent=t('Vista previa');
            if (status) status.textContent=portKey ? options[index].title : label;
            clearTimeout(overlayTimer);
        };
        const hide = () => {try {tv.hide(none,none,'MAIN');} catch (_) {}};
        function close(next) {
            const used = visible || busy, op=++generation;
            clearTimeout(timer);
            normal();
            if (!used) { if (next) next();return; }
            if (!next) { hide();return; }
            let done = false;
            const resume = () => {
                if (done || generation!==op || !p.alive()) return;
                done = true;clearTimeout(timer);next();
            };
            timer = setTimeout(resume,1500);
            try {tv.hide(resume,resume,'MAIN');} catch (_) {resume();}
        }
        function open(wide) {
            if (busy) return;
            if (visible && full === wide) {close();return;}
            const entry = options[index];
            if (!entry || !entry.connected) {c.toast(t('Comprueba la conexión en el televisor.'));return;}
            if (visible) { close(() => open(wide)); return; }
            const op = ++generation;
            busy = true;
            status.textContent = t('Conectando…');
            const valid = () => p.alive() && op===generation;
            const fail = () => {
                if (!valid()) return;
                close();
                c.toast(t('No se pudo mostrar la señal. Comprueba la fuente en el televisor.'));
            };
            const rect = wide ? ['0%','0%','100%','100%'] : previewRect(previewing);
            timer = setTimeout(fail,9000);
            try {
                tv.show(() => {
                    if (!valid()) {if (!current || !current.tvBusy || !current.tvBusy()) hide();return;}
                    try {
                        tv.setSource(entry.src, source => {
                            if (!valid()) return;
                            clearTimeout(timer);
                            if (source && source.signal===false) {fail();return;}
                            busy = false;visible = true;full = wide;
                            if (wide) {
                                c.fullscreen(true);
                                p.root.classList.add('dv-full');
                                display.hidden = false;
                                overlayTimer=setTimeout(() => {display.hidden=true;},3500);
                            } else {
                                p.root.classList.add('dv-previewing');
                                preview.textContent=t('Cerrar vista');
                                status.textContent=t('Vista previa activa');
                            }
                        },fail,'MAIN');
                    } catch (_) {fail();}
                },fail,rect,'MAIN',wide?'BEHIND':'FRONT');
            } catch (_) {fail();}
        }
        function previewRect(node) {
            // Derive coordinates from layout, independent of the short entrance transform.
            const host = document.getElementById('tv');
            const bounds = host.getBoundingClientRect();
            let x=0,y=0;
            for (let v=node;v && v!==host;v=v.offsetParent) {x+=v.offsetLeft;y+=v.offsetTop;}
            const sx=bounds.width/1920, sy=bounds.height/1080;
            return [(bounds.left+x*sx)/window.innerWidth,(bounds.top+y*sy)/window.innerHeight,
                node.offsetWidth*sx/window.innerWidth,node.offsetHeight*sy/window.innerHeight].map(n => (n*100).toFixed(3)+'%');
        }
        function rename(port) {
            close();
            editing=true;portKey=null;
            p.clear();
            const view=hero(p,'inputs',t('Nombre personalizado'),'HDMI '+port,t('Este nombre solo se aplica a tu perfil.'));
            const input=document.createElement('input');
            input.className='dv-rename';
            input.maxLength=32;
            input.autocomplete='off';
            input.placeholder='HDMI '+port;
            input.setAttribute('aria-label',t('Nombre personalizado'));
            input.value=alias(port);
            view.actions.before(input);
            function save(value) {
                if (!p.alive() || !editing) return;
                c.set('hdmiAlias'+port,value.trim().slice(0,32));
                c.changed();
                p.back();
            }
            const first=p.button(view.actions,t('Guardar'),()=>save(input.value));
            if (input.value) p.button(view.actions,t('Restablecer'),()=>save(''));
            p.button(view.actions,t('Cancelar'),()=>p.back());
            input.onkeydown=e=>{
                if ([10009,27,461].includes(e.keyCode) || e.key==='Escape') { e.preventDefault();p.back(); }
                else if ([13,40,65376].includes(e.keyCode) || e.key==='Enter'||e.key==='ArrowDown') {e.preventDefault();first.focus();}
                e.stopPropagation();
            };
            input.focus();
        }
        function exploreUSB() {
            close();
            portKey=null;
            usb=usbPanel(p,() => { usb=null;render();p.focus(); });
        }
        // A single, stable 16:9 surface is shared across the three layouts.
        // Focus changes move the highlight and copy only. TVWindow needs a click.
        function switcher() {
            const saved=c.get('hdmiStyle','cards');
            const mode=['monitor','cinema'].includes(saved)?saved:'cards';
            const vertical=mode==='monitor';
            const wrap=element(p.root,'div','dv-switch dv-'+mode);
            const summary=element(wrap,'div','dv-summary');
            const kind=element(summary,'span','dv-state');
            const title=element(summary,'h1','');
            previewing=element(wrap,'div','dv-stage');
            const artwork=element(previewing,'span','dv-art');
            status=element(previewing,'span','dv-status');
            const actions=p.row(wrap,'dv-actions');
            const first=Math.max(0,Math.min(index-1,options.length-4));
            const shown=options.slice(first,first+4);
            let row, lastConnected;
            function describe() {
                const entry=options[index], active=entry.connected;
                const name=alias(entry.src.number);
                label=active?t('Conectado'):t('Sin conexión');
                kind.textContent=(name?entry.title+'  ·  ':'')+label;
                kind.classList.toggle('dv-linked',active);
                title.textContent=name||entry.title;
                display.textContent='‹   '+t('Volver')+'    ·    '+title.textContent;
                const glyph=active?portArt(name):'screen';
                if (artwork.dataset.glyph!==glyph) {
                    artwork.dataset.glyph=glyph;
                    artwork.textContent='';
                    symbol(artwork,glyph);
                }
                status.textContent=entry.title;
                // Keep the action row while moving between similar ports.
                if (lastConnected===active) return;
                lastConnected=active;
                actions.textContent='';
                preview=null;
                if (active && enabled) {
                    p.button(actions,t('Ver ahora'),()=>open(true));
                    preview=p.button(actions,t('Vista previa'),()=>open(false));
                }
                p.button(actions,t('Renombrar'),()=>rename(options[index].src.number));
                p.button(actions,t('Actualizar'),()=>refresh(true));
            }
            describe();
            if (mode==='cards') element(wrap,'h2','',t('Tus conexiones'));
            row=p.row(wrap,'dv-ports');
            function select(next) {
                if (next===index) return;
                if (busy||visible) close();
                row.children[index-first].classList.remove('dv-active');
                index=next;
                row.children[index-first].classList.add('dv-active');
                describe();
            }
            shown.forEach((entry,i)=>{
                const name=alias(entry.src.number);
                const state=entry.connected?t('Conectado'):t('Sin conexión');
                const focus=()=>select(first+i);
                const b=tile(p,row,entry.connected?portArt(name):'screen',name||entry.title,
                    (name?entry.title+' · ':'')+state,()=>{
                        focus();
                        if (!entry.connected) c.toast(t('Comprueba la conexión en el televisor.'));
                        else if (!enabled) c.toast(t('Abre esta entrada desde el menú Fuente de Samsung.'));
                        else open(true);
                    },focus);
                b.classList.toggle('dv-active',index===first+i);
                if (entry.connected) b.classList.add('dv-linked');
            });
            tile(p,row,'folder',t('Explorar USB'),t('Vídeos locales'),exploreUSB);
            const focusPort=()=>row.children[index-first].focus({preventScroll:true});
            const focusActions=()=>actions.firstChild.focus({preventScroll:true});
            portKey=k=>{
                const active=document.activeElement;
                if (actions.contains(active)) {
                    if ((!vertical&&k==='Down')||(vertical&&(k==='Up'||(k==='Left'&&active===actions.firstChild)))) {
                        focusPort();return true;
                    }
                    return false;
                }
                if (!row.contains(active)) return false;
                if (vertical&&k==='Left') {c.rail();return true;}
                if ((!vertical&&k==='Up')||(vertical&&k==='Right')) {focusActions();return true;}
                const usbFocused=active===row.lastChild;
                const step=k===(vertical?'Down':'Right')?1:k===(vertical?'Up':'Left')?-1:0;
                if (!step) return false;
                const next=(usbFocused?first+shown.length:index)+step;
                if (next<0) {
                    if (!vertical) c.rail();
                } else if (next>=first && next<first+shown.length) {
                    row.children[next-first].focus({preventScroll:true});
                } else if (next<options.length) {
                    close();index=next;render();
                } else if (!usbFocused) row.lastChild.focus({preventScroll:true});
                else if (vertical) focusActions();
                return true;
            };
            p.select(row.children[index-first]);
        }
        function render(message) {
            if (!p.alive()) return;
            p.clear();
            display = element(p.root,'button','dv-return','');
            display.hidden = true;
            display.onclick = () => {close();p.focus();};
            portKey=null;
            const entry = options[index];
            if (!aerial && !message && entry) {switcher();return;}
            const selected = !message && entry && entry.connected;
            label = message || (selected ? t('Conectado') : t('Sin conexión'));
            const custom=entry && !aerial && alias(entry.src.number);
            const kind = custom ? entry.title+' · '+t('Nombre personalizado'):aerial ? t('Televisión') : t('Fuentes');
            const title = custom || (entry ? entry.title : aerial ? t('Antena') : t('Entradas HDMI'));
            const copy = !canList ? t('Con la aplicación instalada, Vela consulta las fuentes que comparte el televisor. Desde el navegador puedes usar el menú Fuente de Samsung.')
                : aerial ? t('Vuelve al canal sintonizado. Para cambiar de canal o buscar emisoras, usa la televisión en directo de Samsung.')
                : t('Conecta el dispositivo, enciéndelo y pulsa Actualizar.');
            const view = hero(p,p.section,kind,title,copy);
            previewing = view.stage;
            status = element(view.stage,'span','dv-status',label);
            preview = null;
            if (selected) {
                p.button(view.actions,t('Ver ahora'),() => open(true));
                preview = p.button(view.actions,t('Vista previa'),() => open(false));
            }
            if (canList) p.button(view.actions,t('Actualizar'),()=>refresh(true));
            else p.button(view.actions, t('Volver a Inicio'), () => c.go('home'));
            if (aerial) {
                if (!c.lite()) p.button(view.actions,t('Guía de TV'),() => c.go('live'));
            } else {
                tile(p,p.row(p.root,'dv-sources'),'folder',t('Explorar USB'),t('Vídeos locales'),exploreUSB);
            }
            display.textContent='‹   '+t('Volver')+'    ·    '+title;
        }
        function refresh(force=false) {
            close();
            if (!canList) {render(t('Solo en la aplicación'));return;}
            const op = ++generation;
            const done = data => {
                if (op!==generation || !p.alive()) return;
                ++generation;
                const old = options[index];
                options=(data||[]).filter(v=>v.src.type===(aerial?'TV':'HDMI')).map(({src,connected})=>
                    ({src,connected,title:aerial?t('Antena'):'HDMI '+src.number}));
                index = old ? options.findIndex(item => item.title===old.title) : options.findIndex(item=>item.src.number===initial);
                initial=null;
                if (index<0) index=Math.max(0,options.findIndex(item => item.connected));
                render(data ? (options.length ? '' : t('Sin fuentes disponibles')) : t('Acceso no disponible'));
            };
            render(t('Consultando…'));
            if(c.preview && inputRequest)inputRequest.preview=done;
            else queryInputs(force,done);
        }
        const leave = event => {
            if (document.hidden || (event.type==='focusin' && !p.owns())) {
                if (visible || busy) close();
            }
        };
        document.addEventListener('visibilitychange',leave);
        document.addEventListener('focusin',leave);
        p.cleanup = () => {
            if(inputRequest){
                if(c.preview)inputRequest.preview=null;
                else inputRequest.listener=null;
            }
            document.removeEventListener('visibilitychange',leave);
            document.removeEventListener('focusin',leave);
            if (usb) usb.close();
            close();
        };
        p.suspend = () => { if (visible || busy) close(); };
        p.resume = () => { if (p.alive() && !editing && !usb && !visible && !busy && !document.hidden)refresh(); };
        p.tvBusy=()=>visible||busy;
        p.back = () => {
            if (editing) {editing=false;render();p.focus();return true;}
            if (usb) return usb.back();
            if (!busy && !visible) return false;
            close();p.focus();return true;
        };
        p.intercept = (key,event) => {
            if (event && event.type==='keyup') return false;
            if (editing && key==='Up') { p.root.querySelector('input').focus();return true; }
            if (full) {
                if (key==='Back'||key==='Stop') p.back();
                else {
                    display.hidden = false;
                    clearTimeout(overlayTimer);
                    overlayTimer=setTimeout(() => {display.hidden=true;},3500);
                }
                return true;
            }
            return portKey ? portKey(key) : false;
        };
        refresh();
    }

    // Storage is queried only after an explicit USB action. Never persist paths or file names.
    function usbPanel(p, leave) {
        const {c,t} = p, fs = api('filesystem'), stack=[];
        let request = 0, timer;
        const clean = s => typeof s === 'string' && s && !/^[.]|[\x00-\x1f\\/]/.test(s);
        function close() { ++request; clearTimeout(timer); }
        function back() {
            close();
            if (stack.length) {stack.pop();read();}
            else leave();
            return true;
        }
        function draw(message, items=[], index=0) {
            p.clear();
            const top = element(p.root,'div','dv-top');
            const overview = element(top,'div','dv-overview');
            element(overview,'h2','',stack.length ? stack[stack.length-1].title : t('Vídeos USB'));
            element(overview,'p','',message);
            const buttons=p.row(top,'dv-actions');
            p.button(buttons,'‹  '+t('Volver'),back);
            if (fs) p.button(buttons,t('Actualizar'),read);
            featureGrid(p,items,(row,entry) => {
                return tile(p,row,entry.file?'video':'folder',entry.title,
                    entry.file?entry.title.split('.').pop().toUpperCase():t('Abrir'),() => {
                        if (!entry.file) {stack.push(entry);read();return;}
                        try {
                            const uri=fs.toURI(entry.path);
                            if (!/^file:\/\/\/[^/]/i.test(uri)) throw new Error();
                            c.playFile(uri,entry.title);
                        } catch (_) { c.toast(t('No se pudo abrir el archivo de la unidad USB.')); }
                    });
            },index,3,4,i => draw(message,items,i));
        }
        function read() {
            close();
            if (!fs || !fs.listStorages || !fs.listDirectory || !fs.toURI) {
                draw(t('Para abrir vídeos del USB, usa Vela instalada en el televisor.'));
                return;
            }
            const token = request;
            function done(message, items) {
                if (token!==request || !p.alive()) return;
                close();
                draw(message,items);
            }
            const fail=() => done(t('Revisa la unidad USB y el permiso de almacenamiento externo.'));
            draw(t('Consultando…'));
            timer=setTimeout(fail,10000);
            try {
                if (!stack.length) {
                    fs.listStorages(stores => {
                        const devices=(stores||[]).filter(s => s.type==='EXTERNAL' && s.state==='MOUNTED' &&
                            clean(s.label) && s.label.startsWith('removable_'));
                        done(devices.length?t('Elige una unidad para ver sus vídeos.'):t('Conecta una memoria USB y pulsa Actualizar.'),
                            devices.map((s,i) => ({title:'USB '+(i+1),path:s.label})));
                    },fail);
                } else {
                    const path=stack[stack.length-1].path;
                    // Ask for folders and media separately to avoid per-file synchronous stat calls.
                    fs.listDirectory(path,folders => {
                        if (token!==request || !p.alive()) return;
                        try {
                            fs.listDirectory(path,files => {
                                if (token!==request || !p.alive()) return;
                                const dirs=folders.filter(clean).sort();
                                const videos=files.filter(name => clean(name) && /\.(mp4|m4v|mkv|avi|webm|mov|ts|m2ts|mpg|mpeg)$/i.test(name)).sort();
                                const entries=dirs.concat(videos).map((title,i) => ({title, path:path+'/'+title,file:i>=dirs.length}));
                                done(entries.length ? t('Elige una carpeta o un vídeo.') : t('Esta carpeta no contiene vídeos compatibles.'),entries);
                            },fail,{isFile:true});
                        } catch (_) {fail();}
                    },fail,{isDirectory:true});
                }
            } catch (_) {fail();}
        }
        read();
        return {back, close};
    }

    function voiceCommands(p) {
        const {c,t} = p;
        let voice, active = false;
        try {voice = c.native && window.webapis && window.webapis.voiceinteraction;} catch (_) {}
        const supported = !!(voice && voice.setCallback && voice.listen);
        const actions = [
            ['home',t('Inicio'),() => c.go('home')],
            ['search',t('Buscar'),() => c.search('')],
            ['apps',t('Aplicaciones'),() => c.go('apps')],
            ['inputs',t('Entradas HDMI'),() => c.go('inputs')]
        ];
        let buttons=[];
        const available = () => active && p.alive() && p.owns() && !document.hidden;
        const callbacks = {
            onupdatestate() {return available()?'List':'None';},
            onchangeappstate(state) {
                if (!available()) return false;
                if (state==='Search') c.search('');
                else if (state==='Setting') c.go('settings');
                else if (state==='Home') c.go('home');
                else return false;
                return true;
            },
            onnavigation(dir) {
                const k={NAV_LEFT:'Left',NAV_RIGHT:'Right',NAV_UP:'Up',NAV_DOWN:'Down'}[dir];
                return !!(available() && k && p.key(k));
            },
            onselection(n) {
                if (!available()) return false;
                const target=n===0?document.activeElement:buttons[n===-1?buttons.length-1:n-1];
                if (!buttons.includes(target)) return false;
                target.click();return true;
            },
            onrequestcontentcontext() {
                if (!available() || !voice.buildVoiceInteractionContentContextResponse) return '';
                try {
                    // Only these four fixed labels, never a user's files, app list, library or profile.
                    return voice.buildVoiceInteractionContentContextResponse(actions.map((a,i) =>
                        ({positionX:i,positionY:0,title:a[1],alias:[],bFocused:buttons[i]===document.activeElement})));
                } catch (_) {return '';}
            },
            ontitleselection(title) {
                if (!available()) return false;
                const index=actions.findIndex(a => norm(a[1])===norm(title));
                if (index<0) return false;
                actions[index][2]();return true;
            }
        };
        function disable() {
            active=false;
            // VoiceInteraction provides setCallback/listen but no unlisten. Detach this view.
            try {voice.setCallback({onupdatestate:()=>'None'});} catch (_) {}
        }
        function toggle() {
            if (active) disable();
            else {
                try {voice.setCallback(callbacks);voice.listen();active=true;}
                catch (_) {disable();c.toast(t('Revisa el asistente de voz y el idioma del televisor.'));return;}
            }
            draw();
        }
        function draw() {
            p.clear();
            const title = active ? t('Di «Selecciona Inicio»') : t('Control por voz');
            const copy = !supported ? t('El asistente de Samsung necesita una aplicación instalada, un mando con micrófono y un idioma compatible. También puedes usar los accesos del mando.')
                : active ? t('Pulsa el micrófono del mando y di el nombre de una opción de abajo. Los comandos se desactivan al salir de esta pantalla.')
                : t('Activa los comandos para elegir una de estas cuatro opciones con el asistente de Samsung. Vela comparte sus nombres con el asistente.');
            const view=hero(p,'voice',t('Mando Samsung'),title,copy);
            element(view.stage,'span','dv-status',active?t('Comandos activos'):supported?t('Listo para activar'):t('Usa el mando'));
            if (supported) p.button(view.actions, active?t('Desactivar'):t('Activar comandos'),toggle);
            p.button(view.actions,t('Buscar con teclado'),() => c.search(''));
            const row = p.row(p.root,'dv-sources');
            buttons=actions.map(([glyph,label,action],i) => tile(p,row,glyph,label,'0'+(i+1),action));
        }
        p.cleanup=()=>{if (active) disable();};
        draw();
    }

    function unmount() {
        const old = current;
        current = null;
        if (!old) return;
        if (old.cleanup) old.cleanup();
        old.root.remove();
    }
    function reset() {
        unmount();
        ++appRequest;
        clearTimeout(appTimeout);
        catalogue=[];
        invalidateInputs();
        appState='';
        context=null;
    }
    function init(c) {
        reset();
        context=c;
        if (c.native) scanApps();
        else appState='unavailable';
    }
    function mount(c, section, options={}) {
        unmount();
        context=c;
        current=panel(c,section);
        if (section==='apps') applications(current);
        else if (section==='voice') voiceCommands(current);
        else sources(current,options.port);
        return current;
    }
    function previewPanel(pane,section){
        const p=panel({...context,pane,preview:true},section);
        if(section==='apps')applications(p);
        else sources(p);
        return ()=>{if(p.cleanup)p.cleanup();};
    }
    window.VelaDevice = {
        previewPanel,
        init, mount, unmount, reset, refreshInputs,
        movePin,
        unpin(index) {
            const ids=activePins();
            if (!Number.isInteger(index) || index<0 || index>=ids.length) return false;
            ids.splice(index,1);
            context.set('pinnedApps',ids);
            context.changed();
            return true;
        },
        home() {
            const c=context;
            return ports.map(port=>{
                const custom=alias(port), name='HDMI '+port;
                return {id:'hdmi-'+port,port,status:c.t('Conectado'),title:custom||name,
                    subtitle:custom?name+' · '+c.t('Nombre personalizado'):c.t('Entradas HDMI'),
                    open() {if(context===c&&ports.includes(port))c.go('inputs',{port});}};
            });
        },
        pins() {
            const byId=new Map(catalogue.map(a => [a.id,a]));
            return appItems(activePins().map(id => byId.get(id)).filter(Boolean));
        },
        search(q) {
            const query=norm(q), hidden=hiddenIds();
            return query ? appItems(catalogue.filter(a => !hidden.has(a.id) && norm(a.name).includes(query)).slice(0,20)) : [];
        }
    };
}());
