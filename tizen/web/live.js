// Vela TV. Channel data stays in memory. An installed profile can opt into saving a connection.
(function (w) {
    'use strict';
    const MIN = 60000, HOUR = 60 * MIN, DAY = 24 * HOUR, PAGE = 6, SPAN = 3 * HOUR;
    const MB = 1024 * 1024, MAX_CHANNELS = 4000, MAX_SHOWS = 24000;
    const pad = x => String(x).padStart(2,'0');
    const time = ms => pad(new Date(ms).getHours()) + ':' + pad(new Date(ms).getMinutes());
    const date = ms => { const d = new Date(ms); return pad(d.getDate()) + '/' + pad(d.getMonth() + 1); };
    const clamp = (n, max) => Math.max(0, Math.min(n, max));
    const clean = v => String(v || '').replace(/\[\/?(?:COLOR|B|I)(?: [^\]]*)?\]/ig, '').replace(/\s+/g, ' ').trim().slice(0, 170);
    const fold = s => clean(s).normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase();
    const secure = (s, base) => {
        if (!s || typeof s !== 'string' || s.length > 4096 || /[\u0000-\u001f\\]/.test(s)) return '';
        try {
            const u = new URL(s, base);
            if (u.protocol === 'https:' && !u.username && !u.password) return u.href;
        } catch (_) {}
        return '';
    };
    // A browser preview may display its media URL in developer tools. It is
    // restricted to public links. Never pass a subscription URL to HTML video.
    function permitted(url) {
        if (!url || app.native) return url;
        return publicURL(url);
    }
    function publicURL(value) {
        const url = secure(value);
        if (!url) return '';
        const u = new URL(url);
        if (u.hash) return '';
        for (const k of u.searchParams.keys()) {
            if (/user|pass|token|key|auth|secret|sig|credential|session|license/i.test(k)) return '';
        }
        let path;
        try { path = decodeURIComponent(u.pathname); } catch (_) { return ''; }
        if (/\/(?:live|movie|series|timeshift)\/[^/]+\/[^/]+\/|\/(?:player_api|get|xmltv)\.php\b|\/[^/]+\/[^/]+\/\d+\.(?:ts|m3u8)$/i.test(path)) return '';
        return url;
    }
    // Opaque identifiers keep names, playlist addresses and tokens out of preferences.
    function id(s) {
        let v = 2166136261;
        for (let i = 0; i < s.length; i++) v = Math.imul(v ^ s.charCodeAt(i), 16777619);
        return (v >>> 0).toString(36);
    }

    function catalogue(source) {
        const channels = [], groups = new Map(), lookup = new Map();
        const suffix = /(?:[\s·|._-]+|\s*[\[(])(?:4k|uhd|2160p?|fhd|full hd|1080[pi]?|hd|720p?|sd|480p?|backup|h\.?26[45]|hevc)[\])]?\s*$/i;
        function add(name, group, logo, epg, url, archive) {
            if (!name || !url) return;
            let title = name;
            while (suffix.test(title)) title = title.replace(suffix, '').trim();
            title = title || name;
            const key = fold(title), eid = fold(epg);
            group = group || 'TV';
            const groupId = id(source + '|' + group);
            const identity = id(source + '|' + key + '|' + (eid || groupId));
            let c = lookup.get(identity);
            if (!c) {
                if (channels.length >= MAX_CHANNELS) return;
                c = {id:identity, title, key, eid, groupId, image:logo, variants:[], shows:[]};
                channels.push(c);
                lookup.set(identity, c);
                groups.set(groupId, group);
            }
            if (!c.image) c.image = logo;
            if (c.variants.length >= 6 || c.variants.some(v => v.url === url)) return;
            const quality = /4k|uhd|2160/i.test(name) ? 4 : /fhd|full hd|1080/i.test(name) ? 3 :
                /hd|720/i.test(name) ? 2 : 1;
            c.variants.push({url, quality, archive});
            c.variants.sort((a,b) => b.quality - a.quality);
        }
        return {channels, lookup, groups, add};
    }

    function attrs(s) {
        const out = Object.create(null);
        s.replace(/([\w-]+)\s*=\s*(?:"([^"]*)"|'([^']*)')/g,
            (_, k, v, t) => {out[k.toLowerCase()] = (v || t || '').trim(); return '';});
        return out;
    }
    function titleOffset(line) {
        let quote = "";
        for (let i=0;i<line.length;i++) {
            if (quote) { if (line[i]===quote) quote=""; }
            else if (line[i]==='"' || line[i]==="'") quote=line[i];
            else if (line[i]===",") return i;
        }
        return -1;
    }
    // Keep only the incomplete line and its EXTINF fields between network chunks.
    function playlistReader(cfg, db) {
        let info, name, guide = '', tail = '';
        function parse(line) {
            if (!line) return;
            if (line.length>10000) {info=null;return;}
            if (/^#EXTM3U/i.test(line)) {
                const a = attrs(line);
                guide = permitted(secure((a['x-tvg-url'] || a['url-tvg'] || '').split(',')[0], cfg.url));
            } else if (/^#EXTINF:/i.test(line)) {
                info = attrs(line);
                const comma = titleOffset(line);
                name = clean(comma < 0 ? info['tvg-name'] : line.slice(comma + 1)) || clean(info['tvg-name']);
            } else if (/^#EXTGRP:/i.test(line) && info) {
                info['group-title'] = line.slice(8);
            } else if (line[0] !== '#' && info) {
                const url = permitted(secure(line, cfg.url));
                const days = clamp(+info['catchup-days'] || +info['timeshift'] || 0, 7);
                const replay = days && info['catchup-source'] && {days, pattern:info['catchup-source'], append:info.catchup === 'append'};
                db.add(name, clean(info['group-title']), permitted(secure(info['tvg-logo'], cfg.url)), clean(info['tvg-id']), url, replay);
                info = null;
            }
        }
        return {
            push(chunk) {
                const text=tail+chunk;
                let i=0, end;
                while ((end=text.indexOf('\n',i))!==-1) {
                    parse(text.slice(i,end).trim());
                    i=end+1;
                }
                tail=text.slice(i);
                if(tail.length>65536)throw Error();
            },
            finish(){parse(tail.trim());return guide;}
        };
    }

    // Xtream exposes a JSON array, sometimes many MB long. Keep a single record,
    // parse it with JSON.parse and drop unused provider metadata immediately.
    function arrayReader(consume) {
        let state='start', depth=0, quoted=false, escaped=false, tail='', first=true;
        return {
            push(chunk) {
                let from=0;
                for(let i=0;i<chunk.length;i++){
                    const ch=chunk[i];
                    if(state!=='array'){
                        if(/\s/.test(ch))continue;
                        if(state==='end'||ch!=='[')throw Error();
                        state='array';from=i+1;continue;
                    }
                    if(quoted){
                        if(escaped)escaped=false;
                        else if(ch==='\\')escaped=true;
                        else if(ch==='"')quoted=false;
                    }else if(ch==='"')quoted=true;
                    else if(ch==='{'||ch==='[')depth++;
                    else if(depth && (ch==='}'||ch===']'))depth--;
                    else if(!depth && (ch===','||ch===']')){
                        const entry=tail+chunk.slice(from,i);
                        if(!first || ch===',' || entry.trim())consume(JSON.parse(entry));
                        first=false;tail='';from=i+1;
                        if(ch===']')state='end';
                    }
                }
                if(state==='array'){
                    tail+=chunk.slice(from);
                    if(tail.length>128*1024)throw Error();
                }
            },
            finish(){if(state!=='end')throw Error();}
        };
    }

    // Reject oversized responses while receiving them, including chunked XMLTV.
    async function read(url, max, task, consume, deadline=25000) {
        const controller = new AbortController();
        task.controllers.add(controller);
        const timeout = setTimeout(() => controller.abort(), deadline);
        try {
            const r = await w.fetch(url, {signal:controller.signal, credentials:'omit', cache:'no-store',
                referrerPolicy:'no-referrer', redirect:'error'});
            if (!r.ok || Number(r.headers.get('content-length')) > max) throw Error();
            let text = '', work=0;
            // Return to the TV event loop during long, already-buffered downloads.
            async function deliver(chunk) {
                if(controller.signal.aborted)throw Error();
                if(!consume){text+=chunk;return;}
                for(let i=0;i<chunk.length;i+=32768){
                    const portion=chunk.slice(i,i+32768);
                    consume(portion);work+=portion.length;
                    if(work>=65536){
                        work-=65536;
                        await new Promise(resolve=>setTimeout(resolve,0));
                        if(controller.signal.aborted)throw Error();
                    }
                }
            }
            if (r.body && r.body.getReader) {
                const reader = r.body.getReader(), decoder = new TextDecoder();
                let bytes = 0;
                for (;;) {
                    const part = await reader.read();
                    if (part.done) break;
                    bytes += part.value.byteLength;
                    if (bytes > max || controller.signal.aborted) throw Error();
                    // Some TV stacks deliver a large response as one Uint8Array.
                    // Decode bounded slices instead of duplicating the full response.
                    for(let i=0;i<part.value.length;i+=65536){
                        await deliver(decoder.decode(part.value.subarray(i,i+65536),{stream:true}));
                    }
                }
                await deliver(decoder.decode());
            } else {
                const size = Number(r.headers.get('content-length'));
                if (!size || size > 4 * MB) throw Error();
                const body = await r.text();
                if (body.length > max) throw Error();
                await deliver(body);
            }
            return text;
        } finally {
            clearTimeout(timeout);
            controller.abort();
            task.controllers.delete(controller);
        }
    }

    async function xtream(cfg, db, task) {
        const host = cfg.url.replace(/\/+$/, '');
        const user = encodeURIComponent(cfg.user), pass = encodeURIComponent(cfg.pass);
        const q = '?username=' + user + '&password=' + pass;
        const api = host + '/player_api.php' + q + '&action=';
        const groups = new Map();
        try {
            const entries = JSON.parse(await read(api + 'get_live_categories', MB, task));
            for (const g of entries) groups.set(String(g.category_id), clean(g.category_name));
        } catch (_) { /* Optional metadata. Keep numbered categories when unavailable. */ }
        if (task !== request) throw Error();
        const path = user + '/' + pass + '/';
        const streams = arrayReader(row=>{
            if (!row || !/^\d+$/.test(row.stream_id) || (row.stream_type && row.stream_type !== 'live')) return;
            const cat = String(row.category_id || '');
            const group = groups.get(cat) || (/^\d+$/.test(cat) ? 'TV ' + cat : 'TV');
            const days = +row.tv_archive === 1 && clamp(+row.tv_archive_duration || 0, 7);
            const replay = days && {days, base:host + '/timeshift/' + path, stream:row.stream_id};
            const live = host + '/live/' + path + row.stream_id;
            const logo = secure(row.stream_icon);
            const name = clean(row.name);
            // Never use a URL containing Xtream credentials as a DOM image.
            const image = logo.includes(pass) || logo.includes(user) ||
                logo.includes(cfg.pass) || logo.includes(cfg.user) ? '' : logo;
            const epg = clean(row.epg_channel_id);
            db.add(name, group, image, epg, live + '.m3u8', replay);
            db.add(name, group, image, epg, live + '.ts', replay);
        });
        await read(api + 'get_live_streams',8*MB,task,streams.push);
        streams.finish();
        return host + '/xmltv.php' + q;
    }

    function replayUrl(c, p) {
        if (!p || p.end > Date.now() || p.end - p.start > 12 * HOUR) return '';
        for (const v of c.variants) {
            const a = v.archive;
            if (!a || p.start < Date.now() - a.days * DAY) continue;
            if (a.base) {
                const d = new Date(p.start);
                const stamp = d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate()) +
                    ':' + time(p.start).replace(':','-');
                return a.base + Math.ceil((p.end - p.start)/MIN) + '/' + stamp + '/' + a.stream + '.ts';
            }
            const values = {start:p.start, utc:p.start, end:p.end, utcend:p.end,
                duration:p.end - p.start, now:Date.now(), timestamp:Date.now(), lutc:Date.now()};
            const path = a.pattern.replace(/\$?\{([a-z]+)\}/g, (m,k) =>
                Object.prototype.hasOwnProperty.call(values,k) ? String(Math.floor(values[k]/1000)) : m);
            if (!/[{}]/.test(path)) return permitted(secure(a.append ? v.url + path : path, v.url));
        }
        return '';
    }

    function xmlTime(s) {
        const m = /^(\d{4})(\d\d)(\d\d)(\d\d)(\d\d)(\d\d)?(?:\s*(Z|[+-]\d{4}))?$/.exec(s);
        if (!m) return NaN;
        const z = m[7] || 'Z';
        const offset = z === 'Z' ? 0 : (z[0] === '+' ? 1 : -1) * (Number(z.slice(1,3))*60 + Number(z.slice(3)));
        return Date.UTC(+m[1],+m[2]-1,+m[3],+m[4],+m[5],+m[6] || 0) - offset*MIN;
    }
    function decode(text) {
        const entities = {amp:'&',lt:'<',gt:'>',quot:'"',apos:"'"};
        return text.replace(/&(amp|lt|gt|quot|apos|#\d+|#x[\da-f]+);/gi, (_,k) => {
            if (k[0] !== '#') return entities[k.toLowerCase()];
            const n = parseInt(k.slice(k[1] === 'x' ? 2 : 1), k[1] === 'x' ? 16 : 10);
            return n > 0 && n <= 0x10ffff ? String.fromCodePoint(n) : '';
        });
    }
    function xmlReader(db, cfg) {
        const links = new Map(), titles = new Map(), now = Date.now();
        const stations = new Map(), assigned = new Map(), shows = new Map();
        function link(key,channel) {
            if (!links.has(key)) links.set(key,[]);
            const targets=links.get(key);
            if (targets.length < 12 && !targets.includes(channel)) targets.push(channel);
        }
        function artwork(data) {
            const icon = /<icon\b[^>]*>/i.exec(data);
            const url = icon && permitted(secure(decode(attrs(icon[0]).src || '')));
            return url && (!cfg.pass || ![cfg.pass,cfg.user,encodeURIComponent(cfg.pass),encodeURIComponent(cfg.user)].some(v => url.includes(v))) ? url : '';
        }
        db.channels.forEach(c => {
            if (prefs.epg[c.id]) {
                const key = prefs.epg[c.id];
                if (!assigned.has(key)) assigned.set(key,[]);
                assigned.get(key).push(c);
                return;
            }
            if (c.eid) link(c.eid,c);
            titles.set(c.key, c);
        });
        let xml = '', count = 0, notesLeft=256*1024, complete=false;
        function block(tag, data) {
            const head = attrs(data.slice(0,data.indexOf('>')));
            const code = fold(decode((tag==='channel' ? head.id : head.channel) || ''));
            if (!code) return;
            if (!stations.has(code) && stations.size < MAX_CHANNELS) {
                const alias = id(code);
                stations.set(code,{name:code,alias});
                for (const channel of assigned.get(alias) || []) link(code,channel);
            }
            if (tag === 'channel') {
                const label = /<display-name\b[^>]*>([\s\S]*?)<\/display-name>/i.exec(data);
                const name = label && clean(decode(label[1]));
                const station = stations.get(code);
                if (station) { station.name = name || code; station.image = artwork(data); }
                const c = name && titles.get(fold(name));
                if (c && !links.has(code)) link(code,c);
                return;
            }
            if (!links.has(code) && titles.has(code)) link(code,titles.get(code));
            const targets = links.get(code);
            if (!targets || count >= MAX_SHOWS) return;
            const start = xmlTime(head.start), end = xmlTime(head.stop);
            if (!(start < end && end > now - DAY && start < now + DAY)) return;
            const title = /<title\b[^>]*>([\s\S]*?)<\/title>/i.exec(data);
            if (!title) return;
            const name = clean(decode(title[1].replace(/<!\[CDATA\[([\s\S]*?)\]\]>/g,'$1')));
            if (!name) return;
            const genre = /<category\b[^>]*>([\s\S]*?)<\/category>/i.exec(data);
            const show = {start,end,title:name,image:artwork(data),genre:genre ? clean(decode(genre[1])) : ''};
            // Keep only an excerpt, and only for the shows without a picture.
            if (!show.image && notesLeft>0 && start<now+6*HOUR && end>now-HOUR) {
                const synopsis=/<desc\b[^>]*>([\s\S]*?)<\/desc>/i.exec(data);
                if (synopsis) {
                    // Materialise a short copy so slices don't retain full XML chunks in V8.
                    const note=clean(decode(synopsis[1].replace(/<!\[CDATA\[([\s\S]*?)\]\]>/g,'$1')));
                    show.note=Array.from(note.slice(0,Math.min(128,notesLeft))).join('');
                    notesLeft-=show.note.length;
                }
            }
            for (const c of targets) {
                if (!shows.has(c)) shows.set(c,[]);
                const entries = shows.get(c);
                if (entries.length >= 96 || entries.some(p=>p.start===start) || count>=MAX_SHOWS) continue;
                entries.push(show);
                count++;
            }
        }
        return {
            push(chunk) {
                xml += chunk;
                if(!complete)complete=/<\/tv\s*>/i.test(xml);
                const startTag = /<(programme|channel)\b/ig;
                let match, cursor = 0;
                while ((match = startTag.exec(xml))) {
                    const close = '</' + match[1] + '>';
                    const end = xml.indexOf(close, startTag.lastIndex);
                    if (end < 0) { cursor = match.index; break; }
                    if (end - match.index < 65536) block(match[1], xml.slice(match.index, end));
                    cursor = startTag.lastIndex = end + close.length;
                }
                xml = match ? xml.slice(cursor) : xml.slice(Math.max(cursor, xml.length - 16));
                if (xml.length > 131072) throw Error();
            },
            finish(retain) {
                if(!complete)throw Error();
                if(retain&&!count)return 0;
                db.stations = Array.from(stations.values());
                const byAlias = new Map(db.stations.map(s=>[s.alias,s]));
                db.channels.forEach(c => {
                    if (c.original === undefined) c.original = c.image;
                    const station = byAlias.get(prefs.epg[c.id]);
                    const fallback = stations.get(c.eid);
                    c.image = station && station.image || c.original || fallback && fallback.image || '';
                    c.shows = (shows.get(c)||[]).sort((a,b) => a.start - b.start);
                    shiftGuide(c,prefs.offsets[c.id] || 0);
                });
                return count;
            }
        };
    }

    let app, pane, db, prefs, request, config, timer, reminderTimer,artTimer;
    let follow = true, pending = false, beforeGroups = null, suspended = false;
    let scene, group, query, list, cursor, status, row, controls, dialog, editing;
    let activeKey = '', hold = null, longPressed = false, notices = [];
    const tr = text => app.t ? app.t(text) : text;
    // Sets avoid scanning thousands of hidden IDs on every channel navigation.
    let favoriteIds,hiddenIds,hiddenGroups;
    const favorite = c => favoriteIds.has(c.id);
    const hidden = c => hiddenIds.has(c.id) || hiddenGroups.has(c.groupId);
    const activeShow = (c, ms = Date.now()) => c.shows.find(p => p.start <= ms && p.end > ms);
    const nextShow = (c, p, at=Date.now()) => c.shows.find(n => n.start >= (p ? p.end : at));
    function demo() {
        const d = catalogue('demo'), films = w.VELA_FILMS || [];
        const now = Math.floor(Date.now() / (30*MIN)) * (30*MIN);
        ['Cine', 'Animación', 'Aventuras', 'Fantasía', 'Cortos', 'Familia'].forEach((name, i) => {
            d.add(tr(name), i < 3 ? tr('Cine') : tr('Familia'), '', '', 'media/demo.mp4', null);
            const c = d.channels[i];
            for (let j = -1; j < 20; j++) {
                const f = films[(i+j+films.length)%films.length] || {title:'Sintel',id:6};
                c.shows.push({start:now+j*30*MIN, end:now+(j+1)*30*MIN, title:f.title, genre:tr(f.genre), image:f.id===6?'media/sintel.jpg':'media/p'+f.id+'.jpg'});
            }
        });
        d.demo = true;d.language=app.lang;
        return d;
    }
    function save() {
        app.set('live', prefs);
        app.changed();
    }
    // The device vault is the sole optional persistence path for private sources.
    // No URL, login, derived XMLTV address or playback details go in preferences.
    let restoreEpoch=0, hasRecord=false;
    const mutations=new Map();
    const enabled=owner=>!!(owner && owner.native && owner.vault && owner.profileId!=='guest' && owner.get('remember',false));
    function vaultConfig(value) {
        if(!value || !['m3u','xc'].includes(value.type))return null;
        const url=secure(value.url),epg=value.epg===undefined||value.epg===''?'':secure(value.epg);
        if(!url || (!epg && value.epg!==undefined && value.epg!=='') || url.includes('#') || epg.includes('#'))return null;
        const safe={type:value.type,url,epg};
        if(value.type==='xc') {
            if(!w.webapis || !w.webapis.avplay || url.includes('?'))return null;
            const valid=(s,n)=>typeof s==='string' && s.length>0 && s.length<=n && s!=='.' && s!=='..' && !/[\u0000-\u001f]/.test(s);
            if(!valid(value.user,256) || !valid(value.pass,512))return null;
            safe.user=value.user;safe.pass=value.pass;
        }
        return safe;
    }
    function mutate(owner, action) {
        const profile=owner.profileId;
        const pending=mutations.get(profile)||Promise.resolve();
        const job=pending.then(action).catch(()=>false);
        mutations.set(profile,job);
        job.then(()=>{if(mutations.get(profile)===job)mutations.delete(profile);});
        return job;
    }
    async function remember() {
        const owner=app, current=config;
        if(!enabled(owner)||!current)return false;
        const safe=vaultConfig(current);
        const ok=safe && await mutate(owner,async()=>{
            if(app!==owner||config!==current||!enabled(owner)||!await owner.vault.ready())return false;
            if(app!==owner||config!==current||!enabled(owner))return false;
            return owner.vault.save('live',safe);
        });
        if(app===owner && current===config && enabled(owner)){
            if(ok)hasRecord=true;
            else owner.toast(tr('La fuente funciona solo en esta sesión. No se pudo guardar.'));
        }
        return !!ok;
    }
    async function clearSaved() {
        const owner=app;
        ++restoreEpoch;
        if(request && request.restoring)cancel();
        if(!owner || !owner.native || !owner.vault || owner.profileId==='guest')return false;
        hasRecord=false;
        const ok=await mutate(owner,()=>owner.vault.remove('live'));
        if(!ok && app===owner && enabled(owner)){
            hasRecord=true;
            owner.toast(tr('No se pudo borrar la fuente guardada. Inténtalo de nuevo.'));
        }
        return !!ok;
    }
    async function restore(owner) {
        if(!enabled(owner))return;
        const ticket=++restoreEpoch;
        const current=()=>app===owner && ticket===restoreEpoch && enabled(owner) && !config && !request;
        try{
            const pending=mutations.get(owner.profileId);
            if(pending)await pending;
            if(!current())return;
            if(!await owner.vault.ready())throw Error();
            if(!current())return;
            const saved=await owner.vault.read('live');
            if(!current()||saved==null)return;
            hasRecord=true;
            const cfg=vaultConfig(saved);
            if(!cfg)throw Error();
            connect(cfg,true);
        }catch(_){
            if(!current())return;
            status=tr('No se pudo recuperar la fuente. Conecta de nuevo.');
            refresh(activeKey);
        }
    }
    function init(ctx) {
        if (app && ctx.profileId !== app.profileId) reset();
        app = ctx;
        if(db&&db.demo&&db.language!==app.lang){db=demo();resetView();}
        if (db) return;
        db = demo();
        prefs = {favorites:[],hidden:[],groups:[],recent:[],mode:'guide',epg:Object.create(null),offsets:Object.create(null)};
        const saved = app.get('live', {}) || {};
        for (const [k,v] of Object.entries(saved.offsets || {}).slice(0,MAX_CHANNELS)) {
            if (/^[a-z0-9]{1,7}$/.test(k) && Number.isInteger(v) && Math.abs(v)<=720) prefs.offsets[k] = v;
        }
        for (const [k,v] of Object.entries(saved.epg || {}).slice(0,MAX_CHANNELS)) {
            if (/^[a-z0-9]{1,7}$/.test(k) && /^[a-z0-9]{1,7}$/.test(v)) prefs.epg[k] = v;
        }
        for (const k of ['favorites','hidden','groups','recent']) {
            if (Array.isArray(saved[k])) prefs[k] = saved[k].filter(id => /^[a-z0-9]+$/.test(id)).slice(0,MAX_CHANNELS);
        }
        [favoriteIds,hiddenIds,hiddenGroups]=[prefs.favorites,prefs.hidden,prefs.groups].map(a=>new Set(a));
        if (app.get('liveView',saved.mode)==='list') prefs.mode = 'list';
        resetView();
        restore(ctx);
    }
    function liveTime() { follow=true;cursor=Date.now(); }
    function visit(p) {
        if (p.start <= Date.now() && p.end > Date.now()) liveTime();
        else { follow=false;cursor=p.start+1; }
    }
    function resetView() {
        beforeGroups=null;
        row = 0;
        group = 'all';
        query = '';
        liveTime();
        status = '';
    }
    function cancel() {
        ++restoreEpoch;
        const task = request;
        request = null;
        if (task) task.controllers.forEach(c => c.abort());
    }
    function reset() {
        unmount();
        cancel();
        clearTimeout(reminderTimer);
        notices = [];
        app = db = config = prefs = list = favoriteIds = hiddenIds = hiddenGroups = null;
        hasRecord=false;
    }
    function forget() {
        cancel();
        if(enabled(app))clearSaved();
        clearTimeout(reminderTimer);
        notices = [];
        db = demo();
        config = null;
        resetView();
        app.changed();
        main('source');
    }
    // Reconcile in place. The player, Home and queued reminders may all still
    // reference these channels while the provider changes their order or URLs.
    function replaceChannels(next) {
        const selected=list && list[row];
        const prior=beforeGroups && beforeGroups.selected;
        for(let i=0;i<next.channels.length;i++){
            const fresh=next.channels[i], kept=db.lookup.get(fresh.id);
            if(!kept)continue;
            kept.title=fresh.title;kept.groupId=fresh.groupId;kept.variants=fresh.variants;
            kept.original=fresh.image;
            if(!prefs.epg[kept.id] && fresh.image)kept.image=fresh.image;
            next.channels[i]=kept;next.lookup.set(kept.id,kept);
        }
        db.lookup=next.lookup;db.channels=next.channels;db.groups=next.groups;
        db.revision=(db.revision||0)+1;
        if(group!=='favorites'&&group!=='recent'&&!db.groups.has(group))group='all';
        if(beforeGroups && prior){
            const active=group;
            group=beforeGroups.group;
            beforeGroups.row=Math.max(0,visible().indexOf(prior));
            group=active;
        }
        if(list){
            releaseHold();
            list=visible();
            const i=selected ? list.indexOf(selected) : -1;
            row=i>=0?i:clamp(row,list.length-1);
            if(activeKey.startsWith('row:'))activeKey='row:'+row;
        }
        reconcileNotices(false);
    }
    function reconcileNotices(programmes){
        if(!notices.length)return;
        const prior=notices.length;
        notices=notices.filter(n=>{
            if(db.lookup.get(n.c.id)!==n.c || hidden(n.c))return false;
            if(!programmes)return true;
            const match=n.c.shows.find(p=>p.start===n.p.start && fold(p.title)===fold(n.p.title));
            if(match)n.p=match;
            return !!match;
        });
        if(notices.length<prior)app.toast(tr('Han cambiado las emisiones. Se quitaron los avisos sin coincidencia.'));
        schedule();
    }
    async function connect(cfg, restoring=false) {
        cancel();
        const task = request = {controllers:new Set(),restoring, updating:cfg===config};
        status = tr(task.updating?'Actualizando canales…':'Conectando…');
        if(restoring)refresh(activeKey);else main('cancel');
        const next = catalogue(cfg.type + '|' + new URL(cfg.url).origin);
        let guide;
        try {
            if (cfg.type === 'xc') guide = await xtream(cfg, next, task);
            else {
                const parser=playlistReader(cfg,next);
                await read(cfg.url,6*MB,task,parser.push);
                guide=parser.finish();
            }
            if (!next.channels.length) throw Error();
        } catch (_) {
            if (request !== task) return;
            request = null;
            status = tr(task.updating?'No se pudo actualizar. Se conserva la lista anterior.':'Sin canales. Comprueba el acceso HTTPS y los permisos del servidor.');
            refresh(task.updating?(activeKey==='cancel'?'sync':activeKey):'source');
            return;
        }
        if (request !== task) return;
        if(restoring&&!enabled(app)){
            request=null;status='';refresh(activeKey);return;
        }
        // Discard the parser closure so it cannot retain the previous lookup.
        delete next.add;
        if(task.updating){
            replaceChannels(next);
            status='';
        }else{
            db = next;
            config = cfg;
            if(!restoring&&enabled(app))remember();
            clearTimeout(reminderTimer);
            notices = [];
            resetView();
        }
        app.changed();
        cfg.guide = cfg.epg || guide || (task.updating && cfg.guide);
        await refreshGuide(task, cfg);
    }
    function guideFocus(task){
        if(activeKey!=='cancel')return activeKey;
        return task.updating?groupKey():'group:0';
    }
    async function refreshGuide(task, cfg) {
        const guide=cfg.guide;
        if (guide) {
            status = tr('Cargando guía…');
            cfg.checked=Date.now();
            refresh(guideFocus(task));
            const parser = xmlReader(db, cfg);
            try {
                await read(guide, 32*MB, task, parser.push,45000);
                if (request !== task) return;
                // A provider can move the start of the focused slot a few
                // seconds during refresh. Its previous first millisecond then
                // belongs to the preceding show. Keep the matching time slot
                // selected without changing any reminder or auto-tune target.
                const channel=!follow && !modeList() && list && list[row];
                const previous=channel && activeShow(channel,cursor);
                const count=parser.finish(task.updating);
                if(count && previous){
                    let match,delta=MIN;
                    for(const show of channel.shows){
                        const difference=Math.abs(show.start-previous.start);
                        if(difference<delta){match=show;delta=difference;}
                        if(!delta||show.start>previous.start+MIN)break;
                    }
                    if(match&&Math.abs(cursor-previous.start)<MIN)visit(match);
                }
                status = count ? '' : tr('Revisa la correspondencia XMLTV.');
                if(count)reconcileNotices(true);
            } catch (_) {
                if (request !== task) return;
                status = tr(task.updating&&db.stations?'Guía anterior disponible. Revisa el XMLTV.':'Guía incompleta. Revisa el XMLTV.');
            }
        }
        if (request !== task) return;
        request = null;
        if (!status && db.channels.length >= MAX_CHANNELS) status = tr('Límite de 4000 canales.');
        app.changed();
        refresh(guideFocus(task));
    }
    function refreshIfDue(){
        // Reuse the existing guide tick. No background timer or full playlist
        // download when the guide isn't visible. Also handles long standby.
        if(!config || !config.guide || request || Date.now()-config.checked<4*HOUR || !canRefresh())return false;
        request={controllers:new Set(),updating:true};
        refreshGuide(request,config);
        return true;
    }

    function rowsFor(ids) {
        return ids.map(key => db.lookup.get(key)).filter(c => c && !hidden(c));
    }
    function matches(c, q) {
        const show = activeShow(c);
        return !q || c.key.includes(q) || (show && fold(show.title).includes(q));
    }
    function visible() {
        const base = group === 'favorites' ? rowsFor(prefs.favorites) : group === 'recent' ? rowsFor(prefs.recent) :
            db.channels.filter(c => !hidden(c) && (group === 'all' || group === c.groupId));
        return query ? base.filter(c => matches(c,query)) : base;
    }
    function result(c) {
        const p = activeShow(c);
        const source = db;
        const now=Date.now();
        return {id:c.id,title:c.title,subtitle:p ? p.title : tr('En directo'),image:c.image || (p && p.image) || '',
            progress:p&&p.end>p.start?(now-p.start)/(p.end-p.start):0,secondsLeft:p?Math.ceil((p.end-now)/1000):0,
            open() {
                if (source !== db || db.lookup.get(c.id)!==c || hidden(c)) return;
                if (!pane) app.go('live',{id:c.id});
                tune(c);
            }};
    }
    function search(input) {
        if (!db || db.demo) return [];
        const q = fold(input);
        const found=[];
        for(const c of db.channels){
            if(!hidden(c)&&matches(c,q))found.push(result(c));
            if(found.length===48)break;
        }
        return found;
    }
    const eventKey=p=>JSON.stringify([p.start,p.end,p.title,p.genre]);
    function eventWindow(tonight) {
        const now=Date.now(),today=new Date(now);
        const from=tonight?Math.max(now,today.setHours(20,0,0,0)):now;
        const through=tonight?today.setHours(24,0,0,0):now+1;
        return {now,from,through};
    }
    // Sample one listing per visible channel, in provider order, without
    // building a second copy of What to watch or fetching guide data on Home.
    function eventShelf(tonight){
        const {now,from,through}=eventWindow(tonight), seen=new Set(), items=[];
        const source=db, kind=tonight?'tonight':'now';
        for(const c of db.channels){
            if(hidden(c))continue;
            const p=c.shows.find(show=>show.end>from && show.start<through);
            if(!p)continue;
            const key=eventKey(p);
            if(seen.has(key))continue;
            seen.add(key);
            const live=p.start<=now;
            items.push({id:c.id+'-'+p.start,title:p.title,service:c.title,image:p.image||c.image,programmeArt:!!p.image,
                subtitle:c.title+'   ·   '+time(p.start)+' – '+time(p.end)+(live?'   ·   '+tr('Quedan')+' '+duration(p.end-now):''),
                progress:live?(now-p.start)/(p.end-p.start):0,secondsLeft:live?Math.ceil((p.end-now)/1000):0,
                open(){
                    if(source!==db || db.lookup.get(c.id)!==c || hidden(c))return;
                    app.go('live',{discover:kind,programme:{channel:c.id,start:p.start,title:p.title}});
                }});
            if(items.length===12)break;
        }
        return {id:'live-'+kind,section:'live',compact:true,title:tr(tonight?'Esta noche':'Qué ver ahora'),items};
    }
    function home(draft) {
        if (!db || db.demo) return [];
        const rows=[];
        for(const [key,title] of [['favorites','Canales favoritos'],['recent','Canales recientes']]){
            const items=[];
            for(const id of prefs[key]){
                const c=db.lookup.get(id);
                if(c&&!hidden(c))items.push(result(c));
                if(items.length===12)break;
            }
            if(items.length)rows.push({id:'live-'+key,section:'live',compact:true,title:tr(title),items});
        }
        if(draft?draft.liveNow:app.get('liveNow',false))rows.push(eventShelf(false));
        if(draft?draft.liveTonight:app.get('liveTonight',false))rows.push(eventShelf(true));
        return rows.filter(r=>r.items.length);
    }
    // Keep references in the original order while zapping. Recents reorder on
    // successful playback, but never move entries under a running TV session.
    // Resolve only the requested rows so long playlists don't allocate thousands
    // of labels, handlers or thumbnails, and shows roll over at their actual time.
    function channelList(channels, current) {
        const source = db;
        let revision=source.revision;
        function reconcile(){
            if(source.revision!==revision){
                channels=channels.filter(c=>source.lookup.get(c.id)===c && !hidden(c));
                revision=source.revision;
            }
        }
        return {
            get length(){reconcile();return channels.length;},
            get index(){reconcile();return channels.indexOf(current);},
            at(i) {
                if(source!==db)return null;
                reconcile();
                if (source !== db || !Number.isInteger(i) || i<0 || i>=channels.length) return null;
                const c = channels[i], now=Date.now(), p=activeShow(c,now), n=nextShow(c,p);
                return {title:c.title,current:c===current,image:c.image,
                    programme:p?p.title:'',remaining:p?duration(p.end-now):'',
                    progress:p?(now-p.start)/(p.end-p.start):null,
                    nextTitle:n?n.title:'',nextTime:n?time(n.start):'',
                    favorite:favorite(c),
                    toggleFavorite(){
                        if(db!==source || hidden(c)) return false;
                        toggleArray(prefs.favorites,c.id);
                        return favorite(c);
                    },
                    subtitle:p ? p.title+'  ·  '+duration(p.end-Date.now()) : tr('En directo'),
                    open() { if (db===source) tune(c,null,channels); }};
            }
        };
    }
    function tune(c, replay, order) {
        if (!db || db.lookup.get(c.id)!==c || hidden(c)) return;
        const p = replay || activeShow(c), n = nextShow(c,p);
        const url = replay ? replayUrl(c,replay) : c.variants[0].url;
        if (!url) return;
        if (db.demo && (!p || p.title !== 'Sintel')) {
            app.toast(tr('Solo Sintel incluye vídeo en la guía de prueba.'));
            return;
        }
        let channels = order || visible();
        if (!channels.includes(c)) {group='all';query='';channels=visible();}
        const source = db;
        const payload = {url,title:p ? p.title : c.title, subtitle:db.demo ? tr('Fragmento de prueba') : c.title,
            image:c.image, live:!db.demo && !replay, demoLive:db.demo && !replay,
            groupTitle:query?'“'+query+'”':group==='favorites'?tr('Favoritos'):group==='recent'?tr('Recientes'):
                db.groups.get(group)||tr('Todos los canales'),
            next:n ? time(n.start)+'  ·  '+n.title : '',
            alternatives:replay ? [] : c.variants.slice(1).map(v => v.url),
            private:!!config && (config.type==='xc'||!publicURL(url)),
            tuningKey:db.demo||replay?'':c.id,
            previousChannel(){
                if(db!==source||db.demo||replay)return null;
                const prev=rowsFor(prefs.recent).find(x=>x!==c);
                return prev?result(prev):null;
            },
            channelList:replay ? null : channelList(channels,c),
            channelGroup(key) {
                if(db!==source || replay)return null;
                if(key==='favorites'||key==='recent')return channelList(rowsFor(prefs[key]),c);
                return payload.channelList;
            },
            metadata(at=Date.now()) {
                const show = activeShow(c,at), following = nextShow(c,show,at);
                return {title:show ? show.title : c.title, subtitle:c.title,
                    next:following ? time(following.start)+'  ·  '+following.title : '',
                    startTime:show && show.start,endTime:show && show.end,
                    remaining:show ? tr('Quedan')+' '+duration(show.end-at) : ''};
            },
            onStart() {
                if (!replay && db===source && db.lookup.get(c.id)===c) {
                    prefs.recent = [c.id].concat(prefs.recent.filter(id => id !== c.id)).slice(0,24);
                    save();
                }
            },
            onClose(quiet) {
                if (!quiet && db === source && pane && scene === 'main') {
                    let i = visible().indexOf(c);
                    // A programme matching a search might have ended during playback.
                    if (i<0) {query='';group='all';i=visible().indexOf(c);}
                    if (i >= 0) { row = i; liveTime(); main('row:' + row); }
                }
            }};
        app.play(payload);
    }

    // Expose only the next visible, future appointment in this profile. Never
    // retain a station, a playlist URL or a tuning callback in the Home widget.
    function nextNotice(){
        if(!app||!db)return null;
        const now=Date.now();
        const n=notices.find(({c,p,profile})=>profile===app.profileId && p.start>now &&
            db.lookup.get(c.id)===c && !hidden(c) && c.shows.includes(p));
        return n?{id:n.c.id,station:n.c.title,title:n.p.title,start:n.p.start}:null;
    }
    function schedule() {
        clearTimeout(reminderTimer);
        const now = Date.now();
        let switched=false;
        while (notices.length && notices[0].p.start <= now) {
            const {c,p,auto,profile} = notices.shift();
            if (!app || profile!==app.profileId || !db || db.lookup.get(c.id)!==c || hidden(c) || p.end<=now) continue;
            // Samsung can defer timers until the app resumes. Never tune late,
            // over a form, or while another input owns the screen.
            if (auto && !switched && !document.hidden && (!request||request.updating) && now-p.start<15000 &&
                (!pane || (scene==='main' && !hold)) && app.canAutoTune && app.canAutoTune()) {
                switched=true;
                app.go('live',{id:c.id});
                tune(c);
            } else app.toast(c.title + '  ·  ' + p.title);
        }
        if (notices.length) reminderTimer = setTimeout(schedule, Math.max(50,notices[0].p.start - now));
        if(app&&app.section==='home'&&app.refreshClock)app.refreshClock();
    }
    const noticeIndex = (c,p) => notices.findIndex(n => n.c === c && n.p.start === p.start);
    function noticeOptions(c,p) {
        const n = notices[noticeIndex(c,p)];
        option('remind',tr(n && !n.auto?'Cancelar aviso':'Avisarme cuando empiece'),()=>remind(c,p));
        if (!db.demo) option('switch',tr(n && n.auto?'Cancelar cambio':'Cambiar cuando empiece'),()=>remind(c,p,true));
    }
    function remind(c,p,auto=false) {
        const i = noticeIndex(c,p);
        const remove = i>=0 && notices[i].auto===auto;
        if (i>=0) notices.splice(i,1);
        if (!remove && notices.length < 24) {
            notices.push({c,p,auto,profile:app.profileId});
            notices.sort((a,b) => a.p.start-b.p.start);
            app.toast(tr(auto?'Cambio programado mientras Vela esté abierta.':'Aviso activado mientras Vela esté abierta.'));
        } else if (!remove) app.toast(tr('Ya hay 24 avisos activos.'));
        schedule();
        main('row:' + row);
    }

    // Only the visible channel page and a short category window enter the DOM.
    const make = (tag, cls, text) => {
        const e = document.createElement(tag);
        if (cls) e.className = cls;
        if (text != null) e.textContent = text;
        return e;
    };
    function image(url) {
        const img = make('img');
        img.alt = '';
        img.decoding = 'async';
        img.referrerPolicy = 'no-referrer';
        img.onerror = () => { img.removeAttribute('src'); img.hidden = true; };
        img.src = url;
        return img;
    }
    let stage, categoryList, categories, controlsRow, fieldKeys;
    let windowStart=0, discovery=null, returnToShelf=null;
    function openScene(name) {
        releaseHold();
        clearTimeout(artTimer);
        scene = name;
        discovery=returnToShelf=null;
        if(name!=='main')beforeGroups=null;
        if(pane.parentElement)pane.parentElement.classList.toggle('vl-browsing',name==='main'||name==='discover');
        controls = new Map();
        fieldKeys = [];
        editing = null;
        stage = make('section','vl vl-' + name);
        pane.textContent = '';
        pane.appendChild(stage);
    }
    function bind(el,key,fn) {
        el.dataset.live = key;
        controls.set(key, {el,fn});
        el.onfocus = () => {
            activeKey = key;
            // Never steal focus if a feed finishes behind the sidebar or player.
            if (pending && scene==='main') Promise.resolve().then(()=>{
                if (pending && canRefresh()) main(activeKey);
            });
        };
        el.onclick = () => { activeKey = key; fn(); };
        return el;
    }
    function btn(key,label,fn,cls) {
        return bind(make('button',cls || 'vl-pill',label),key,fn);
    }
    function focus(key) {
        const target = controls && (controls.get(key) || controls.get(activeKey) || controls.values().next().value);
        if (target) target.el.focus({preventScroll:true});
    }
    function refresh(target) {
        if (canRefresh()) main(target);
        else if(discovery && !request && !suspended && pane.contains(document.activeElement))discovery.tick(true);
        else pending=true;
    }
    function canRefresh() {
        return pane && !suspended && scene === 'main' && pane.contains(document.activeElement) && !hold;
    }
    const countLabel = n => n+' '+tr(n === 1 ? 'canal':'canales');
    const duration = ms => {
        const n = Math.max(1,Math.ceil(ms/MIN));
        return n >= 60 ? Math.floor(n/60)+' h'+(n%60 ? ' '+n%60+' min':'') : n+' min';
    };
    const modeList = () => prefs.mode === 'list';
    const offset = () => Math.floor(row/PAGE) * PAGE;
    const summaryAt = c => activeShow(c, modeList() ? Date.now() : cursor);
    // Each button carries a whole strip of listings. Read only the active slot
    // rather than every item on the strip when moving down with the remote.
    function describeRow(button,c,p) {
        const label=c.title+' · '+(p?p.title+' · '+time(p.start)+'–'+time(p.end):tr('Sin información'));
        if(button.getAttribute('aria-label')!==label)button.setAttribute('aria-label',label);
    }
    function programmeHeading(title) {
        const heading=make('h2',title.length>20?'vl-long':'');
        heading.append(make('span','',title));
        return heading;
    }
    function summary() {
        clearTimeout(artTimer);
        const header = stage.querySelector('.vl-feature');
        const c = list[row];
        const p = c && summaryAt(c), now=Date.now();
        let picture=header.querySelector('.vl-art');
        // Keep the decoded picture when two selections share programme art.
        while(header.lastChild && header.lastChild!==picture)header.lastChild.remove();
        if(picture && (!p || picture.getAttribute('src')!==p.image)){
            picture.remove();picture=null;
        }
        if (!c) {
            header.append(programmeHeading(tr('Sin canales en esta selección')),
                make('p','vl-after',tr('Prueba otra categoría o revisa los canales ocultos.')));
            return;
        }
        if(p && p.image && !picture) {
            const show=()=>{
                if(suspended||!header.isConnected)return;
                picture=image(p.image);
                picture.className='vl-art'+(db.demo && p.image!=='media/sintel.jpg'?' vl-demo-art':'');
                header.insertBefore(picture,header.firstChild);
            };
            // Do not start a programme photo request for every repeat of Down.
            if(db.demo)show();
            else artTimer=setTimeout(show,app.get('performance')==='eco'?240:140);
        }
        const next=nextShow(c,p,modeList()?now:cursor), current=p && p.start<=now && now<p.end;
        const meta=make('div','vl-meta');
        if(c.image)meta.append(image(c.image));
        const values=[(favorite(c)?'★ ':'')+c.title];
        if(current)values.push(tr('En emisión'));
        else if(p && p.start>now){
            const task=notices[noticeIndex(c,p)];
            values.push(!task ? tr('Próximamente') : task.auto ? tr('Cambio programado') : tr('Aviso activo'));
        } else if(p)values.push(replayUrl(c,p)?tr('Disponible en diferido'):tr('Finalizado'));
        meta.append(make('span','',values.join('   ·   ')));
        header.append(meta,programmeHeading(p?p.title:tr('Sin programación')));
        const clock=make('div','vl-clock');
        if(p){
            clock.append(make('span','',(date(now)===date(p.start)?'':date(p.start)+'   ')+time(p.start)));
            if(current){
                const track=make('span','vl-progress'), elapsed=make('b');
                elapsed.style.width=(100*(now-p.start)/(p.end-p.start))+'%';
                track.append(elapsed);clock.append(track);
            } else clock.append(make('span','','–'));
            clock.append(make('span','',time(p.end)));
            if(current)clock.append(make('span',p.end-now<=5*MIN?'vl-ending':'',tr('Quedan')+' '+duration(p.end-now)));
            else if(p.genre)clock.append(make('span','',p.genre));
        }
        header.append(clock);
        if(next){
            const after=make('p','vl-after');
            after.append(make('span','',tr('A continuación')),make('strong','',time(next.start)+'   ·   '+next.title));
            header.append(after);
        }
        if(p && p.note)header.append(make('p','vl-note',p.note));
        else {
            const hint=make('p','vl-hint');
            hint.append(make('b','','OK'),make('span','',tr(!p||current?'Ver en directo':'Ver opciones')));
            header.append(hint);
        }
    }
    function openGroups(){
        if(!beforeGroups) beforeGroups={group,row,cursor,follow,selected:list[row]};
        main(groupKey());
    }
    function closeGroups(cancel){
        if(!beforeGroups)return;
        if(cancel)({group,row,cursor,follow}=beforeGroups);
        beforeGroups=null;
        main('row:'+row);
    }
    function chooseCategory(i, enter) {
        const g=categories[i];
        if(!g)return;
        if(!beforeGroups)beforeGroups={group,row,cursor,follow,selected:list[row]};
        if(group!==g.id){row=0;liveTime();group=g.id;}
        if(enter)closeGroups(false);
        else main('group:'+i);
    }
    function sidebar() {
        categories = [{id:'all',name:tr('Todos los canales')},{id:'favorites',name:'★  '+tr('Favoritos')},
            {id:'recent',name:tr('Recientes')}];
        for (const [id,name] of db.groups) if (!hiddenGroups.has(id)) categories.push({id,name});
        let i = categories.findIndex(g => g.id === group);
        if (i < 0) { i = 0; group = 'all'; }
        if(!beforeGroups)return;
        const start = clamp(i-3,categories.length-7);
        categoryList = make('div','vl-groups');
        categoryList.append(make('div','vl-tick',tr('Categorías')));
        for (let n=start;n<Math.min(categories.length,start+7);n++) {
            const g = categories[n];
            categoryList.append(btn('group:'+n,g.name,()=>chooseCategory(n,true),'vl-group'+(i===n?' chosen':'')));
        }
        stage.append(categoryList);
    }
    function programmeCells(slots,c,selectedProgramme,from,now,i,interactive){
        for (const p of c.shows) {
            if (p.end <= from || p.start >= from + SPAN) continue;
            const x = Math.max(0,(p.start-from)/SPAN*100);
            const width = Math.min(100,(p.end-from)/SPAN*100) - x;
            const el = cell(c,p,p===selectedProgramme,now,true);
            el.dataset.start=p.start;
            el.style.left = x+'%';
            el.style.width = width+'%';
            el.classList.add('vl-absolute');
            if (width < 10) el.classList.add('vl-narrow');
            if (width < 5) el.classList.add('vl-thin');
            if(interactive)el.onclick = ev => {
                ev.stopPropagation(); row = i;
                visit(p);
                main('row:'+i); select(i);
            };
            slots.append(el);
        }
        if (!slots.children.length) slots.append(cell(c,null,true,now));
        if (!selectedProgramme) slots.classList.add('vl-blank');
    }
    function previewGuide(container){
        if(!db)return;
        const now=Date.now(),from=Math.floor(now/(30*MIN))*30*MIN;
        const channels=visible(), start=Math.min(offset(),Math.max(0,channels.length-1));
        const root=make('section','vl vl-main'),timeline=make('section','vl-timeline');
        const axis=make('div','vl-axis'),hours=make('div','vl-hours');
        const selected=channels[row]||channels[start], show=selected&&activeShow(selected,now);
        const feature=make('section','vl-feature'),title=make('h2');
        if(show&&show.image){
            const art=image(show.image);art.className='vl-art';feature.append(art);
        }
        title.append(make('span','',show?show.title:tr('Sin información')));
        feature.append(title,make('div','vl-meta',selected?selected.title+(show?'   ·   '+time(show.start)+' – '+time(show.end):''):''));
        const next=selected&&nextShow(selected,show);
        if(next)feature.append(make('p','vl-after',tr('A continuación')+'   ·   '+time(next.start)+'   '+next.title));
        for(let j=0;j<6;j++)hours.append(make('span','',time(from+j*30*MIN)));
        const mark=make('i','vl-needle');mark.style.left=(100*(now-from)/SPAN)+'%';hours.append(mark);
        axis.append(make('div','vl-tick',db.demo?tr('Guía de prueba'):tr('Canales')),hours);
        timeline.append(axis);
        for(let i=start;i<Math.min(channels.length,start+PAGE);i++){
            const c=channels[i], line=make('button','vl-line'+(c===selected?' vl-chosen':''));
            const name=make('div','vl-channel'),slots=make('div','vl-slots');
            name.append(c.image?image(c.image):make('small','',pad(i+1)),make('span','',(favorite(c)?'★ ':'')+c.title));
            programmeCells(slots,c,activeShow(c,now),from,now,i,false);
            line.append(name,slots);timeline.append(line);
        }
        root.append(feature,timeline);container.append(root);
    }
    function main(target) {
        if (!pane) return;
        if(target&&target.startsWith('row:'))beforeGroups=null;
        pending=false;
        openScene('main');
        if(beforeGroups)stage.classList.add('vl-choosing');
        const toolbar = make('div','vl-tools');
        toolbar.append(make('strong','vl-label-main',tr(modeList()?'Canales':'Guía')));
        controlsRow = [];
        function action(k,label,fn,cls) {
            controlsRow.push(k);
            toolbar.append(btn(k,label,fn,cls));
        }
        action('source',!config ? tr('Añadir fuente') : config.type === 'xc' ? 'Xtream' : 'M3U',()=>form(config && config.type || 'm3u'));
        action('mode',modeList() ? tr('Ver guía') : tr('Ver lista'),()=>{
            prefs.mode = modeList() ? 'guide' : 'list';
            app.set('liveView',prefs.mode);save();liveTime();main('mode');
        });
        action('find',query ? tr('Quitar filtro') : tr('Buscar'),()=>{if(query){ query='';row=0;main('find'); }else form('find');});
        action('discover',tr('Qué ver'),()=>discover());
        action('manage',tr('Organizar'),()=>manage());
        if (request) action('cancel',tr('Cancelar'),()=>{cancel();status='';main('source');});
        else if (config) action('sync',tr('Actualizar'),()=>connect(config));
        if (notices.length) action('alerts',tr('Avisos')+' '+notices.length,()=>manage('alerts'));
        if (controlsRow.length>5) toolbar.classList.add('vl-compact');
        const detail=status && !request;
        toolbar.append(make('span','vl-stats',(!detail && status) || (db.demo ? tr('Guía de prueba') : countLabel(db.channels.length))));
        stage.append(toolbar,make('div','vl-feature'));
        sidebar();
        list = visible();
        row = clamp(row,list.length-1);
        if (modeList() || follow) liveTime();
        const base = Math.floor(cursor/(30*MIN))*(30*MIN);
        const from = !modeList() && !follow && cursor>=windowStart && cursor<windowStart+SPAN ?
            windowStart : base - (!follow && cursor>Date.now() ? 30*MIN : 0);
        windowStart=from;
        const timeline = make('div','vl-timeline');
        const ticks = make('div','vl-axis');
        const groupName=query?'“'+query+'”':categories.find(g=>g.id===group).name;
        ticks.append(beforeGroups?make('div','vl-tick',groupName):btn(groupKey(),'‹   '+groupName,openGroups,'vl-tick'));
        const hours = make('div','vl-hours');
        if (modeList()) hours.append(make('span','',tr('En emisión')),make('span','',tr('A continuación')));
        else for(let j=0;j<6;j++) hours.append(make('span','',time(from+j*30*MIN)));
        const elapsed=Date.now()-from;
        if (!modeList() && elapsed>=0 && elapsed<SPAN) {
            const mark=make('i','vl-needle');
            mark.style.left=(100*elapsed/SPAN)+'%';
            hours.append(mark);
        }
        ticks.append(hours);
        timeline.append(ticks);
        const now = Date.now();
        for (let i=offset();i<Math.min(list.length,offset()+PAGE);i++) {
            const c = list[i];
            const line = btn('row:'+i,'',()=>select(i),'vl-line');
            if(i===row)line.classList.add('vl-chosen');
            if(beforeGroups)line.tabIndex=-1;
            const name = make('div','vl-channel');
            if (c.image) name.append(image(c.image));
            else name.append(make('small','',pad(i+1)));
            name.append(make('span','',(favorite(c)?'★ ':'')+c.title));
            line.append(name);
            const slots = make('div','vl-slots');
            const selectedProgramme = summaryAt(c);
            describeRow(line,c,selectedProgramme);
            if (modeList()) {
                const next = nextShow(c,selectedProgramme);
                slots.append(cell(c,selectedProgramme,true,now),cell(c,next,false,now));
            } else {
                programmeCells(slots,c,selectedProgramme,from,now,i,true);
            }
            line.append(slots);
            line.addEventListener('focus',()=>{
                if (row===i)return;
                const prev=stage.querySelector('.vl-chosen');
                if(prev)prev.classList.remove('vl-chosen');
                line.classList.add('vl-chosen');row=i;summary();
            });
            timeline.append(line);
        }
        stage.append(timeline);
        summary();
        const footer = make('div','vl-footer');
        footer.append(make('span',detail?'vl-warning':'',detail?status:tr('Mantén OK para organizar') + '   ·   '+
            (modeList() ? tr('OK para ver') : tr('← → Programas   ·   Atrás al directo'))),
            make('span','',list.length ? (offset()+1)+'–'+Math.min(offset()+PAGE,list.length)+' / '+list.length : ''));
        stage.append(footer);
        focus(target && !target.startsWith('group:') && controls.has(target) ? target : groupKey());
    }
    function cell(c, p, mark, now, timeline=false) {
        const el = make('div','vl-cell'+(mark ? ' marked' : ''));
        const task=p && notices[noticeIndex(c,p)];
        el.append(make('span','',p ? (task ? task.auto ? '▶  ' : '◷ ' : '')+p.title : tr('Sin información')));
        // Detailed times and progress live in the header of the grid. Avoid
        // creating hidden nodes for every time slot, especially short shows.
        if (!p) return el;
        const current = p.start <= now && p.end > now;
        if(timeline){
            el.dataset.end=p.end;
            if(current)el.classList.add('vl-air');
            return el;
        }
        el.append(make('small','',time(p.start)+' – '+time(p.end)+(current?'   ·   '+duration(p.end-now):'')));
        if (current) {
            const track = make('b');
            track.style.width = (now-p.start)/(p.end-p.start)*100+'%';
            el.append(track);
        }
        return el;
    }

    function field(key,label,type,placeholder,max,submit) {
        const container = make('label','vl-label',label);
        const input = make('input');
        input.type = type;
        input.maxLength = max;
        input.placeholder = placeholder;
        input.autocomplete = 'off';
        input.autocapitalize = 'none';
        input.spellcheck = false;
        input.addEventListener('keydown', e => {
            const action = {13:'OK',27:'Back',38:'Up',40:'Down',10009:'Back'}[e.keyCode] ||
                ({Enter:'OK',Escape:'Back',ArrowUp:'Up',ArrowDown:'Down'})[e.key];
            if (action && !e.isComposing) {
                e.preventDefault();
                e.stopPropagation();
                if (action==='Back') back();
                else if (action==='OK' && submit) submit();
                else if (action==='Up' && key==='address') focus(editing);
                else moveDialog(action==='Up'?-1:1);
            }
        });
        bind(input,key,()=>input.focus());
        fieldKeys.push(key);
        container.append(input);
        return container;
    }
    function twoColumns(name,title,note) {
        openScene(name);
        const intro = make('div','vl-intro');
        dialog = make('div','vl-form');
        intro.append(make('h2','',tr(title)),make('p','',tr(note)));
        stage.append(intro,dialog);
        return intro;
    }
    function option(key,label,fn) {
        fieldKeys.push(key);
        dialog.append(btn(key,label,fn,'vl-option'));
    }
    function form(type) {
        const find = type==='find', xc = type==='xc';
        const intro = twoColumns('form',find ? 'Buscar en TV' : 'Tu televisión',
            find ? 'Busca por nombre de canal o por el título de la emisión actual.' :
            enabled(app)?'Vela recordará la última fuente HTTPS conectada en este perfil. Desconectar fuente la borra.':
                'Listas y cuentas solo durante esta sesión. Usa HTTPS. El proveedor debe permitir la conexión desde Vela.');
        editing = type;
        const alert = make('p','vl-error');
        alert.setAttribute('role','alert');
        const submit = () => {
            const value = k => controls.get(k).el.value;
            if (find) {
                query = fold(value('q'));
                group = 'all';
                row = 0;
                liveTime();
                main(query && visible().length ? 'row:0' : 'find');
                return;
            }
            const url = permitted(secure(value('address').trim()));
            const epg = value('epg').trim();
            if (!url || (epg && !permitted(secure(epg))) || (xc && /[?#]/.test(url))) {
                alert.textContent = tr(app.native ? 'Introduce enlaces HTTPS válidos.' : 'Usa enlaces HTTPS públicos sin claves.');
                return;
            }
            const cfg = {type,url,epg};
            if (xc) {
                if (!app.native || !w.webapis || !w.webapis.avplay) return;
                cfg.user = value('username').trim();
                cfg.pass = value('password');
                if (!cfg.user || !cfg.pass || [cfg.user,cfg.pass].some(v=>v==='.'||v==='..')) {
                    alert.textContent = tr('Completa el usuario y la contraseña.');
                    return;
                }
            }
            for (const el of dialog.querySelectorAll('input')) el.value = '';
            connect(cfg);
        };
        if (find) {
            dialog.append(field('q',tr('Canal o programa'),'text',tr('Buscar'),80,submit));
        } else {
            const tabs = make('div','vl-tabs');
            for (const id of ['m3u','xc']) {
                fieldKeys.push(id);
                tabs.append(btn(id,id==='xc'?'Xtream':'M3U',()=>{
                    if (id===type) focus(fieldKeys[2]); else form(id);
                },'vl-pill'+(id===type?' chosen':'')));
            }
            dialog.append(tabs);
            if (xc && (!app.native || !w.webapis || !w.webapis.avplay)) {
                dialog.append(make('p','',tr('Las cuentas Xtream requieren la aplicación firmada de Samsung y AVPlay.')));
                option('return',tr('Volver'),()=>back());
                focus('xc');
                return;
            }
            if (!app.native) intro.append(make('p','vl-notice',tr('En el navegador prueba únicamente listas públicas sin claves ni datos personales.')));
            dialog.append(field('address',tr(xc?'Servidor':'Lista M3U'),'url','https://…',4096));
            if (xc) {
                dialog.append(field('username',tr('Usuario'),'text','',256));
                dialog.append(field('password',tr('Contraseña'),'password','',512));
            }
            dialog.append(field('epg',tr('Guía XMLTV opcional'),'url','https://…',4096));
        }
        dialog.append(alert);
        option('submit',tr(find?'Buscar':'Conectar'),submit);
        if (!find && (config || hasRecord&&enabled(app))) option('disconnect',tr('Desconectar fuente'),forget);
        option('return',tr('Volver'),()=>back());
        focus(find?'q':type);
    }

    function toggleArray(a,value) {
        const i = a.indexOf(value);
        const index=a===prefs.favorites?favoriteIds:a===prefs.groups?hiddenGroups:hiddenIds;
        if (i===-1) {a.push(value);index.add(value);}
        else {a.splice(i,1);index.delete(value);}
        save();
    }
    function afterHide() {
        if (prefs.groups.includes(group)) { group = 'all'; row = 0; }
        main('row:'+clamp(row,visible().length-1));
    }
    function options(c, initial) {
        const p = summaryAt(c);
        twoColumns('options', c.title, p ? p.title : db.groups.get(c.groupId));
        option('star',tr(favorite(c)?'Quitar de favoritos':'Añadir a favoritos'),()=>{
            toggleArray(prefs.favorites,c.id);
            afterHide();
        });
        const favorites = rowsFor(prefs.favorites);
        const i = favorites.indexOf(c);
        function move(step) {
            const a = prefs.favorites, current = a.indexOf(c.id), j = a.indexOf(favorites[i+step].id);
            [a[current],a[j]] = [a[j],a[current]];
            if (group === 'favorites') row = visible().indexOf(c);
            save(); options(c, step<0?'higher':'lower');
        }
        if (i>0) option('higher',tr('Subir en favoritos'),()=>move(-1));
        if (i>=0 && i<favorites.length-1) option('lower',tr('Bajar en favoritos'),()=>move(1));
        if (db.stations && db.stations.length && !request) option('repair',tr('Corregir programación'),()=>repair(c));
        option('hide',tr('Ocultar canal'),()=>{toggleArray(prefs.hidden,c.id);afterHide();});
        option('hideGroup',tr('Ocultar categoría')+'   ·   '+db.groups.get(c.groupId),()=>{
            toggleArray(prefs.groups,c.groupId);afterHide();
        });
        option('return',tr('Volver'),()=>back());
        focus(initial && controls.has(initial)?initial:'star');
    }
    function shiftGuide(c,minutes) {
        if (!minutes) return;
        // A single XMLTV event can serve several channels with different offsets.
        c.shows = c.shows.map(p=>Object.assign({},p,{start:p.start+minutes*MIN,end:p.end+minutes*MIN}));
    }
    function clearNotices(c) {
        if (notices.some(n=>n.c===c)) {
            notices=notices.filter(n=>n.c!==c);
            schedule();
            app.toast(tr('Se han quitado los avisos del canal al corregir la guía.'));
        }
    }
    function repair(c, filter = '', index = 0) {
        const stations = db.stations.filter(s=>fold(s.name).includes(filter));
        twoColumns('repair',tr('Corregir programación'),c.title+'   ·   XMLTV');
        const find = field('station',tr('Buscar en la guía'),'text',tr('Nombre del canal'),90,()=>{
            repair(c,fold(controls.get('station').el.value));
        });
        dialog.append(find);
        controls.get('station').el.value = filter;
        function assign(alias) {
            if (alias) prefs.epg[c.id]=alias;
            else delete prefs.epg[c.id];
            clearNotices(c);
            save();
            main('row:'+row);
            cancel();
            request={controllers:new Set()};
            refreshGuide(request,config);
        }
        option('auto',tr('Automática'),()=>assign(''));
        const offsetLabel=()=>{
            const value=prefs.offsets[c.id]||0;
            return tr('Desfase de la guía')+'    ‹   '+(value>0?'+':'')+value+' min   ›';
        };
        function adjust(step) {
            const old=prefs.offsets[c.id]||0;
            const value=Math.max(-720,Math.min(720,old+step));
            if (value===old) return;
            clearNotices(c);
            shiftGuide(c,value-old);
            if (value) prefs.offsets[c.id]=value;
            else delete prefs.offsets[c.id];
            save();
            liveTime();
            controls.get('offset').el.textContent=offsetLabel();
        }
        option('offset',offsetLabel(),()=>adjust(15));
        controls.get('offset').previous=()=>adjust(-15);
        const page = Math.floor(clamp(index,stations.length-1)/5)*5;
        if (page) option('prev',tr('Anterior'),()=>repair(c,filter,page-5));
        stations.slice(page,page+5).forEach(({name,alias},i)=>{
            option('match'+i,(prefs.epg[c.id]===alias?'✓  ':'')+name,()=>assign(alias));
        });
        if (stations.length>page+5) option('next',tr('Siguiente'),()=>repair(c,filter,page+5));
        if (!stations.length) dialog.append(make('p','',tr('Sin coincidencias')));
        option('return',tr('Volver'),()=>back());
        focus(stations.length ? 'match0' : 'station');
    }

    // Only keep the visible page in the callbacks. Guide entries and images
    // are referenced, never copied into another catalogue or a persistent cache.
    function discoveryPage(period, genre, index, programme) {
        const {now,from,through}=eventWindow(period===true);
        const groups = new Map(), genres = new Set();
        for (const c of db.channels) {
            if (hidden(c)) continue;
            const upcoming = period==='next' && nextShow(c,activeShow(c,now),now);
            for (const p of c.shows) {
                if(period==='next' ? !upcoming || p.start>upcoming.start : p.start>=through)break;
                if(period==='next' ? p!==upcoming : p.end<=from)continue;
                if (p.genre) genres.add(p.genre);
                if (genre && p.genre!==genre) continue;
                const id = eventKey(p);
                if (!groups.has(id)) groups.set(id,{p,stations:[]});
                groups.get(id).stations.push(c);
            }
        }
        const events = Array.from(groups.values()).sort((a,b)=>a.p.start-b.p.start);
        const selected = programme ? events.findIndex(({p,stations})=>p.start===programme.start &&
            p.title===programme.title && stations.some(c=>c.id===programme.channel)) : -1;
        const cursor = clamp(selected<0?index:selected,events.length-1);
        const start = Math.floor(cursor/PAGE)*PAGE;
        return {items:events.slice(start,start+PAGE),start,total:events.length,cursor,
            selected:selected>=0,genres:[''].concat(Array.from(genres).sort())};
    }
    function discover(period=false, genre='', index=0, focusKey='',programme=null,restore=false) {
        const {items,start,total,cursor:selectedIndex,selected,genres}=discoveryPage(period,genre,index,programme);
        if(genre && !genres.includes(genre)){discover(period,'',0,focusKey);return;}
        const reference=({p,stations})=>({channel:stations[0].id,start:p.start,title:p.title});
        function choose(event, startAt=0) {
            const {p,stations}=event;
            const previous={group,query,row,cursor,follow};
            function goBack() {
                ({group,query,row,cursor,follow}=previous);
                discover(period,genre,start+items.indexOf(event),'',reference(event),true);
            }
            function show(c) {
                if(db.lookup.get(c.id)!==c || !c.shows.some(s=>s.start===p.start && s.title===p.title) || p.end<=Date.now()){
                    goBack();return;
                }
                group='all'; query=''; row=visible().indexOf(c);
                visit(p);
                if (p.start>Date.now()) {
                    twoColumns('future',p.title,c.title+'  ·  '+time(p.start)+' – '+time(p.end));
                    noticeOptions(c,p);
                    returnToShelf=goBack;
                    option('return',tr('Volver'),goBack);
                    focus('remind');
                } else {main('row:'+row);tune(c);}
            }
            if (stations.length===1) {show(stations[0]);return;}
            twoColumns('simulcast',p.title,tr('Elegir canal'));
            returnToShelf=goBack;
            if (startAt) option('prev',tr('Anterior'),()=>choose(event,startAt-7));
            stations.slice(startAt,startAt+7).forEach((c,i)=>option('match'+i,c.title,()=>show(c)));
            if (startAt+7<stations.length) option('next',tr('Siguiente'),()=>choose(event,startAt+7));
            option('return',tr('Volver'),goBack);
            focus('match0');
        }
        if(selected && !restore){choose(items[selectedIndex-start]);return;}
        openScene('discover');
        pending=false;
        const header=make('div','vl-tools');
        header.append(make('strong','vl-label-main',tr('Qué ver')),btn('return','‹  '+tr('Guía'),back));
        const periods=[false,true,'next'], modes=['Ahora','Esta noche','A continuación'];
        const times=make('div','vl-tabs'), filters=make('div','vl-tabs vl-genres');
        const grid=make('div','vl-grid'),footer=make('div','vl-pager');
        const periodIndex=periods.indexOf(period),genreIndex=genres.indexOf(genre);
        const changeTime=i=>discover(periods[(i+periods.length)%periods.length],'',0,'when');
        periods.forEach((value,i)=>{
            const active=period===value;
            const button=btn(active?'when':'when'+i,tr(modes[i]),()=>changeTime(active?i+1:i),'vl-pill'+(active?' chosen':''));
            button.setAttribute('aria-pressed',String(active));times.append(button);
        });
        const changeGenre=i=>discover(period,genres[(i+genres.length)%genres.length],0,'genre');
        const first=clamp(genreIndex-2,genres.length-5);
        for(let i=first;i<Math.min(genres.length,first+5);i++){
            const active=i===genreIndex;
            const button=btn(active?'genre':'genre'+i,genres[i]||tr('Todos'),
                ()=>changeGenre(active?i+1:i),'vl-pill'+(active?' chosen':''));
            button.setAttribute('aria-pressed',String(active));filters.append(button);
        }
        const cards=[],eco=app.get('performance')==='eco';
        let picked=selectedIndex-start;
        function paint(now){
            for(const {p,status,track,fill} of cards) {
                const live=p.start<=now;
                const label=live ? tr('En emisión')+'   ·   '+tr('Quedan')+' '+duration(p.end-now) :
                    [p.genre,tr('Próximamente')].filter(Boolean).join('   ·   ');
                if(status.textContent!==label)status.textContent=label;
                track.hidden=!live;
                if(live)fill.style.width=(100*clamp((now-p.start)/(p.end-p.start),1))+'%';
            }
        }
        function loadArt(){
            clearTimeout(artTimer);
            const place=()=>{
                if(suspended||!grid.isConnected)return;
                cards.forEach(({p,card},i)=>{
                    if(!p.image || eco && picked!==i || card.querySelector('.vl-scene'))return;
                    const picture=image(p.image);
                    picture.className='vl-scene';
                    card.insertBefore(picture,card.firstChild);
                });
            };
            if(db.demo)place();else artTimer=setTimeout(place,eco?240:120);
        }
        items.forEach((event,i)=>{
            const {p,stations}=event,station=stations[0];
            const card=btn('event'+i,'',()=>choose(event),'vl-event');
            const channel=make('div','vl-station');
            if(station.image && !p.image)channel.append(image(station.image));
            channel.append(make('span','',station.title));
            if(stations.length>1)channel.append(make('small','','·  '+countLabel(stations.length)));
            const status=make('div','vl-status'),track=make('div','vl-track'),fill=make('b');
            track.append(fill);
            const when=(date(p.start)!==date(Date.now())?date(p.start)+'   ·   ':'')+time(p.start)+'–'+time(p.end);
            card.append(channel,make('div','vl-at',when),make('strong','',p.title),status,track);
            cards.push({card,status,p,track,fill});
            card.addEventListener('focus',()=>{
                if(picked===i)return;
                if(eco){
                    const old=grid.querySelector('.vl-scene');if(old)old.remove();
                    picked=i;loadArt();
                }else picked=i;
            });
            grid.append(card);
        });
        if(!total)grid.append(make('p','vl-no-events',tr('Sin emisiones en esta selección. Comprueba la guía XMLTV.')));
        const prev=start>0, next=start+PAGE<total;
        const page=dir=>discover(period,genre,start+PAGE*dir);
        if(prev)footer.append(btn('prev','‹   '+tr('Anterior'),()=>page(-1)));
        if(total)footer.append(make('span','',tr('Página')+' '+(1+start/PAGE)+' / '+Math.ceil(total/PAGE)));
        if(next)footer.append(btn('next',tr('Siguiente')+'   ›',()=>page(1)));
        stage.append(header,times,filters,grid,footer);
        paint(Date.now());loadArt();
        function key(k){
            if(k==='ChannelUp'&&prev){page(-1);return true;}
            if(k==='ChannelDown'&&next){page(1);return true;}
            const up=k==='Up', down=k==='Down', left=k==='Left';
            if(!up && !down && !left && k!=='Right')return false;
            const dir=left?-1:1;
            if(activeKey==='return'){
                if(down||left)focus('when');
            }else if(activeKey.startsWith('when')){
                if(up)focus('return');
                else if(down)focus('genre');
                else changeTime(periodIndex+dir);
            }else if(activeKey.startsWith('genre')){
                if(up)focus('when');
                else if(down){if(total)focus('event'+picked);}
                else if(genres.length>1)changeGenre(genreIndex+dir);
            }else if(activeKey==='prev'||activeKey==='next'){
                if(up)focus('event'+picked);
                else if(left&&prev)focus('prev');
                else if(k==='Right'&&next)focus('next');
            }else{
                const to=picked+(up?-3:down?3:dir);
                if(up&&to<0)focus('genre');
                else if(down&&to>=items.length){
                    if(picked<3 && items.length>3)focus('event'+(items.length-1));
                    else if(prev||next)focus(next?'next':'prev');
                }else if(to>=0&&to<items.length)focus('event'+to);
                else if(left&&prev)discover(period,genre,start-1);
                else if(!left&&next)page(1);
            }
            return true;
        }
        discovery={key,tick(force=false){
            const now=Date.now();
            if(force||pending||!cards.length||cards.some(({p})=>p.end<=now || period==='next'&&p.start<=now)){
                discover(period,genre,start+picked,activeKey.startsWith('event')?'':activeKey,
                    items.length?reference(items[picked]):null,true);
            }else paint(now);
        }};
        focus(controls.has(focusKey)?focusKey:items.length?'event'+picked:'when');
    }
    function manage(mode = 'hidden', index = 0) {
        const alerts = mode === 'alerts';
        const entries = alerts ? notices.map(({c,p,auto})=>({name:(auto?'▶  ':'')+time(p.start)+'   '+c.title+'   ·   '+p.title,
            fn:()=>{const i=noticeIndex(c,p);if(i>=0)notices.splice(i,1);schedule();}})) :
            prefs.groups.filter(g=>db.groups.has(g)).map(g=>({name:tr('Categoría')+'   ·   '+db.groups.get(g),
                fn:()=>toggleArray(prefs.groups,g)})).concat(prefs.hidden.filter(id=>db.lookup.has(id)).map(id=>({
                    name:db.lookup.get(id).title, fn:()=>toggleArray(prefs.hidden,id)})));
        twoColumns('manage',alerts?'Avisos':'Organizar',alerts?'Pulsa OK para cancelar un aviso.':
            'Mantén OK en un canal para ordenar favoritos u ocultar canales y categorías. Pulsa OK aquí para restaurarlos.');
        if (!entries.length) dialog.append(make('p','',tr(alerts?'No hay avisos.':'No hay canales ni categorías ocultas.')));
        const page = Math.floor(clamp(index,entries.length-1)/7)*7;
        if (page) option('prev',tr('Anterior'),()=>manage(mode,page-7));
        entries.slice(page,page+7).forEach(({name,fn},i)=>option('item'+i,name,()=>{
            fn();manage(mode,page+i);
        }));
        if (entries.length>page+7) option('next',tr('Siguiente'),()=>manage(mode,page+7));
        if (!alerts && prefs.recent.length) option('clear',tr('Borrar recientes'),()=>{prefs.recent=[];save();manage(mode,index);});
        option('return',tr('Volver'),()=>back());
        focus(entries.length?'item'+(clamp(index,entries.length-1)-page):fieldKeys[0]);
    }

    function select(i) {
        row = i;
        const c = list[i];
        if (!c) return;
        const p = summaryAt(c);
        if (!p || (p.start <= Date.now() && p.end > Date.now())) { tune(c); return; }
        twoColumns('future',p.title,c.title + '    ·    ' + date(p.start) + '    ·    ' + time(p.start) + ' – ' + time(p.end));
        if (p.start > Date.now()) {
            noticeOptions(c,p);
        } else if (replayUrl(c,p)) option('replay',tr('Ver desde el principio'),()=>{main('row:'+row);tune(c,p);});
        else dialog.append(make('p','',tr('Esta fuente no ofrece el programa en diferido.')));
        option('live',tr('Ver en directo'),()=>{liveTime();main('row:'+row);tune(c);});
        option('return',tr('Volver'),()=>back());
        focus(fieldKeys[0]);
    }
    function moveDialog(step) {
        const i = fieldKeys.indexOf(activeKey);
        focus(fieldKeys[clamp(i+step,fieldKeys.length-1)]);
    }
    function back() {
        if(returnToShelf){returnToShelf();return true;}
        if (scene !== 'main') {
            const key = scene === 'form' ? (editing==='find'?'find':'source') :
                scene==='manage'?'manage':scene==='discover'?'discover':'row:'+row;
            main(key);
            return true;
        }
        if(beforeGroups) {
            closeGroups(true);
        } else if (!follow) {
            liveTime();
            main('row:'+row);
        } else if (query) {
            query='';row=0;
            main('group:0');
        } else app.rail();
        return true;
    }
    function releaseHold() {
        clearTimeout(hold);
        hold = null;
    }
    function groupKey() { return 'group:'+categories.findIndex(g=>g.id===group); }
    function moveRow(i) {
        if (i<0) {focus(groupKey());return;}
        if (i>=list.length) return;
        if (controls.has('row:'+i)) focus('row:'+i);
        else {row=i;main('row:'+row);}
    }
    function moveSlot(dir) {
        const c = list[row];
        const p = summaryAt(c);
        let next;
        if(dir<0) {
            for(let i=c.shows.length-1;i>=0;i--){
                if(c.shows[i].end<=(p?p.start:cursor)){next=c.shows[i];break;}
            }
        } else next = c.shows.find(x=>x.start>=(p?p.end:cursor));
        if (!next || modeList() || (dir<0 && next.end<=Date.now() && !replayUrl(c,next))) {
            if (dir<0) openGroups();
            return;
        }
        visit(next);
        // Keep the text, clock, logos and row elements still while a programme
        // inside the visible time window gains focus. Only the header changes.
        if (cursor<windowStart || cursor>=windowStart+SPAN) {
            main('row:'+row);return;
        }
        markSelected();
    }
    function markSelected(now=Date.now()) {
        for(let i=offset();i<Math.min(list.length,offset()+PAGE);i++) {
            const slots=controls.get('row:'+i).el.lastChild;
            const show=summaryAt(list[i]);
            describeRow(slots.parentNode,list[i],show);
            for(const cell of slots.children) {
                if(!cell.dataset.start)continue;
                const start=Number(cell.dataset.start);
                cell.classList.toggle('marked',!!show && start===show.start);
                cell.classList.toggle('vl-air',start<=now && now<Number(cell.dataset.end));
            }
            slots.classList.toggle('vl-blank',!show);
        }
        summary();
    }
    function tick(){
        if(discovery && !suspended && pane.contains(document.activeElement)){discovery.tick();return;}
        if(!canRefresh() || refreshIfDue())return;
        const now=Date.now();
        if(pending || modeList() || query || (follow && Math.floor(now/(30*MIN))*(30*MIN)!==windowStart)){
            main(activeKey);return;
        }
        // Stay in the same time window. Keep channel logos, rows and focus.
        if(follow)cursor=now;
        const elapsed=now-windowStart, needle=stage.querySelector('.vl-needle');
        if(elapsed>=0 && elapsed<SPAN){
            if(!needle){main(activeKey);return;}
            needle.style.left=(100*elapsed/SPAN)+'%';
        }else if(needle)needle.remove();
        markSelected(now);
    }
    function key(k,e) {
        if (!pane) return false;
        if (e && e.type==='keyup') {
            if (k!=='OK') return false;
            if (hold) {releaseHold();select(row);}
            longPressed=false;
            return true;
        }
        if (k==='Back') {releaseHold();return back();}
        if (k!=='OK') releaseHold();
        if (k==='OK') {
            if (hold || longPressed || (e && e.repeat)) return true;
            if (scene==='main' && activeKey.startsWith('row:') && e && e.type==='keydown') {
                hold = setTimeout(()=>{longPressed=true;options(list[row]);},580);
            } else if (controls.has(activeKey)) controls.get(activeKey).fn();
            return true;
        }
        const dir = k==='Up' || k==='Left' ? -1 : 1;
        if(discovery)return discovery.key(k);
        if (scene !== 'main') {
            if ((k==='Left'||k==='Right') && scene==='repair' && activeKey==='offset') {
                const action = controls.get(activeKey);
                if (k==='Left' && action.previous) action.previous(); else action.fn();
            } else if (scene==='form' && (activeKey==='m3u' || activeKey==='xc') && (k==='Left'||k==='Right')) {
                form(k==='Left'?'m3u':'xc');
            } else if (k==='Up'||k==='Down') {
                if ((activeKey==='xc'||activeKey==='m3u') && k==='Down') focus(fieldKeys[2]);
                else if ((activeKey==='xc'||activeKey==='m3u') && k==='Up') focus(editing);
                else moveDialog(dir);
            } else if(k==='Left') back();
            return true;
        }
        const toolbar = controlsRow.indexOf(activeKey);
        const onRow = activeKey.startsWith('row:');
        if (k==='Menu') { if (onRow) options(list[row]); else manage(); return true; }
        if (k==='ChannelDown' || k==='ChannelUp') {
            if(beforeGroups)closeGroups(false);
            if(list.length)moveRow(clamp(row+(k==='ChannelDown'?PAGE:-PAGE),list.length-1));
            return true;
        }
        if (k==='Play' && onRow) {tune(list[row]);return true;}
        if (!['Left','Right','Down','Up'].includes(k)) return false;
        if (toolbar>=0) {
            if (k==='Down') focus(list.length?'row:'+row:groupKey());
            else if (k==='Left' && !toolbar) app.rail();
            else if (k!=='Up') focus(controlsRow[clamp(toolbar+dir,controlsRow.length-1)]);
        } else if (onRow) {
            if (k==='Up'||k==='Down') moveRow(row+dir);
            else moveSlot(dir);
        } else {
            const i = categories.findIndex(g=>g.id===group);
            if(k==='Left'){if(beforeGroups)closeGroups(true);app.rail();}
            else if(k==='Right'){
                if(beforeGroups)closeGroups(false);
                else if(list.length)focus('row:'+row);
                else openGroups();
            }else if(k==='Up'&&(!beforeGroups||i===0)){
                if(beforeGroups)closeGroups(true);
                focus('source');
            }else if(i+dir<categories.length)chooseCategory(i+dir,false);
        }
        return true;
    }

    function mount(ctx, opts = {}) {
        unmount();
        init(ctx);
        pane = app.pane;
        const requested=opts.view||app.get('liveView',prefs.mode);
        if (requested==='list'||requested==='guide') prefs.mode = requested;
        if (opts.id) {group='all'; query='';row=Math.max(0,visible().findIndex(c=>c.id===opts.id));}
        liveTime();
        if(opts.appointment && opts.id && db){
            const channel=db.lookup.get(opts.id);
            const show=channel&&!hidden(channel)&&channel.shows.find(p=>p.start===opts.appointment&&p.start>Date.now());
            if(show){prefs.mode='guide';visit(show);}
        }
        suspended=false;
        if (opts.source) form(opts.source==='xc'?'xc':'m3u');
        else if(opts.discover==='now'||opts.discover==='tonight')discover(opts.discover==='tonight','',0,'',opts.programme);
        else main(opts.id ? 'row:'+row : null);
        refreshIfDue();
        timer = setInterval(tick,30000);
        return {key,focus:()=>focus(activeKey),back,resume,suspend};
    }
    function suspend(){
        suspended=true;
        clearTimeout(artTimer);
        releaseHold();longPressed=false;
    }
    function resume(){
        if(!pane)return;
        suspended=false;
        if (scene==='main'){
            if(refreshIfDue())return;
            if(document.activeElement===document.body || canRefresh())main(activeKey);
            else pending=true;
        }else if(discovery && (document.activeElement===document.body || pane.contains(document.activeElement)))discovery.tick(true);
        else if(document.activeElement===document.body)focus(activeKey);
    }
    function unmount() {
        clearInterval(timer);
        clearTimeout(artTimer);
        beforeGroups=null;pending=false;
        if(pane&&pane.parentElement)pane.parentElement.classList.remove('vl-browsing');
        releaseHold();
        longPressed=false;
        if (stage && stage.parentNode) stage.parentNode.removeChild(stage);
        pane=controls=stage=dialog=categoryList=list=categories=discovery=returnToShelf=null;
        activeKey='';
    }
    w.VelaLive = {previewGuide,init,mount,unmount,search,home,nextNotice,reset,publicURL,resume,remember,clearSaved};
})(window);
