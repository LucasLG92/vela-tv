(function (root) {
    'use strict';
    // Only the current profile may keep services connected. Persistent sessions require an explicit native vault opt-in.
    let ctx, profile, view, current, generation = 0, poll, device, selected;
    const services = new Map(), pending = new Set(), pictures = new Map(), imagesWaiting = [];
    let activeImages = 0;
    const PAGE = 14, SHELF = 7, WAIT = 12000, MAX_SAVED = 60;
    const t = value => ctx.t(value);
    const enc = encodeURIComponent;
    const list = value => Array.isArray(value) ? value : [];
    const amount = value => Number.isFinite(+value) && +value > 0 ? +value : 0;
    const label = (value, limit) => String(value || '').replace(/\s+/g, ' ').trim().slice(0, limit || 130);
    const name = s => s.plex ? 'Plex' : 'Jellyfin';
    const eco = () => ctx.get('performance', 'normal') === 'eco';
    const category = item => item.type === 'movie' ? 'movies' : 'series';
    const visibleOnHome = (s, key) => key !== 'resume' || ctx.get('resume' + name(s), true);
    const allRows = s => s.rows.concat(Array.from(s.collections.values()));
    const connected = s => s && services.get(name(s)) === s;
    const running = v => !v || v === view;
    const validID = (s, id) => s.plex ? /^[0-9]{1,20}$/.test(id) : /^[a-f0-9]{32}$/i.test(id);
    const tokenOK = token => typeof token === 'string' && /^[a-z0-9._~+\/=-]{8,2048}$/i.test(token);
    const secureApp = () => ctx.native || root.location.protocol === 'https:' ||
        ['127.0.0.1', 'localhost', '[::1]'].includes(root.location.hostname);

    function serverURL(value) {
        try {
            const url = new URL(value);
            if (url.protocol !== 'https:' || url.username || url.password || url.search || url.hash) return '';
            return url.href.replace(/\/+$/, '');
        } catch (_) { return ''; }
    }
    function clientID() {
        if (!device) {
            const bytes = root.crypto.getRandomValues(new Uint8Array(16));
            device = Array.from(bytes, b => b.toString(16).padStart(2, '0')).join('');
        }
        return device;
    }
    function headers(s) {
        if (s.plex) {
            const h = {'X-Plex-Client-Identifier': s.device || clientID(), 'X-Plex-Product': 'Vela',
                'X-Plex-Version': '0.3.0', 'X-Plex-Platform': 'Tizen'};
            if (s.token) h['X-Plex-Token'] = s.token;
            return h;
        }
        return {Authorization: 'MediaBrowser Client="Vela", Device="Samsung TV", DeviceId="' +
            (s.device || clientID()) + '", Version="0.3.0"' + (s.token ? ', Token="' + s.token + '"' : '')};
    }

    async function request(s, path, options) {
        const o = options || {};
        if (!secureApp() || !running(o.view) || !s.base) throw Error();
        const job = {s, view: o.view, abort: o.abort || new AbortController()};
        pending.add(job);
        const timeout = setTimeout(() => job.abort.abort(), o.timeout || WAIT);
        const h = headers(s);
        h.Accept = o.image ? 'image/jpeg,image/png,image/webp' : 'application/json';
        const init = {headers: h, cache: 'no-store', credentials: 'omit', redirect: 'error',
            method: o.method || 'GET', signal: job.abort.signal, referrerPolicy: 'no-referrer'};
        if (o.body !== undefined) {
            h['Content-Type'] = s.plex ? 'application/x-www-form-urlencoded' : 'application/json';
            init.body = s.plex ? o.body : JSON.stringify(o.body);
        }
        try {
            const r = await root.fetch(s.base + path, init);
            if (!r.ok) throw Object.assign(Error(), {status: r.status});
            if (o.ignore || r.status === 204) return null;
            const size = o.image ? 1024 * 1024 : 3 * 1024 * 1024;
            if (Number(r.headers.get('content-length')) > size) throw Error();
            if (o.image) {
                const b = await r.blob();
                if (!/^image\/(jpeg|png|webp)$/i.test(b.type) || b.size > size) throw Error();
                return b;
            }
            return await r.json();
        } finally {
            pending.delete(job);
            clearTimeout(timeout);
        }
    }

    async function compatible(s, path, old, options) {
        try { return await request(s, path, options); }
        catch (e) {
            if (e.status !== 404) throw e;
            return request(s, old, options);
        }
    }

    // Only resize an item belonging to this server. Never load a provider URL as a DOM image.
    function artPath(s, row) {
        if (!s.plex) {
            const key = row.Type === 'Episode' ? row.SeriesId : row.Id;
            if (validID(s, key)) return '/Items/' + key + '/Images/Primary';
            return '';
        }
        const path = row.grandparentThumb || row.thumb;
        if (!/^\/library\/metadata\/\d+\/thumb(?:\/\d+)?$/.test(path)) return '';
        return path;
    }

    function resizePath(s, path, small) {
        const width = small ? 224 : 340, height = width * 1.5;
        if (s.plex) return '/photo/:/transcode?width=' + width + '&height=' + height + '&minSize=1&upscale=0&url=' + enc(path);
        return path + '?maxWidth=' + width + '&maxHeight=' + height + '&quality=' + (small ? 78 : 84);
    }

    // The full-size hero is independent of the thumbnail cache. Callers opt in
    // only after focus has settled. Keep at most one loaded or pending image.
    let background;
    function clearBackdrop() {
        if (!background) return;
        background.abort.abort();
        if (background.url) URL.revokeObjectURL(background.url);
        background = null;
    }
    function backdropPath(s, row) {
        if (s.plex) {
            const path = row.grandparentArt || row.art;
            return /^\/library\/metadata\/\d+\/art(?:\/\d+)?$/.test(path) ? path : '';
        }
        const id = list(row.BackdropImageTags).length ? row.Id :
            list(row.ParentBackdropImageTags).length && row.ParentBackdropItemId;
        return id && validID(s, id) ? '/Items/' + id + '/Images/Backdrop/0' : '';
    }
    async function backdrop(item) {
        const s = item.s, path = item.backdrop;
        if (!connected(s) || eco() || !path) return '';
        const width = ctx.get('performance', 'normal') === 'cinema' ? 1280 : 960;
        if (background && background.s === s && background.path === path && background.width === width)
            return background.job;
        clearBackdrop();
        const pic = background = {s, path, width, abort: new AbortController()};
        const size = width * 9 / 16;
        const url = s.plex ? '/photo/:/transcode?width=' + width + '&height=' + size + '&upscale=0&url=' + enc(path) :
            path + '?maxWidth=' + width + '&maxHeight=' + size + '&quality=84';
        pic.job = request(s, url, {image: true, timeout: 6000, abort: pic.abort}).then(blob => {
            if (background !== pic || !connected(s) || eco()) return '';
            pic.url = URL.createObjectURL(blob);
            return pic.url;
        }).catch(() => {
            if (background === pic) background = null;
            return '';
        });
        return pic.job;
    }

    function trimArt() {
        const keep = new Set();
        services.forEach(s => allRows(s).forEach(row => {
            if (visibleOnHome(s, row.key)) row.items.forEach(item => keep.add(item.art));
        }));
        services.forEach(s => savedPage(s).forEach(item => keep.add(item.art)));
        if (view) view.visible.forEach(item => keep.add(item.art));
        if (selected) selected.forEach(item => keep.add(item.art));
        for (const [k, pic] of pictures) {
            if (!connected(pic.s) || !keep.has(k)) {
                if (pic.url) URL.revokeObjectURL(pic.url);
                pictures.delete(k);
            }
        }
    }

    async function fetchPicture(s, item, pic) {
        // An older page can still be fetching art while the next page appears.
        // Limit the decoder's input across all pages, both accounts and Search.
        if (activeImages >= (pic.small ? 2 : 3)) await new Promise(resolve => imagesWaiting.push(resolve));
        else activeImages++;
        try {
            if (pictures.get(item.art) !== pic || !connected(s)) return '';
            const blob = await request(s, resizePath(s, item.path, pic.small), {image: true, timeout: 6500});
            if (pictures.get(item.art) !== pic || !connected(s)) return '';
            pic.url = URL.createObjectURL(blob);
            return pic.url;
        } finally {
            if (imagesWaiting.length) imagesWaiting.shift()();
            else activeImages--;
        }
    }

    async function picture(s, item, v) {
        if (!item.path || !connected(s) || !running(v)) return '';
        const key = item.art;
        let pic = pictures.get(key);
        if (!pic) {
            pic = {s, small: eco()};
            pictures.set(key, pic);
            pic.job = fetchPicture(s, item, pic).catch(() => {
                if (pictures.get(key) === pic) pictures.delete(key);
                return '';
            });
        }
        return pic.job;
    }

    async function loadArt(items, v, update) {
        let n = 0;
        async function worker() {
            while (n < items.length && running(v)) {
                const item = items[n++];
                if (!connected(item.s)) continue;
                const src = await picture(item.s, item, v);
                if (src && running(v) && connected(item.s)) update(item, src);
            }
        }
        await Promise.all([worker(), worker(), worker()]);
    }

    function normalize(s, raw) {
        if (!raw) return null;
        const p = s.plex, id = String(p ? raw.ratingKey : raw.Id);
        if (!validID(s, id)) return null;
        let type = p ? raw.type : String(raw.Type).toLowerCase();
        if (type === 'series') type = 'show';
        if (!['show', 'episode', 'movie'].includes(type)) return null;
        const title = label(p ? raw.title : raw.Name);
        if (!title) return null;
        const parent = type === 'episode' ? label(p ? raw.grandparentTitle : raw.SeriesName) : '';
        const user = raw.UserData || {}, path = artPath(s, raw);
        const length = amount(p ? raw.duration : raw.RunTimeTicks) / (p ? 1000 : 1e7);
        const offset = amount(p ? raw.viewOffset : user.PlaybackPositionTicks) / (p ? 1000 : 1e7);
        const season = p ? raw.parentIndex : raw.ParentIndexNumber;
        const episode = p ? raw.index : raw.IndexNumber;
        const number = type === 'episode' && amount(episode) ?
            (season != null ? (!ctx.lang || ctx.lang === 'es' || ctx.lang === 'pt' ? 'T' : 'S') + amount(season) + ' · ' : '') + 'E' + amount(episode) : '';
        const year = amount(p ? raw.year : raw.ProductionYear);
        const subtitle = [number || year, length ? Math.ceil(length / 60) + ' min' : '',
            ...(p ? list(raw.Genre).map(g => g.tag) : list(raw.Genres)).slice(0, 2).map(g => label(g, 26))].filter(Boolean).join(' · ');
        const series = String(p ? raw.grandparentRatingKey : raw.SeriesId);
        const item = {s, id, type, title, parent, number, subtitle, path, backdrop: backdropPath(s, raw),
            series: type === 'episode' && validID(s, series) ? series : '', art: name(s) + ':' + path, length,
            summary: label(p ? raw.summary : raw.Overview, 700), offset: offset < length ? offset : 0,
            watched: p ? amount(raw.viewCount) > 0 : !!user.Played};
        // A server can take a few seconds to reflect its last timeline event.
        // Reopening immediately after Back should resume at the position just left.
        const last = s.justPlayed;
        if (last && last.id === id && Date.now() < last.until) {
            item.offset = last.offset < length ? last.offset : 0;
            if (last.ended) item.watched = true;
        }
        if (connected(s) && s.saved.includes(id)) remember(s, item);
        return item;
    }
    function items(s, data, limit) {
        return list(data).slice(0, limit).map(row => normalize(s, row)).filter(Boolean);
    }
    function plexRows(data) {
        const c = data.MediaContainer || {};
        return c.Metadata || list(c.Hub).reduce((a, hub) => a.concat(list(hub.Metadata)), []);
    }
    function publicCard(item, resume = false) {
        const image = pictures.get(item.art);
        const card = {title: item.parent || item.title, subtitle: [name(item.s), item.number || item.subtitle].filter(Boolean).join(' · '),
            image: image && image.url || '', progress: item.length ? item.offset / item.length : 0,
            saved: item.s.saved.includes(item.id), section: category(item), service: name(item.s),
            secondsLeft: item.offset ? Math.ceil(item.length - item.offset) : 0,
            nextEpisode: resume === true && !item.watched && !item.offset && item.type === 'episode',
            open() {
                if (!connected(item.s)) return;
                current = item.s;
                ctx.go('library', {item: item.id});
            }};
        if (item.backdrop && !eco()) card.loadBackdrop = () => backdrop(item);
        if (resume === true && !item.watched && item.type !== 'show') {
            // The Home screen asks for confirmation before invoking this action.
            card.markWatched = async () => {
                const s = item.s, id = item.id;
                if (!connected(s) || s.marking.has(id) || !s.rows.some(r => r.key === 'resume' && r.items.includes(item))) return false;
                s.marking.add(id);
                try {
                    await mark(s, id);
                    if (!connected(s)) return false;
                    s.justPlayed = {id, ended: true, offset: 0, until: Date.now() + 15000};
                    item.watched = true;
                    item.offset = 0;
                    for (const r of s.rows) if (r.key === 'resume') r.items = r.items.filter(entry => entry.id !== id);
                    if (s.known.has(id)) remember(s, item);
                    ctx.changed();
                    refresh(s, null, id);
                    return true;
                } catch (_) { return false; }
                finally { s.marking.delete(id); }
            };
        }
        return card;
    }

    // The profile store only receives an opaque account namespace and bounded item IDs.
    // If the web runtime lacks Web Crypto or the server cannot identify the account,
    // keep the list in memory rather than sharing a fallback namespace.
    async function savedKey(s, server, user) {
        if (!server || !user || !root.crypto || !root.crypto.subtle) return null;
        try {
            const bytes = new TextEncoder().encode(JSON.stringify([name(s), server, user]));
            const hash = await root.crypto.subtle.digest('SHA-256', bytes);
            return 'titles.' + Array.from(new Uint8Array(hash), x => x.toString(16).padStart(2, '0')).join('');
        } catch (_) { return null; }
    }
    function remember(s, item) {
        s.known.set(item.id, {...item, summary: ''});
    }
    function savedPage(s) {
        return s.saved.slice(0, SHELF).map(id => s.known.get(id)).filter(Boolean);
    }
    function saved() {
        const cards = [];
        services.forEach(s => s.saved.forEach(id => {
            const item = s.known.get(id);
            if (item) cards.push(publicCard(item));
        }));
        return cards;
    }
    function toggleSaved(item, button) {
        const s = item.s;
        if (!connected(s)) return;
        const remove = s.saved.includes(item.id);
        if (remove) {
            s.saved = s.saved.filter(id => id !== item.id);
            s.known.delete(item.id);
        } else {
            s.saved.unshift(item.id);
            if (s.saved.length > MAX_SAVED) s.known.delete(s.saved.pop());
            remember(s, item);
        }
        if (s.storage) ctx.set(s.storage, s.saved.slice());
        button.textContent = t(remove ? 'Guardar en Vela' : 'Quitar de Vela');
        button.setAttribute('aria-pressed', String(!remove));
        trimArt();
        ctx.changed();
    }
    async function metadata(s, id, options) {
        const raw = s.plex ? list((await request(s, '/library/metadata/' + id, options)).MediaContainer.Metadata)[0] :
            await compatible(s, '/Items/' + id + '?userId=' + s.uid + jfFields, '/Users/' + s.uid + '/Items/' + id, options);
        if (!raw || String(s.plex ? raw.ratingKey : raw.Id) !== id) throw Error();
        return raw;
    }
    async function restoreSaved(s) {
        // Most entries are already known from Home. Fetch at most one extra shelf,
        // sequentially, and let normal browsing recover other entries as needed.
        if (!connected(s) || !s.saved.length) return;
        const missing = s.saved.filter(id => !s.known.has(id)).slice(0, SHELF);
        for (const id of missing) {
            if (!connected(s)) return;
            if (!s.saved.includes(id)) continue;
            try { normalize(s, await metadata(s, id, {timeout: 4500})); }
            catch (_) { /* A missing film must not hide the rest of the user's list. */ }
        }
        if (!connected(s)) return;
        await loadArt(savedPage(s), null, function () {});
        if (connected(s)) ctx.changed();
    }
    const jfFields = '&fields=Overview,Genres&enableUserData=true&imageTypeLimit=1';
    const pageArgs = (start, size) => 'X-Plex-Container-Start=' + start + '&X-Plex-Container-Size=' + size;
    function combineResume(active, upcoming, marked) {
        const ids = new Set(), shows = new Set(), found = [];
        for (const item of active.concat(upcoming)) {
            if (item.id === marked || ids.has(item.id) || item.type === 'show' || item.watched && !item.offset) continue;
            if (item.series && shows.has(item.series)) continue;
            ids.add(item.id);
            if (item.series) shows.add(item.series);
            found.push(item);
            if (found.length === SHELF) break;
        }
        return found;
    }
    async function shelf(s, key, marked) {
        const resume = key === 'resume';
        if (s.plex) {
            const path = resume ? '/hubs/continueWatching?count=14' : '/library/recentlyAdded?' + pageArgs(0, 14);
            const all = items(s, plexRows(await request(s, path)), 14);
            return resume ? combineResume(all, [], marked) : all.slice(0, SHELF);
        }
        const qs = 'limit=14&includeItemTypes=Movie,Episode' + jfFields + (resume ? '&mediaTypes=Video' : '&groupItems=false');
        const p = resume ? '/UserItems/Resume' : '/Items/Latest';
        const fetchItems = compatible(s, p + '?userId=' + s.uid + '&' + qs,
            '/Users/' + s.uid + (resume ? '/Items/Resume?' : '/Items/Latest?') + qs);
        if (!resume) return items(s, await fetchItems, 14).slice(0, SHELF);
        const nextUp = request(s, '/Shows/NextUp?userId=' + s.uid + '&limit=14&enableResumable=false' +
            '&enableRewatching=false&enableTotalRecordCount=false' + jfFields, {timeout: 3500});
        const [started, next] = await Promise.all([fetchItems.catch(() => null), nextUp.catch(() => null)]);
        if (!started && !next) throw Error();
        return combineResume(items(s, started && started.Items, 14),
            items(s, next && next.Items, 14).filter(item => item.type === 'episode'), marked);
    }

    async function refresh(s, manual, marked) {
        const version = ++s.version;
        if (manual) restoreCollections(s);
        const rows = await Promise.all(['resume', 'latest'].map(async key => {
            try { return {key, items: await shelf(s, key, marked)}; }
            catch (_) { return {key, items: [], failed: true}; }
        }));
        if (s.version !== version || !connected(s)) return;
        // Keep usable rows during a partial outage, without adding another cache.
        if (marked) rows[0].items = rows[0].items.filter(item => item.id !== marked);
        for (const r of rows) if (r.failed) {
            const old = s.rows.find(previous => previous.key === r.key);
            if (old) r.items = old.items.filter(entry => !marked || r.key !== 'resume' || entry.id !== marked);
        }
        s.rows = rows;
        trimArt();
        ctx.changed();
        if (current === s && view && view === manual) overview(0, 3);
        else if (current === s && view && view.kind === 'overview')
            overview(Math.min(view.row, rows.filter(r => r.items.length).length), view.col);
        // Preload only the artwork still needed on Home after leaving this page.
        else {
            const all = visibleOnHome(s, 'resume') ? rows[0].items.concat(rows[1].items) : rows[1].items;
            await loadArt(all, null, function () {});
            if (s.version === version && connected(s)) ctx.changed();
        }
    }

    const orderPlex = ['addedAt:desc', 'titleSort:asc', 'lastViewedAt:desc', 'originallyAvailableAt:desc', 'year:desc', 'rating:desc', 'duration:desc'];
    const orderJf = ['DateCreated', 'SortName', 'DatePlayed', 'PremiereDate', 'ProductionYear', 'CommunityRating', 'Runtime'];
    async function query(s, opts, v) {
        const {section, page, order, filter, term, show} = opts;
        const size = term ? SHELF : PAGE, start = size * page;
        let raw, total;
        if (s.plex) {
            const type = section === 'movies' ? 1 : 2;
            let path = show ? '/library/metadata/' + show + '/allLeaves?' :
                (opts.folder ? '/library/sections/' + opts.folder.value : '/library') +
                '/all?type=' + type + '&sort=' + orderPlex[order] + '&includeExternalMetadata=0' + filterArgs(s, opts) + '&';
            if (!show && filter) path += (['', 'unwatched=1', 'unwatched=0', 'inProgress=1'][filter]) + '&';
            if (term) path += 'title=' + enc(term) + '&';
            const response = await request(s, path + pageArgs(start, size), {view: v});
            const c = response.MediaContainer || {};
            raw = list(c.Metadata);
            total = c.totalSize;
        } else {
            let path = show ? '/Shows/' + show + '/Episodes?isMissing=false' :
                '/Items?recursive=true&includeItemTypes=' + (section === 'movies' ? 'Movie' : 'Series') +
                '&sortBy=' + orderJf[order] + '&sortOrder=' + (order === 1 ? 'Ascending' : 'Descending') + filterArgs(s, opts);
            if (!show && filter) path += filter === 3 ? '&filters=IsResumable' : '&isPlayed=' + (filter === 2);
            if (term) path += '&searchTerm=' + enc(term);
            const c = await request(s, path + '&userId=' + s.uid + '&limit=' + size + '&startIndex=' + start + jfFields, {view: v});
            raw = list(c.Items);
            total = c.TotalRecordCount;
        }
        const found = items(s, raw, size);
        return {found, next: total == null ? raw.length >= size : start + size < +total};
    }

    async function find(queryText) {
        const id = ++generation;
        const term = label(queryText, 80);
        if (!term || !services.size) { selected = null; trimArt(); return []; }
        const tasks = [];
        for (const s of services.values()) {
            for (const section of ['movies', 'series']) {
                tasks.push(query(s, {section, page: 0, order: 1, term}).then(page => page.found).catch(() => []));
            }
        }
        const groups = await Promise.all(tasks);
        if (id !== generation) return [];
        selected = [].concat(...groups).filter(item => connected(item.s));
        trimArt();
        const result = selected;
        let timer;
        const timeout = new Promise(resolve => { timer = setTimeout(resolve, 1800); });
        await Promise.race([timeout, loadArt(eco() ? result.slice(0, 10) : result, null, function () {})]);
        clearTimeout(timer);
        if (id !== generation || selected !== result) return [];
        return result.filter(item => connected(item.s)).map(publicCard);
    }

    const el = (parent, tag, klass, text) => {
        const node = document.createElement(tag);
        if (klass) node.className = 'vl-' + klass;
        if (text) node.textContent = text;
        parent.appendChild(node);
        return node;
    };
    function leave() {
        clearTimeout(poll);
        if (view) {
            if (view.kind === 'detail') clearBackdrop();
            for (const job of pending) if (job.view === view) job.abort.abort();
            view.node.querySelectorAll('input').forEach(input => { input.value = ''; });
            view.node.remove();
            view = null;
        }
    }
    function page(kind, back) {
        const focusable = !view || ctx.pane.contains(document.activeElement) || document.activeElement === document.body;
        leave();
        const node = el(ctx.pane, 'section', 'library');
        const v = view = {node, kind, back, focusable, rows: [], showImage: new Map(), row: 0, col: 0, visible: []};
        node.classList.add('vl-' + kind);
        return v;
    }
    function row(box, klass) {
        const strip = el(box, 'div', klass || 'actions');
        strip.items = [];
        view.rows.push(strip.items);
        return strip;
    }
    function focusAt(y, x, restore) {
        if (!view) return;
        const line = view.rows[y] || view.rows[0];
        if (!line || !line.length) return;
        const button = line[Math.min(line.length - 1, Math.max(x, 0))];
        if (restore || view.focusable) button.focus({preventScroll: true});
        else { view.row = view.rows.indexOf(line); view.col = line.indexOf(button); }
    }
    function control(line, button) {
        const v = view;
        line.items.push(button);
        button.addEventListener('focus', () => {
            v.row = v.rows.indexOf(line.items);
            v.col = line.items.indexOf(button);
            v.focusable = true;
        });
        return button;
    }
    function action(line, text, click, klass) {
        const b = control(line, el(line, 'button', klass || 'button', text));
        b.type = 'button';
        b.onclick = () => { if (view && view.node.contains(b)) click(); };
        return b;
    }
    function back() {
        if (!view || !view.back) return false;
        view.back();
        return true;
    }
    function key(k, e) {
        if (!view || (e && e.type === 'keyup')) return false;
        const {row: y, col: x, rows} = view;
        if (k === 'Back') return back();
        if (k === 'OK' || k === 'Play' || k === 'Toggle') {
            if (view.kind === 'credentials' && Date.now() < view.ignoreOKUntil) return true;
            if ((!e || !e.repeat) && rows[y] && rows[y][x]) rows[y][x].click();
        } else if (k === 'Left') {
            if (x > 0) focusAt(y, x - 1);
            else ctx.rail();
        } else if (k === 'Right') focusAt(y, x + 1);
        else if (k === 'Up' || k === 'Down') {
            const next = y + (k === 'Down' ? 1 : -1);
            if (rows[next]) {
                if (e && e.repeat && rows[next][0].tagName === 'INPUT') return true;
                focusAt(next, x);
            }
            else if (k === 'Down' && view.next) view.next();
        } else if (k === 'ChannelDown' && view.prev) view.prev();
        else if (k === 'ChannelUp' && view.next) view.next();
        else return false;
        return true;
    }

    function title(node, kicker, text, description) {
        if (kicker) el(node, 'div', 'caption', kicker);
        el(node, 'h1', 'heading', text);
        if (description) el(node, 'p', 'description', description);
    }
    function notice(text, close, retry) {
        const v = page('center', close);
        title(v.node, '', text);
        const bar = row(v.node);
        if (retry) action(bar, t('Reintentar'), retry);
        action(bar, t('Volver'), close);
        focusAt(0, 0);
        return v;
    }
    function wait(text, close) {
        const v = page('center', close);
        el(v.node, 'h2', '', text);
        action(row(v.node), t('Cancelar'), close);
        focusAt(0, 0);
        return v;
    }
    function home(previewOnly = false) {
        const rows = [];
        // A profile may switch to Eco while the Settings pane is still mounted.
        // Avoid revoking an object URL used by an on-screen image.
        if (!previewOnly && services.size && eco()) {
            const attached = new Set(Array.from(document.images, img => img.src));
            let resized = false;
            for (const [k, pic] of pictures) {
                if (pic.small || !pic.url || attached.has(pic.url)) continue;
                URL.revokeObjectURL(pic.url);
                pictures.delete(k);
                resized = true;
            }
            if (resized) services.forEach(s => allRows(s).forEach(row => { row.triedHome = false; }));
        }
        for (const key of ['resume', 'latest', 'movies', 'series']) {
            services.forEach(s => allRows(s).forEach(r => {
                if (r.key !== key || !r.items.length || !visibleOnHome(s, key)) return;
                rows.push({id: name(s).toLowerCase() + '-' + key, section: key === 'resume' ? 'resume' : category(r.items[0]),
                    title: (r.title || t(key === 'resume' ? 'Seguir viendo' : 'Últimas subidas')) +
                    ' · ' + name(s), items: r.items.map(item => publicCard(item, key === 'resume'))});
                if (previewOnly || r.triedHome) return;
                r.triedHome = true;
                const missing = r.items.filter(item => item.path && !(pictures.get(item.art) || {}).url);
                if (missing.length) loadArt(missing, null, function () {}).then(() => {
                    if (connected(s) && allRows(s).includes(r)) ctx.changed();
                });
            }));
        }
        return rows;
    }
    const restoration = new Map();
    const writes = new Map();
    const sessionKey = s => s.plex ? 'plex' : 'jellyfin';
    const canRemember = () => ctx.native && ctx.vault && profile && profile !== 'guest' &&
        profile === ctx.profileId && ctx.get('remember', false) === true;
    const validLink = data => data && typeof data.base === 'string' && data.base.length <= 512 &&
        data.base && serverURL(data.base) === data.base && tokenOK(data.token) &&
        typeof data.device === 'string' && /^[a-f0-9]{32}$/i.test(data.device) && [data.user, data.server].every(id =>
            typeof id === 'string' && /^[a-z0-9._:-]{1,160}$/i.test(id));

    // A logout must run after any pending write to the same profile.
    function queueWrite(job) {
        const owner = profile;
        const next = (writes.get(owner) || Promise.resolve()).then(job).catch(() => false);
        writes.set(owner, next);
        next.then(() => { if (writes.get(owner) === next) writes.delete(owner); });
        return next;
    }
    function persistService(s) {
        if (!canRemember() || !connected(s)) return Promise.resolve(false);
        const vault = ctx.vault;
        return queueWrite(async () => {
            if (!connected(s) || !await vault.ready() || !canRemember() || !connected(s)) return false;
            const record = {base: s.base, user: s.user, server: s.server, token: s.token, device: s.device};
            // Do not let a failed replacement silently restore the old account next time.
            try {
                if (validLink(record) && await vault.save(sessionKey(s), record)) return true;
            } catch (_) { /* Remain connected for this session. */ }
            await vault.remove(sessionKey(s));
            return false;
        });
    }
    async function persist() {
        return (await Promise.all(Array.from(services.values(), persistService))).every(Boolean);
    }
    async function reconnect(plex) {
        const provider = plex ? 'Plex' : 'Jellyfin', key = provider.toLowerCase(), vault = ctx.vault;
        const ticket = {};
        restoration.set(provider, ticket);
        const active = () => restoration.get(provider) === ticket && canRemember() &&
            !services.has(provider);
        try {
            await writes.get(profile);
            if (!active() || !await vault.ready() || !active()) return;
            const record = await vault.read(key);
            if (!active() || !record) return;
            if (!validLink(record) || (!plex && !validID({plex}, record.user))) throw Error();
            const {base, token, server, user, device} = record;
            const s = {base, token, plex, device};
            if (plex) {
                const info = await request(s, '/', {timeout: 6000});
                if (!active() || !info.MediaContainer || info.MediaContainer.machineIdentifier !== server) return;
                const sections = await request(s, '/library/sections', {timeout: 6000});
                if (!sections.MediaContainer) return;
                const display = info.MediaContainer.friendlyName;
                s.label = /:\/\/|[?@=]/.test(display) ? 'Plex' : label(display, 50) || 'Plex';
            } else {
                const me = await request(s, '/Users/Me', {timeout: 6000});
                if (me.Id !== user || (me.ServerId && me.ServerId !== server) || (me.Policy && me.Policy.IsDisabled)) return;
                s.label = t('Mi biblioteca');
                s.uid = user;
            }
            if (active()) await accept(s, null, null, server, user, active);
        } catch (e) {
            // Keep the manual sign-in path available even on a transient vault or network failure.
            if (active() && e && [401, 403].includes(e.status)) queueWrite(() => active() && vault.remove(key));
        } finally {
            if (restoration.get(provider) === ticket) restoration.delete(provider);
        }
    }
    function signOut(s) {
        restoration.delete(name(s));
        if (ctx.native && profile && profile !== 'guest' && ctx.vault) {
            const vault = ctx.vault;
            queueWrite(() => vault.remove(sessionKey(s)));
        }
        if (background && background.s === s) clearBackdrop();
        pending.forEach(job => { if (job.s === s) job.abort.abort(); });
        if (!s.plex) request(s, '/Sessions/Logout', {method: 'POST', ignore: true}).catch(() => {});
        services.delete(name(s));
        s.token = ''; s.rows = []; s.base = ''; s.version++; s.known.clear(); s.collections.clear();
        current = services.values().next().value;
        selected = null;
        generation++;
        trimArt();
        ctx.changed();
    }
    async function accept(s, target, v, server, user, restoring) {
        s.storage = await savedKey(s, server, user);
        if (!running(v) || (restoring && !restoring())) return;
        s.user = String(user || '');
        s.server = server;
        s.device = s.device || clientID();
        const savedIds = s.storage ? ctx.get(s.storage, []) : [];
        s.saved = Array.from(new Set(list(savedIds).filter(id => typeof id === 'string' && validID(s, id)))).slice(0, MAX_SAVED);
        s.known = new Map();
        s.marking = new Set();
        s.collections = new Map();
        s.selection = {};
        if (s.storage) for (const section of ['movies', 'series']) {
            const id = ctx.get(s.storage + '.' + section, '');
            if (typeof id === 'string' && validID(s, id)) s.selection[section] = id;
        }
        s.version = 0;
        s.playId = 0;
        s.rows = [];
        services.set(name(s), s);
        if (restoring) {
            if (!current) current = s;
            if (view && view.kind === 'welcome') {
                if (view.back) sources(view.target, view.back);
                else show(view.target);
            }
        } else {
            current = s;
            show(target);
            if (canRemember()) persistService(s).then(saved => {
                if (!saved && connected(s) && canRemember()) ctx.toast(t('Sesión disponible solo hasta cerrar Vela.'));
            });
        }
        restoreCollections(s);
        refresh(s).then(() => restoreSaved(s));
    }
    function sources(target, close) {
        const v = page('welcome', close);
        v.target = target;
        const hero = el(v.node, 'div', 'lib-intro');
        title(hero, t('Biblioteca'), t('Tus películas y series'), t('Elige un servidor para continuar donde lo dejaste y explorar las últimas subidas.'));
        const bar = row(v.node, 'services');
        ['Plex', 'Jellyfin'].forEach(provider => {
            const s = services.get(provider);
            const button = action(bar, '', () => {
                if (s) {
                    current = s;
                    show(target);
                    return;
                }
                const cancel = () => sources(target, close);
                if (!secureApp()) {
                    notice(t('Para vincular una cuenta, abre la aplicación instalada en la TV o utiliza una conexión HTTPS.'), cancel);
                    return;
                }
                restoration.delete(provider);
                if (provider === 'Plex') plex(target, cancel);
                else jellyfin(target, cancel);
            }, 'service');
            el(button, 'span', 'caption', s ? t('Conectado') : t('Añadir cuenta'));
            el(button, 'strong', '', provider);
            el(button, 'span', 'sub', s ? s.label : provider === 'Plex' ? t('Vincular con código') : t('Iniciar sesión'));
        });
        if (services.size || close) {
            const extra = row(v.node);
            services.forEach(s => action(extra, t('Desconectar') + ' ' + name(s), () => {
                signOut(s);
                sources(target, current ? () => show(target) : null);
            }));
            if (close) action(extra, t('Volver'), close);
        }
        if (!canRemember()) el(v.node, 'p', 'footnote', t('Las cuentas se desconectan al cerrar Vela o cambiar de perfil.'));
        focusAt(0, current && !current.plex ? 1 : 0);
        trimArt();
    }

    const cloud = {base: 'https://plex.tv', plex: true};
    async function plex(target, cancel) {
        const v = wait(t('Solicitando código…'), cancel);
        const retry = () => plex(target, cancel);
        try {
            const pin = await request(cloud, '/api/v2/pins', {view: v, method: 'POST', body: 'strong=false'});
            if (!running(v)) return;
            if (!/^[0-9]+$/.test(pin.id) || !/^[a-z0-9]{4,12}$/i.test(pin.code)) throw Error();
            const p = page('center', cancel);
            title(p.node, 'Plex', 'plex.tv/link', t('Abre esta dirección en tu móvil e introduce el código.'));
            el(p.node, 'div', 'pin', pin.code);
            action(row(p.node), t('Cancelar'), cancel);
            focusAt(0, 0);
            const deadline = Date.now() + Math.min(amount(pin.expiresIn) || 300, 1800) * 1000;
            async function check() {
                if (!running(p)) return;
                if (Date.now() >= deadline) {
                    notice(t('El código ha caducado.'), cancel, retry);
                    return;
                }
                try {
                    const state = await request(cloud, '/api/v2/pins/' + pin.id + '?code=' + enc(pin.code), {view: p});
                    if (!running(p)) return;
                    if (!state.authToken) { poll = setTimeout(check, 3000); return; }
                    if (!tokenOK(state.authToken)) throw Error();
                    const account = {base: cloud.base, plex: true, token: state.authToken};
                    const [resources, user] = await Promise.all([
                        request(account, '/api/v2/resources?includeHttps=1&includeRelay=1', {view: p}),
                        request(account, '/api/v2/user', {view: p, timeout: 5000}).catch(() => ({}))
                    ]);
                    if (!running(p)) return;
                    const servers = [];
                    for (const item of list(resources)) {
                        if (!String(item.provides).split(',').includes('server') || !tokenOK(item.accessToken)) continue;
                        const urls = list(item.connections).slice().sort((a, b) => Number(!!b.local) - Number(!!a.local))
                            .map(c => serverURL(c.uri)).filter(Boolean);
                        const serverName = /:\/\/|[?@=]/.test(item.name) ? '' : label(item.name, 50);
                        if (urls.length) servers.push({urls, token: item.accessToken, label: serverName || 'Plex',
                            server: item.clientIdentifier, user: user.uuid || user.id});
                    }
                    if (!servers.length) notice(t('No hay servidores Plex con conexión HTTPS disponibles.'), cancel, retry);
                    else chooseServer(servers, 0, target, cancel);
                } catch (_) {
                    if (running(p)) notice(t('No se pudo completar la vinculación de Plex.'), cancel, retry);
                }
            }
            poll = setTimeout(check, 3000);
        } catch (_) {
            if (running(v)) notice(t('No se pudo contactar con Plex.'), cancel, retry);
        }
    }
    function chooseServer(servers, start, target, cancel) {
        const v = page('servers', cancel);
        title(v.node, 'Plex', t('Elige un servidor'));
        const again = () => chooseServer(servers, start, target, cancel);
        for (const server of servers.slice(start, start + 5)) {
            action(row(v.node), server.label, async () => {
                const busy = wait(t('Conectando…'), again);
                for (const base of server.urls) {
                    if (!running(busy)) return;
                    const s = {base, plex: true, label: server.label, token: server.token};
                    try {
                        const data = await request(s, '/library/sections', {view: busy, timeout: 5000});
                        if (!running(busy)) return;
                        if (!data.MediaContainer) continue;
                        await accept(s, target, busy, server.server || base, server.user);
                        return;
                    } catch (_) { /* Try the next secure address supplied by Plex. */ }
                }
                if (running(busy)) notice(t('No se pudo abrir el servidor elegido.'), again);
            });
        }
        const controls = row(v.node);
        if (start) action(controls, t('Anterior'), () => chooseServer(servers, start - 5, target, cancel));
        if (start + 5 < servers.length) action(controls, t('Siguiente'), () => chooseServer(servers, start + 5, target, cancel));
        action(controls, t('Cancelar'), cancel);
        focusAt(0, 0);
    }

    function jellyfin(target, cancel) {
        const v = page('credentials', cancel);
        let lastSubmit = Date.now();
        title(v.node, 'Jellyfin', t('Iniciar sesión'));
        const fields = [t('Servidor HTTPS'), t('Usuario'), t('Contraseña')].map((title, y) => {
            const line = row(v.node, 'field');
            const input = control(line, el(line, 'input'));
            input.type = ['url', 'text', 'password'][y];
            input.autocomplete = 'off';
            input.autocapitalize = 'none';
            input.spellcheck = false;
            input.maxLength = [512, 150, 500][y];
            input.placeholder = title;
            input.setAttribute('aria-label', title);
            input.onkeydown = e => {
                const code = e.keyCode;
                if (e.isComposing || ![13, 65376, 40, 38, 27, 10009, 65385].includes(code)) return;
                e.preventDefault();
                e.stopPropagation();
                // Some Samsung keyboards emit both Done and Enter for one OK.
                if (e.repeat) return;
                if (code === 13 || code === 65376) {
                    if (Date.now() - lastSubmit < 160) return;
                    lastSubmit = Date.now();
                    v.ignoreOKUntil = lastSubmit + 160;
                }
                if (code === 13 || code === 65376 || code === 40) focusAt(y + 1, 0);
                else if (code === 38) focusAt(Math.max(y - 1, 0), 0);
                else if (code === 27 || code === 10009 || code === 65385) cancel();
            };
            return input;
        });
        const bar = row(v.node);
        action(bar, t('Conectar'), async () => {
            const base = serverURL(fields[0].value.trim());
            const username = fields[1].value.trim();
            if (!base || !username) {
                ctx.toast(t('Introduce un servidor HTTPS y tu usuario.'));
                focusAt(base ? 1 : 0, 0);
                return;
            }
            const credentials = {Username: username, Pw: fields[2].value};
            const busy = wait(t('Conectando…'), cancel);
            const s = {base, plex: false, label: 'Jellyfin'};
            try {
                const data = await request(s, '/Users/AuthenticateByName', {view: busy, method: 'POST', body: credentials});
                if (!running(busy)) return;
                if (!data.User || !validID(s, data.User.Id) || !tokenOK(data.AccessToken)) throw Error();
                s.uid = data.User.Id;
                s.token = data.AccessToken;
                s.label = t('Mi biblioteca');
                await accept(s, target, busy, data.ServerId || base, s.uid);
            } catch (e) {
                if (running(busy)) notice(t(e.status === 401 ? 'Comprueba tu usuario y contraseña.' :
                    'No se pudo iniciar sesión. Revisa la dirección HTTPS y los permisos del servidor.'), cancel, () => jellyfin(target, cancel));
            }
        });
        action(bar, t('Cancelar'), cancel);
        focusAt(0, 0);
    }

    function serviceSelector(line, section) {
        const s = current;
        action(line, name(s) + '  ▾', () => sources(section, () => show(section)));
    }
    function artwork(box, item, v) {
        const fallback = el(box, 'span', 'fallback', item.title);
        v.visible.push(item);
        function set(src) {
            if (!src || !running(v) || !box.isConnected) return;
            const img = el(box, 'img');
            img.alt = '';
            img.onload = () => { fallback.hidden = true; };
            img.onerror = () => { img.remove(); fallback.hidden = false; };
            img.src = src;
        }
        v.showImage.set(item, set);
        const pic = pictures.get(item.art);
        if (pic && pic.url) set(pic.url);
    }
    function renderImages(v) {
        trimArt();
        const missing = v.visible.filter(item => {
            const pic = pictures.get(item.art);
            return !pic || !pic.url;
        });
        loadArt(missing, v, (item, url) => v.showImage.get(item)(url)).then(() => {
            if (v.kind === 'overview' && running(v)) ctx.changed();
            trimArt();
        });
    }
    function covers(v, group, restore, episodes) {
        const line = row(v.node, 'covers');
        group.forEach((item, index) => {
            const label = episodes ? item.number + ' · ' + item.title : item.parent || item.title;
            const button = action(line, '', () => details(item.s, item.id, () => restore(index)), 'card');
            button.setAttribute('aria-label', label);
            const box = el(button, 'div', 'art');
            artwork(box, item, v);
            if (item.watched) el(box, 'span', 'seen', '✓');
            if (item.offset > 0) {
                const bar = el(box, 'div', 'progress');
                el(bar, 'i').style.width = Math.round(100 * item.offset / item.length) + '%';
            }
            el(button, 'div', 'title', label);
        });
    }
    function homeOptions() {
        const close = () => overview(0, 4);
        const v = page('center', close);
        title(v.node, t('En Inicio'), t('Seguir viendo'), t('Elige qué servicios aparecen en esta fila. Las últimas subidas se muestran por separado.'));
        for (const provider of ['Plex', 'Jellyfin']) {
            const key = 'resume' + provider;
            const line = row(v.node, 'preference');
            const button = action(line, '', () => {
                const on = !ctx.get(key, true);
                ctx.set(key, on);
                const s = services.get(provider);
                if (s) s.rows.forEach(r => { if (r.key === 'resume') r.triedHome = false; });
                update();
                trimArt();
                ctx.changed();
            });
            el(button, 'span', '', provider);
            const state = el(button, 'span', 'state');
            function update() {
                const on = ctx.get(key, true);
                button.setAttribute('aria-pressed', String(on));
                state.textContent = on ? '✓  ' + t('Sí') : t('No');
            }
            update();
        }
        action(row(v.node), t('Volver'), close);
        focusAt(0, 0);
    }
    function overview(y = 0, x = 0) {
        const s = current;
        if (!s) return sources('library');
        const v = page('overview');
        const top = row(v.node);
        serviceSelector(top, 'library');
        action(top, t('Películas'), () => ctx.go('movies'));
        action(top, t('Series'), () => ctx.go('series'));
        action(top, t('Actualizar'), () => {
            const pending = wait(t('Actualizando…'), () => overview(0, 3));
            refresh(s, pending);
        });
        action(top, t('En Inicio'), homeOptions);
        el(top, 'span', 'name', s.label);
        const groups = s.rows.filter(r => r.items.length);
        if (!groups.length) {
            const text = s.rows.some(r => r.failed) ? t('No se pudo cargar la biblioteca. Comprueba el servidor.') :
                s.rows.length ? t('No hay títulos recientes. Explora Películas o Series.') : t('Cargando tu biblioteca…');
            el(v.node, 'p', 'empty', text);
        }
        groups.forEach((r, i) => {
            el(v.node, 'h2', 'shelf', t(r.key === 'resume' ? 'Seguir viendo' : 'Últimas subidas'));
            covers(v, r.items, index => overview(i + 1, index));
        });
        focusAt(y, x);
        renderImages(v);
    }

    // One movie collection and one series collection per connected account.
    // Only the ID is retained between sessions. Titles and art come from the server.
    async function collectionRow(s, section, id, title, v) {
        const o = {view: v, timeout: 7000};
        if (!title) {
            const raw = await metadata(s, id, o);
            if (s.plex ? raw.type !== 'collection' : raw.Type !== 'BoxSet') throw Error();
            title = label(s.plex ? raw.title : raw.Name);
        }
        if (!connected(s)) throw Error();
        const type = section === 'movies' ? 'Movie' : 'Series';
        const path = s.plex ? '/library/metadata/' + id + '/children?' + pageArgs(0, SHELF) :
            '/Items?userId=' + s.uid + '&parentId=' + id + '&includeItemTypes=' + type + '&limit=' + SHELF + jfFields;
        const raw = await request(s, path, o);
        const entries = items(s, s.plex ? plexRows(raw) : raw.Items, SHELF).filter(x => category(x) === section);
        return {key: section, title, items: entries};
    }

    async function restoreCollections(s) {
        for (const section of ['movies', 'series']) {
            const id = s.selection[section];
            if (!id || !connected(s)) continue;
            try {
                const group = await collectionRow(s, section, id);
                if (!connected(s) || s.selection[section] !== id) continue;
                s.collections.set(section, group);
                trimArt();
                ctx.changed();
            } catch (_) { /* A missing collection must not block Home. */ }
        }
    }

    async function collections(s, section, close, library, start = 0) {
        const again = () => collections(s, section, close, library, start);
        const parent = library ? () => collections(s, section, close) : close;
        const busy = wait(t('Cargando…'), parent);
        const limit = 5, folders = s.plex && !library;
        try {
            let rows, total;
            const o = {view: busy};
            if (folders) {
                const c = (await request(s, '/library/sections', o)).MediaContainer;
                const sections = list(c.Directory).filter(d => d.type === (section === 'movies' ? 'movie' : 'show'));
                total = sections.length;
                rows = sections.slice(start, start + limit);
            } else if (s.plex) {
                const c = (await request(s, '/library/sections/' + library + '/collections?' + pageArgs(start, limit), o)).MediaContainer;
                rows = list(c.Metadata).filter(r => r.type === 'collection');
                total = c.totalSize;
            } else {
                const c = await request(s, '/Items?userId=' + s.uid + '&recursive=true&includeItemTypes=BoxSet&sortBy=SortName&startIndex=' +
                    start + '&limit=' + limit, o);
                rows = list(c.Items).filter(r => r.Type === 'BoxSet');
                total = c.TotalRecordCount;
            }
            if (!running(busy) || !connected(s)) return;
            const v = page('servers', parent);
            title(v.node, name(s) + ' · ' + t(section === 'movies' ? 'Películas' : 'Series'),
                folders ? t('Biblioteca') : t('Colecciones en Inicio'));
            function apply(id, group) {
                if (!connected(s)) return;
                if (group) s.collections.set(section, group);
                else s.collections.delete(section);
                s.selection[section] = id;
                if (s.storage) ctx.set(s.storage + '.' + section, id);
                trimArt(); ctx.changed(); close();
            }
            for (const entry of rows.slice(0, limit)) {
                const id = String(folders ? entry.key : s.plex ? entry.ratingKey : entry.Id);
                const title = label(s.plex ? entry.title : entry.Name);
                if (!validID(s, id) || !title) continue;
                const pinned = !folders && s.selection[section] === id;
                action(row(v.node), (pinned ? '✓  ' : '') + title, async () => {
                    if (folders) return collections(s, section, close, id);
                    if (pinned) return apply('', null);
                    const loading = wait(t('Cargando…'), again);
                    try {
                        const group = await collectionRow(s, section, id, title, loading);
                        if (!running(loading)) return;
                        if (group.items.length) apply(id, group);
                        else notice(t('No hay resultados para este filtro.'), again);
                    } catch (_) {
                        if (running(loading)) notice(t('No se pudo cargar esta página.'), again);
                    }
                });
            }
            if (!v.rows.length) el(v.node, 'p', 'description', t('No hay resultados para este filtro.'));
            const controls = row(v.node);
            if (start) action(controls, t('Anterior'), () => collections(s, section, close, library, start - limit));
            if (total == null ? rows.length === limit : start + limit < total)
                action(controls, t('Siguiente'), () => collections(s, section, close, library, start + limit));
            if (s.selection[section]) action(controls, t('Quitar de Inicio'), () => apply('', null));
            action(controls, t('Volver'), parent);
            focusAt(0, 0);
        } catch (_) {
            if (running(busy)) notice(t('No se pudo cargar esta página.'), parent, again);
        }
    }

    // Read facet values from the connected server, never from a single results page.
    // Keep only the requested facet while the editor is visible.
    const facetNames = ['Género', 'Año', 'Clasificación por edades'];
    const facetKeys = plex => plex ? ['genre', 'year', 'contentRating'] : ['genres', 'years', 'officialRatings'];
    function filterArgs(s, opts) {
        const parts = [];
        for (const key of facetKeys(s.plex)) {
            const picked = opts.facets && opts.facets[key];
            if (picked) parts.push(key + '=' + enc(picked.value));
        }
        if (!s.plex && opts.onlyFavorites) parts.push('isFavorite=true');
        if (!s.plex && opts.onlySubtitles) parts.push('hasSubtitles=true');
        return parts.length ? '&' + parts.join('&') : '';
    }

    async function facets(s, opts, close, selected = 0) {
        const isFilm = opts.section === 'movies', type = isFilm ? '1' : '2';
        const keys = facetKeys(s.plex);
        const draft = Object.assign({}, opts, {facets: {...opts.facets}, page: 0});
        const later = () => facets(s, draft, close, selected);
        const modal = (titleText, back) => {
            const v = page('filter', back);
            const left = el(v.node, 'article');
            title(left, name(s), titleText, [draft.folder && draft.folder.label,
                ...keys.map(k => draft.facets[k] && draft.facets[k].label)].filter(Boolean).join('   ·   '));
            v.list = el(v.node, 'div', 'filter-list');
            return v;
        };
        function choice(v, labelText, click) {
            return action(row(v.list), labelText, click);
        }
        function showList(labelText, rows, choose, first = 0, remote) {
            const v = modal(labelText, () => render(selected));
            const shown = rows.slice(first, first + 6);
            const offset = remote ? remote.start : first;
            if (!remote && !first) choice(v, t('Todo'), () => choose(null));
            shown.forEach(item => choice(v, item.label, () => choose(item)));
            if (!shown.length) el(v.list, 'p', 'caption', t('No hay resultados para este filtro.'));
            const footer = row(v.list, 'actions');
            if (offset > 0) action(footer, '‹  ' + t('Anterior'), () =>
                remote ? remote.open(offset - 6) : showList(labelText, rows, choose, offset - 6));
            if (remote ? remote.more : rows.length > first + 6) action(footer, t('Siguiente') + '  ›', () =>
                remote ? remote.open(offset + 6) : showList(labelText, rows, choose, offset + 6));
            if (remote) action(footer, t('Todo'), () => choose(null));
            action(footer, t('Volver'), () => render(selected));
            focusAt(0, 0);
        }
        async function chooseFolder(then) {
            const restore = () => render(selected);
            const busy = wait(t('Cargando…'), restore);
            try {
                const c = (await request(s, '/library/sections', {view: busy})).MediaContainer;
                if (!running(busy)) return;
                const rows = list(c.Directory).filter(d => d.type === (isFilm ? 'movie' : 'show') && validID(s, String(d.key)))
                    .slice(0, 128).map(d => ({value: String(d.key), label: label(d.title)}));
                const choose = item => {
                    if (!item || !draft.folder || item.value !== draft.folder.value) draft.facets = {};
                    draft.folder = item;
                    if (item && then) then(); else restore();
                };
                if (rows.length === 1 && then) choose(rows[0]);
                else showList(t('Biblioteca'), rows, choose);
            } catch (_) {
                if (running(busy)) notice(t('No se pudo cargar esta página.'), restore, later);
            }
        }
        async function options(i, start = 0) {
            const key = keys[i], restore = () => render(selected);
            if (s.plex && !draft.folder) return chooseFolder(() => options(i));
            const busy = wait(t('Cargando…'), restore);
            const choose = item => {
                if (item) draft.facets[key] = item;
                else delete draft.facets[key];
                restore();
            };
            try {
                let rows = [], remote;
                if (s.plex) {
                    const path = '/library/sections/' + draft.folder.value + '/' + key + '?type=' + type + '&' + pageArgs(start, 6);
                    const c = (await request(s, path, {view: busy})).MediaContainer;
                    if (!running(busy)) return;
                    const values = list(c.Directory);
                    rows = values.map(d => ({value: label(d.key, 120), label: label(d.title || d.key)}));
                    // Some older servers return the whole facet, ignoring pagination.
                    if (values.length <= 6) remote = {start, more: values.length === 6 && (c.totalSize == null || start+6 < +c.totalSize),
                        open: pos => options(i,pos)};
                } else {
                    const data = await request(s, '/Items/Filters?userId=' + s.uid +
                        '&includeItemTypes=' + (isFilm ? 'Movie' : 'Series') + '&recursive=true', {view: busy});
                    if (!running(busy)) return;
                    const raw = list(data[['Genres', 'Years', 'OfficialRatings'][i]]);
                    rows = raw.map(x => ({value: label(x,120), label: label(x)}));
                }
                showList(t(facetNames[i]), rows.filter(r => r.value && r.label).slice(0, 512), choose, 0, remote);
            } catch (_) {
                if (running(busy)) notice(t('No se pudo cargar esta página.'), restore, () => options(i, start));
            }
        }
        function render(pos) {
            const v = modal(t('Filtros'), close);
            const line = (labelText, value, click) => {
                const index = v.rows.length;
                const b = choice(v, labelText, () => { selected = index; click(); });
                el(b, 'span', 'filter-value', value + '   ›');
            };
            if (s.plex) line(t('Biblioteca'), draft.folder ? draft.folder.label : t('Todo'), () => chooseFolder());
            keys.forEach((key, i) => line(t(facetNames[i]), draft.facets[key] ? draft.facets[key].label : t('Todo'), () => options(i)));
            if (!s.plex) {
                for (const [k, titleText] of [['onlyFavorites', 'Favoritos'], ['onlySubtitles', 'Subtítulos']])
                    line(t(titleText), t(draft[k] ? 'Sí' : 'No'), () => {draft[k] = !draft[k];render(selected);});
            }
            const bar = row(v.list);
            action(bar, t('Aplicar'), () => catalog(draft, 1));
            action(bar, t('Restablecer'), () => catalog({section: opts.section, order: 0, filter: 0, page: 0}, 0, 4));
            action(bar, t('Volver'), close);
            focusAt(pos, 0);
        }
        render(selected);
    }

    async function catalog(opts, focus = 1, x = 0, close) {
        const s = current, {section, page: index, order, filter, show: series} = opts;
        const v = page('catalog', close);
        const top = row(v.node);
        const again = (change, pos) => catalog(Object.assign({}, opts, change), pos, 0, close);
        if (!series) {
            serviceSelector(top, section);
            const sort = ['Últimas subidas', 'De la A a la Z', 'Vistas recientemente', 'Fecha de estreno', 'Año', 'Puntuación', 'Duración'];
            const watched = ['Todo', 'Pendiente', 'Visto', 'En curso'];
            action(top, t(sort[order]) + '  ›', () => catalog({...opts, order: (order + 1) % sort.length, page: 0}, 0, 1, close));
            action(top, t(watched[filter]) + '  ›', () => catalog({...opts, filter: (filter + 1) % watched.length, page: 0}, 0, 2, close));
            action(top, t('Colecciones en Inicio'), () => collections(s, section, () => catalog(opts, 0, 3, close)));
            const filtered = opts.folder || filterArgs(s, opts);
            action(top, t('Filtros') + (filtered ? '  ✓' : '  ›'), () => facets(s, opts, () => catalog(opts, 0, 4, close)));
        } else {
            action(top, '‹  ' + t('Volver'), close);
            el(top, 'span', 'name', opts.title);
        }
        el(top, 'span', 'page', t('Página') + ' ' + (index + 1));
        const loading = el(v.node, 'p', 'empty', t('Cargando…'));
        focusAt(0, focus === 0 ? x : 0);
        const control = document.activeElement;
        try {
            const result = await query(s, opts, v);
            if (!running(v)) return;
            loading.remove();
            const groups = result.found;
            if (!groups.length) el(v.node, 'p', 'empty', t('No hay resultados para este filtro.'));
            for (let i = 0; i < groups.length; i += SHELF) {
                const y = 1 + i / SHELF;
                covers(v, groups.slice(i, i + SHELF), column => catalog(opts, y, column, close), series);
            }
            if (index || result.next) {
                const bottom = row(v.node, 'pager');
                if (index) {
                    v.prev = () => again({page: index - 1}, 1);
                    action(bottom, '‹  ' + t('Anterior'), v.prev);
                }
                if (result.next) {
                    v.next = () => again({page: index + 1}, 1);
                    action(bottom, t('Siguiente') + '  ›', v.next);
                }
            }
            if (document.activeElement === control && focus && groups.length) focusAt(focus, x);
            renderImages(v);
        } catch (_) {
            if (!running(v)) return;
            loading.textContent = t('No se pudo cargar esta página.');
            action(top, t('Reintentar'), () => again({}, 1));
        }
    }

    async function mark(s, id) {
        if (s.plex) return request(s, '/:/scrobble?identifier=com.plexapp.plugins.library&key=' + id,
            {method: 'PUT', ignore: true});
        return compatible(s, '/UserPlayedItems/' + id + '?userId=' + s.uid,
            '/Users/' + s.uid + '/PlayedItems/' + id, {method: 'POST', ignore: true});
    }
    function progress(s, item, stream, phase, seconds) {
        if (!connected(s)) return;
        const data = {method: 'POST', ignore: true, timeout: 5000};
        if (s.plex) {
            return request(s, '/:/timeline?ratingKey=' + item.id + '&key=' + enc('/library/metadata/' + item.id) +
                '&state=' + (phase === 'Stopped' ? 'stopped' : 'playing') + '&time=' + Math.round(seconds * 1000) +
                '&duration=' + Math.round(item.length * 1000), data);
        }
        data.body = {ItemId: item.id, MediaSourceId: stream.source, PlaySessionId: stream.session,
            PositionTicks: Math.round(seconds * 1e7), PlayMethod: 'DirectPlay', CanSeek: true, IsPaused: false};
        return request(s, '/Sessions/Playing' + (phase ? '/' + phase : ''), data);
    }
    async function direct(s, item, raw, v) {
        // Only identifiers are accepted from the server. Never attach credentials to an external URL.
        if (s.plex) {
            for (const media of list(raw.Media)) {
                const parts = list(media.Part);
                if (parts.length !== 1) continue;
                if (/^\/library\/parts\/[0-9]+\/(?:[0-9]+\/)?[A-Za-z0-9_-]+\.[A-Za-z0-9]+$/.test(parts[0].key)) {
                    return {url: s.base + parts[0].key + '?X-Plex-Token=' + enc(s.token)};
                }
            }
            throw Error();
        }
        const data = await request(s, '/Items/' + item.id + '/PlaybackInfo?userId=' + s.uid, {view: v});
        const source = list(data.MediaSources).find(m => m.SupportsDirectPlay !== false &&
            /^[A-Za-z0-9_-]{1,128}$/.test(m.Id || ''));
        if (!source) throw Error();
        const session = data.PlaySessionId || undefined;
        return {source: source.Id, session, url: s.base + '/Videos/' + item.id + '/stream?static=true&mediaSourceId=' +
            enc(source.Id) + (session ? '&playSessionId=' + enc(session) : '') + '&api_key=' + enc(s.token)};
    }
    async function play(v, item, raw, start, close) {
        if (!ctx.native || !root.webapis || !root.webapis.avplay) {
            ctx.toast(t('Se necesita la aplicación instalada en la TV'));
            return;
        }
        if (v.busy) return;
        v.busy = true;
        const s = item.s;
        try {
            const stream = await direct(s, item, raw, v);
            if (!running(v) || !connected(s)) return;
            let position = start, last = 0, started = false, ended = false;
            const playId = ++s.playId;
            let reports = Promise.resolve();
            function send(phase, elapsed) {
                reports = reports.then(() => progress(s, item, stream, phase, elapsed)).catch(() => {});
            }
            ctx.play({url: stream.url, private: true, title: item.title, subtitle: item.parent || name(s),
                live: false, start,
                onStart() {
                    started = true; last = Date.now();
                    send('', start);
                },
                onProgress(seconds) {
                    position = amount(seconds);
                    if (started && Date.now() - last >= 10000) {
                        send('Progress', position);
                        last = Date.now();
                    }
                },
                onEnd() { ended = true; },
                onClose() {
                    if (!started || !connected(s)) return;
                    // The player closes before it signals natural completion.
                    Promise.resolve().then(() => {
                        if (playId === s.playId && connected(s)) {
                            s.justPlayed = {id: item.id, ended, offset: ended ? 0 : position, until: Date.now() + 15000};
                        }
                        send('Stopped', ended && item.length ? item.length : position);
                        reports.then(async () => {
                            if (!connected(s)) return;
                            if (ended) await mark(s, item.id).catch(() => {});
                            if (!connected(s)) return;
                            if (playId !== s.playId) return;
                            refresh(s, null, ended && item.id);
                            if (running(v) && !v.busy) details(s, item.id, close);
                        });
                    });
                }});
        } catch (_) {
            if (running(v)) ctx.toast(t('Este archivo no está disponible para reproducción directa.'));
        } finally { v.busy = false; }
    }

    async function details(s, id, close) {
        if (!connected(s) || !validID(s, id)) return close();
        const loading = wait(t('Cargando…'), close);
        const reopen = () => details(s, id, close);
        try {
            const opts = {view: loading};
            const raw = await metadata(s, id, opts);
            if (!running(loading)) return;
            const item = normalize(s, raw);
            if (!item || item.id !== id) throw Error();
            const v = page('detail', close);
            if (item.backdrop && !eco()) backdrop(item).then(src => {
                if (!src || !running(v)) return;
                const art = el(v.node, 'img', 'detail-backdrop');
                art.alt = '';
                art.onerror = () => art.remove();
                art.src = src;
            });
            const box = el(v.node, 'div', 'detail-art');
            artwork(box, item, v);
            const side = el(v.node, 'div', 'detail-copy');
            title(side, item.parent ? item.parent + '   ·   ' + name(s) : name(s), item.title, item.subtitle);
            if (item.summary) el(side, 'p', 'summary', item.summary);
            if (item.offset) {
                const track = el(side, 'div', 'progress');
                el(track, 'i').style.width = 100 * item.offset / item.length + '%';
                const mins = Math.ceil((item.length - item.offset) / 60);
                const left = [mins >= 60 ? Math.floor(mins / 60) + ' h' : '', mins % 60 ? mins % 60 + ' min' : ''];
                el(side, 'span', 'sub', left.filter(Boolean).join(' ') + ' ' + t('restantes'));
            }
            const bar = row(side);
            if (item.type === 'show') {
                action(bar, t('Ver episodios'), () => catalog({show: item.id, page: 0, title: item.title}, 1, 0, reopen));
            } else {
                action(bar, t(item.offset ? 'Continuar' : 'Reproducir'), () => play(v, item, raw, item.offset, close));
                if (item.offset) action(bar, t('Desde el inicio'), () => play(v, item, raw, 0, close));
            }
            const bottom = row(side);
            const pinned = s.saved.includes(item.id);
            const save = action(bottom, t(pinned ? 'Quitar de Vela' : 'Guardar en Vela'), () => toggleSaved(item, save));
            save.setAttribute('aria-pressed', String(pinned));
            if (item.type !== 'show' && !item.watched) {
                action(bottom, t('Marcar como visto'), async () => {
                    if (v.busy) return;
                    v.busy = true;
                    try {
                        await mark(s, id);
                        if (!connected(s)) return;
                        s.justPlayed = {id, ended: true, offset: 0, until: Date.now() + 15000};
                        refresh(s, null, id);
                        if (running(v)) {
                            ctx.toast(t('Marcado como visto'));
                            reopen();
                        }
                    } catch (_) {
                        if (running(v)) ctx.toast(t('No se pudo guardar el cambio.'));
                    } finally { v.busy = false; }
                });
            } else if (item.watched) el(bottom, 'span', 'watched', '✓  ' + t('Visto'));
            action(bottom, t('Volver'), close);
            focusAt(0, 0);
            renderImages(v);
        } catch (_) {
            if (running(loading)) notice(t('No se pudo abrir la ficha.'), close, reopen);
        }
    }

    function show(section) {
        if (!current) return sources(section);
        if (section === 'movies' || section === 'series') catalog({section, page: 0, order: 0, filter: 0});
        else overview();
    }
    function unmount() {
        leave();
        trimArt();
    }
    function reset() {
        clearBackdrop();
        leave();
        generation++;
        pending.forEach(job => job.abort.abort());
        services.forEach(s => { s.token = ''; s.rows = []; s.base = ''; s.version++; s.known.clear(); s.collections.clear(); });
        services.clear();
        restoration.clear();
        selected = current = profile = device = null;
        trimArt();
    }
    function init(application) {
        const switched = profile !== application.profileId;
        if (switched) reset();
        ctx = application;
        profile = ctx.profileId;
        if (switched && canRemember()) {
            reconnect(true);
            reconnect(false);
        }
    }
    function mount(application, section, options) {
        init(application);
        selected = null;
        generation++;
        if (current && options && options.item) details(current, String(options.item), () => {
            // The shell consults the active screen before popping its own section history.
            if (view) view.back = null;
            ctx.back();
        });
        else show(section);
        return {key, focus() { if (view) focusAt(view.row, view.col, true); }, back};
    }
    root.VelaLibrary = {init, mount, unmount, reset, persist, search: find, home, saved, clearBackdrop};
})(window);
