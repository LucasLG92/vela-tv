// Node + jsdom, with only synthetic HTTPS services. All unexpected requests fail.
const test = require('node:test');
const assert = require('node:assert/strict');
const {readFileSync} = require('node:fs');
const {resolve} = require('node:path');
const {JSDOM} = require('jsdom');
const code = readFileSync(resolve(__dirname, '../web/library.js'), 'utf8');
const uuid = n => String(n).padStart(32, '0');
const turn = () => new Promise(resolve => setImmediate(resolve));
const plexToken = 'test-plex-server-token', jellyToken = 'test-jelly-token';
const plexCloud = 'test-plex-account';
function movie(n = 1, type = 'Movie') {
    return {Name: type + ' ' + n, Id: uuid(n), Type: type, Overview: 'Synopsis',
        UserData: {PlaybackPositionTicks: 210e7}, RunTimeTicks: 3600e7, SeriesId: uuid(2),
        IndexNumber: 1, ParentIndexNumber: 2, SeriesName: 'Series 2'};
}
function plexMovie(id = '21') {
    return {title: 'Film ' + id, type: 'movie', ratingKey: id, duration: 7200000,
        viewOffset: 1800000, thumb: '/library/metadata/' + id + '/thumb/123',
        Media: [{Part: [{key: '/library/parts/51/123/file.mp4'}]}]};
}

function fixture(t, options = {}) {
    const {window: w} = new JSDOM('<main></main>', {
        runScripts: 'outside-only', url: options.url || 'https://test.invalid/'
    });
    const pane = w.document.querySelector('main');
    const stored = options.stored || new Map();
    if (!options.noCrypto) {
        Object.defineProperty(w.crypto, 'subtle', {value:require('node:crypto').webcrypto.subtle});
        w.TextEncoder = TextEncoder;
    }
    const requests = [], unexpected = [], notices = [], revoke = [], created = [], timers = [];
    let overlay, controller, outward = 0, stream = null, maxConcurrent = 0, concurrent = 0;
    w.webapis = {avplay: {}};
    w.URL.createObjectURL = () => { const url = 'blob:demo-' + created.length; created.push(url); return url; };
    w.URL.revokeObjectURL = url => revoke.push(url);
    const original = w.setTimeout.bind(w);
    w.setTimeout = (cb, ms) => ms === 3000 ? timers.push(cb) : original(cb, ms);

    w.fetch = async (value, init) => {
        const url = new URL(value), p = url.pathname, q = url.searchParams;
        const token = init.headers['X-Plex-Token'];
        requests.push({url, p, q, ...init});
        const respond = (json, status = 200) => ({ok: status === 200, status, headers: new Map(), json: async () => json});
        if (url.protocol !== 'https:' || init.credentials !== 'omit' || init.redirect !== 'error') unexpected.push(p);
        if (options.response) {
            const response = await options.response(url, init, respond);
            if (response) return response;
        }
        if (url.hostname === 'plex.tv') {
            if (p === '/api/v2/pins') return respond({id: 654, code: 'DEMO', expiresIn: 100});
            if (p === '/api/v2/pins/654') return respond({authToken: plexCloud});
            if (p === '/api/v2/user' && token === plexCloud) return respond({uuid: options.user || uuid(42)});
            if (p === '/api/v2/resources' && token === plexCloud) return respond([
                {name: 'Plain HTTP', provides: 'server', accessToken: plexToken, connections: [{uri: 'http://insecure.invalid'}]},
                {name: 'Plex Demo', clientIdentifier: 'demo-plex', provides: 'server', accessToken: plexToken, connections: [
                    {uri: 'https://plex.invalid'}, {uri: 'https://unavailable.invalid', local: true}]}]);
        }
        if (url.hostname === 'unavailable.invalid' && p === '/library/sections') return respond({}, 503);
        if (url.hostname === 'plex.invalid' && token === plexToken) {
            if (p === '/library/sections') return respond({MediaContainer: {Directory: []}});
            if (p === '/hubs/continueWatching') return respond({MediaContainer: {Hub: [{Metadata: [plexMovie()]}]}});
            if (p === '/library/recentlyAdded') return respond({MediaContainer: {Metadata: [plexMovie('22')]}});
            if (p === '/library/all') return respond({MediaContainer: {Metadata: q.get('type') === '1' ? [plexMovie()] : []}});
            if (p === '/library/metadata/21') return respond({MediaContainer: {Metadata: [plexMovie()]}});
            if (p === '/:/timeline' || p === '/:/scrobble') return respond({});
        }
        if (url.hostname === 'jelly.invalid') {
            const h = init.headers.Authorization;
            if (p === '/Users/AuthenticateByName' && h.startsWith('MediaBrowser ')) {
                return respond({User: {Id: options.user || uuid(42)}, ServerId: options.server || 'demo-jelly', AccessToken: jellyToken});
            }
            if (!h.includes(jellyToken)) unexpected.push('missing auth');
            if (p === '/Shows/NextUp') return respond({Items: []});
            if (p === '/UserItems/Resume') return respond({Items: [movie()]});
            if (p === '/Items/Latest') return respond([movie(2, 'Series')]);
            if (p === '/Items') {
                const offset = +q.get('startIndex');
                if (q.get('includeItemTypes') === 'Series') return respond({Items: [movie(2, 'Series')]});
                return respond({Items: Array.from({length: offset ? 1 : 14}, (_, i) => movie(i + 1 + offset)),
                    TotalRecordCount: 15});
            }
            if (p === '/Shows/' + uuid(2) + '/Episodes') return respond({Items: [movie(3, 'Episode')]});
            if (p === '/Items/' + uuid(2)) return respond(movie(2, 'Series'));
            if (p === '/Items/' + uuid(3)) return respond(movie(3, 'Episode'));
            if (p === '/Items/' + uuid(1)) return respond(movie());
            if (p.endsWith('/PlaybackInfo')) return respond({MediaSources: [{Id: uuid(4), SupportsDirectPlay: true}], PlaySessionId: 'session-code'});
            if (p.startsWith('/UserPlayedItems/') || p.startsWith('/Sessions/')) return respond({});
        }
        if (p.endsWith('/Images/Primary') || p === '/photo/:/transcode') {
            concurrent++; maxConcurrent = Math.max(maxConcurrent, concurrent);
            await turn(); concurrent--;
            return {ok: true, headers: new Map(), blob: async () => ({size: 1024, type: 'image/jpeg'})};
        }
        unexpected.push(p);
        return respond({}, 404);
    };
    w.eval(code);
    const api = w.VelaLibrary;
    const ctx = {pane, vault: options.vault, section: 'library', native: options.native !== false, profileId: 'p1', t: s => s, changed() {},
        get:(k,d)=>stored.has(k) ? stored.get(k) : d, set:(k,v)=>stored.set(k,v),
        back() { if (!controller.back()) outward++; },
        toast: msg => notices.push(msg), rail() { overlay = 'rail'; }, play(o) { stream = o; },
        go(id, opts) {
            api.unmount();
            ctx.section = id;
            controller = api.mount(ctx, id, opts);
            controller.focus();
        }};
    api.init(ctx);
    ctx.go('library');
    t.after(() => {
        api.reset();
        w.close();
        assert.deepEqual(unexpected, []);
    });
    const focus = () => w.document.activeElement;
    const press = (...keys) => keys.forEach(k => controller.key(k, {type: 'keydown'}));
    function click(text) {
        const button = Array.from(pane.querySelectorAll('button')).find(b => b.textContent.includes(text));
        assert.ok(button, 'Missing button ' + text);
        button.focus();button.click();
    }
    function fill(server = 'https://jelly.invalid') {
        const inputs = pane.querySelectorAll('input');
        [server, 'tester', 'demo-password'].forEach((value, i) => {inputs[i].value = value;});
        return inputs;
    }
    async function jelly() {
        click('Jellyfin');fill();click('Conectar');
        await ready();
    }
    async function ready() {
        for(let i=0;i<100 && !pane.querySelector('.vl-overview');i++)
            await new Promise(resolve=>setTimeout(resolve,1));
        await turn();await turn();
    }
    async function plex() {
        click('Plex');await turn();
        assert.match(pane.textContent, /DEMO/);
        await timers.shift()();
        assert.doesNotMatch(pane.textContent, /Plain HTTP/);
        click('Plex Demo');
        await ready();
    }
    return {api, ctx, w, pane, focus, press, click, requests, notices, fill, jelly, plex, created, revoke, stored,
        timers, ready, maxConcurrent: () => maxConcurrent, stream: () => stream, outward: () => outward, overlay: () => overlay};
}

test('Jellyfin connection, browsing, pagination, sorting and remote focus', async t => {
    const f = fixture(t);
    f.press('Right', 'OK');
    assert.equal(f.focus().type, 'url');
    const inputs = f.fill('http://insecure.invalid');
    f.click('Conectar');
    assert.equal(f.requests.length, 0);
    f.fill(); f.click('Conectar');
    assert.ok(Array.from(inputs).every(input => !input.value));
    await f.ready();
    assert.equal(f.api.home().length, 2);
    assert.ok(f.api.home()[0].items[0].image.startsWith('blob:'));
    f.click('Películas');
    await turn();
    assert.equal(f.pane.querySelectorAll('.vl-card').length, 14);
    f.press('ChannelUp');await turn();
    assert.equal(f.pane.querySelectorAll('.vl-card').length, 1);
    assert.match(f.focus().textContent, /Movie 15/);
    f.press('ChannelDown');await turn();
    assert.match(f.focus().textContent, /Movie 1/);
    f.click('Últimas subidas');await turn();
    assert.match(f.focus().textContent, /De la A/);
    f.click('Todo');await turn();
    assert.ok(f.requests.some(r => r.q.get('sortBy') === 'SortName' && r.q.get('isPlayed') === 'false'));
    f.press('Left', 'Left', 'Left');
    assert.equal(f.overlay(), 'rail');
    assert.ok(f.maxConcurrent() <= 3);
    assert.doesNotMatch(f.pane.outerHTML, /jelly.invalid|demo-password|test-jelly-token/);
    assert.equal(f.w.localStorage.length, 0);
});

test('TV series, episode, direct play, resume reporting and played state', async t => {
    const f = fixture(t);
    await f.jelly();
    f.click('Series');await turn();
    f.press('OK');await turn();
    f.click('Ver episodios');await turn();
    assert.match(f.focus().textContent, /T2 · E1/);
    f.press('OK');await turn();
    f.click('Continuar');await turn();
    const p = f.stream();
    assert.equal(p.start, 210);
    assert.equal(p.private, true);
    assert.ok(p.url.startsWith('https://jelly.invalid/Videos/' + uuid(3)));
    assert.equal(new URL(p.url).searchParams.get('api_key'), jellyToken);
    p.onStart();p.onProgress(270);p.onClose();
    await turn();await turn();
    const end = f.requests.find(r => r.p === '/Sessions/Playing/Stopped');
    assert.equal(JSON.parse(end.body).PositionTicks, 270e7);
    f.click('Marcar como visto');await turn();
    assert.ok(f.requests.some(r => r.p === '/UserPlayedItems/' + uuid(3) && r.method === 'POST'));
    assert.doesNotMatch(f.pane.outerHTML, /jelly.invalid|demo-password|test-jelly-token/);
    f.press('Back');await turn();
    assert.match(f.focus().textContent, /T2 · E1/);
});

test('Plex PIN, secure server fallback, home and search deep links, completion', async t => {
    const f = fixture(t);
    await f.plex();
    const card = f.api.home()[0].items[0];
    assert.equal(card.progress, 0.25);
    assert.doesNotMatch(JSON.stringify(card), /plex.invalid|test-plex/);
    f.api.unmount();
    card.open();await turn();
    f.click('Continuar');await turn();
    const p = f.stream();
    assert.ok(p.url.startsWith('https://plex.invalid/library/parts/51/123/file.mp4?'));
    assert.equal(p.start, 1800);
    p.onStart();p.onClose();p.onEnd();
    await turn();await turn();
    assert.ok(f.requests.some(r => r.p === '/:/scrobble' && r.method === 'PUT' && r.q.get('key') === '21'));
    assert.ok(f.requests.some(r => r.p === '/:/timeline' && r.q.get('state') === 'stopped' && r.q.get('time') === '7200000'));
    f.ctx.back(); assert.equal(f.outward(), 1);
    const found = await f.api.search('Film & Año');
    assert.equal(found[0].title, 'Film 21');
    assert.ok(f.requests.some(r => r.q.get('title') === 'Film & Año'));
    assert.ok(f.requests.every(r => !r.url.href.includes('test-plex')));
    assert.doesNotMatch(f.pane.outerHTML, /plex.invalid|test-plex/);
});

test('Both accounts share Home while profile changes release images and invalidate old cards', async t => {
    const f = fixture(t);
    await f.plex();
    f.click('Plex');await f.jelly();
    const rows = f.api.home();
    assert.equal(rows.length, 4);
    assert.match(rows[1].title, /Jellyfin/);
    assert.match(rows[2].title, /Plex/);
    const results = await f.api.search('first');
    assert.ok(results.some(item => item.title === 'Film 21'));
    assert.ok(results.some(item => item.title === 'Series 2'));
    f.api.init({...f.ctx, profileId: 'p2'});
    results[0].open();await turn();
    assert.equal(f.pane.textContent, '');
    assert.equal(f.api.home().length, 0);
    assert.ok(f.created.length > 0);
    assert.deepEqual(f.revoke.sort(), f.created.sort());
});

test('Cancelling a PIN or leaving the page stops pending checks', async t => {
    const f = fixture(t);
    f.click('Plex');await turn();
    f.click('Cancelar');await f.timers.shift()();
    assert.equal(f.requests.length, 1);
    f.click('Plex');await turn();
    f.api.unmount();await f.timers.shift()();
    assert.equal(f.requests.length, 2);
});

test('Local HTTP preview cannot collect credentials. HTTPS preview cannot hand private video to HTML5', async t => {
    const remote = fixture(t, {url: 'http://demo.invalid/', native: false});
    remote.click('Jellyfin');
    assert.equal(remote.pane.querySelector('input'), null);
    assert.match(remote.pane.textContent, /HTTPS/);
    const secure = fixture(t, {native: false});
    await secure.jelly();
    secure.api.home()[0].items[0].open();await turn();
    secure.click('Continuar');await turn();
    assert.equal(secure.stream(), null);
    assert.ok(secure.notices.some(n => n.includes('TV')));
});

test('A provider cannot redirect a poster or playback token to an external server', async t => {
    const f = fixture(t, {response: (url, opts, reply) => {
        if (url.pathname === '/library/metadata/21') return reply({MediaContainer: {Metadata: [
            {...plexMovie(), thumb: 'https://foreign.invalid/poster', Media: [{Part: [{key: '//foreign.invalid/private.mp4'}]}]}
        ]}});
    }});
    await f.plex();
    f.api.home()[0].items[0].open();await turn();
    f.click('Continuar');await turn();
    assert.equal(f.stream(), null);
    assert.equal(f.pane.querySelector('img'), null);
    assert.ok(f.notices.some(n => n.includes('directa')));
});

test('Saved entries keep only IDs, capped and isolated by provider, server and user', async t => {
    const stored = new Map(), f = fixture(t, {stored});
    await f.jelly();
    f.api.home()[0].items[0].open();await turn();
    f.click('Guardar en Vela');
    assert.equal(f.api.saved()[0].saved, true);
    assert.equal(f.api.home()[0].items[0].saved, true);
    const key = Array.from(stored.keys())[0];
    assert.match(key, /^titles\.[0-9a-f]{64}$/);
    assert.deepEqual(Array.from(stored.get(key)), [uuid(1)]);
    f.api.saved()[0].open();await turn();
    f.click('Quitar de Vela');
    assert.equal(f.api.saved().length, 0);
    f.click('Guardar en Vela');
    f.api.reset();
    assert.equal(f.api.saved().length, 0);
    const other = fixture(t, {stored, user:uuid(37)});
    await other.jelly();
    assert.equal(other.api.saved().length, 0);
    const server = fixture(t, {stored, server:'other-server'});
    await server.jelly();
    assert.equal(server.api.saved().length, 0);
    const mixed = fixture(t,{stored});
    await mixed.plex();
    mixed.api.home()[0].items[0].open();await turn();
    mixed.click('Guardar en Vela');
    mixed.ctx.go('library');mixed.click('Plex');await mixed.jelly();
    assert.equal(mixed.api.saved().length, 2);
    assert.doesNotMatch(JSON.stringify(Array.from(stored)),/demo-|plex|jelly|invalid|Film|Movie|token|password/i);

    stored.set(key, Array.from({length: 65}, (_,i)=>uuid(i+3)));
    const capped = fixture(t,{stored,response:(url,init,respond)=>{
        const m = url.pathname.match(/^\/Items\/([0-9]{32})$/);
        if(m) return respond(movie(+m[1]));
    }});
    await capped.jelly();await turn();
    assert.equal(capped.requests.filter(r=>/^\/Items\/[0-9]{32}$/.test(r.p)).length, 7);
    capped.api.home()[0].items[0].open();await turn();
    capped.click('Guardar en Vela');
    assert.equal(stored.get(key).length, 60);
    assert.equal(stored.get(key)[0],uuid(1));
});

test('Without Web Crypto the list remains session-only', async t=>{
    const stored=new Map(), f=fixture(t,{stored,noCrypto:true});
    await f.jelly();
    f.api.home()[0].items[0].open();await turn();
    f.click('Guardar en Vela');
    assert.equal(f.api.saved().length,1);
    assert.equal(stored.size,0);
});

test('Home IDs do not change with language, preferences hide only resume rows, refresh restores focus', async t=>{
    const stored = new Map(), f = fixture(t,{stored});
    await f.plex();
    f.click('Plex');await f.jelly();
    const rows = () => Array.from(f.api.home());
    const ids = () => rows().map(r => r.id);
    const expected = ['plex-resume','jellyfin-resume','plex-latest','jellyfin-latest'];
    assert.deepEqual(ids(),expected);
    assert.deepEqual(rows().map(r=>r.section),['resume','resume','movies','series']);
    assert.equal(rows()[1].items[0].section,'movies');
    f.ctx.t = s => 'test ' + s;
    assert.deepEqual(ids(),expected);
    f.ctx.t = s => s;
    f.click('En Inicio');
    f.press('OK');
    assert.equal(stored.get('resumePlex'),false);
    assert.deepEqual(ids(),expected.slice(1));
    f.press('Down','OK');
    assert.equal(stored.get('resumeJellyfin'),false);
    assert.deepEqual(ids(),expected.slice(2));
    f.press('Back');
    assert.equal(f.focus().textContent,'En Inicio');
    assert.match(f.pane.textContent,/Seguir viendo/);
    f.click('Actualizar');await f.ready();
    assert.equal(f.focus().textContent,'Actualizar');
    assert.deepEqual(ids(),expected.slice(2));
    const guest = fixture(t);
    await guest.jelly();
    assert.equal(guest.api.home()[0].id,'jellyfin-resume');
});

test('Eco fetches smaller images with at most two workers, including after changing modes', async t=>{
    const stored = new Map([['performance','eco']]), f = fixture(t,{stored});
    await f.jelly();
    f.ctx.go('movies');
    for(let i=0;i<20;i++)await turn();
    assert.ok(f.maxConcurrent()>0 && f.maxConcurrent()<=2);
    const thumbs = f.requests.filter(r => r.p.endsWith('/Images/Primary'));
    assert.ok(thumbs.length>5);
    assert.ok(thumbs.every(r=>r.q.get('maxWidth')==='224' && r.q.get('maxHeight')==='336'));
    const g = fixture(t);
    await g.plex();
    assert.ok(g.requests.some(r=>r.q.get('width')==='340'));
    g.api.unmount();
    g.ctx.set('performance','eco');
    const count = g.requests.length, released = g.revoke.length;
    assert.equal(g.api.home(true)[0].id, 'plex-resume');
    await turn();
    assert.equal(g.revoke.length, released);
    assert.equal(g.requests.length, count);
    g.api.home();await turn();await turn();
    assert.ok(g.requests.some(r=>r.q.get('width')==='224' && r.q.get('height')==='336'));
    assert.ok(g.revoke.length>0);
});

test('Keyboard ignores held directional keys and duplicate Samsung Done/Enter events', t=>{
    const f = fixture(t);
    f.click('Jellyfin');
    const fields = f.pane.querySelectorAll('input');
    const press = (keyCode,repeat=false) => f.focus().dispatchEvent(new f.w.KeyboardEvent('keydown',
        {keyCode,repeat,bubbles:true,cancelable:true}));
    const date = f.w.Date.now();
    f.w.Date.now=()=>date+500;
    press(65376);press(13);
    assert.equal(f.focus(),fields[1]);
    press(40,true);
    assert.equal(f.focus(),fields[1]);
    press(40);press(40);
    assert.equal(f.focus().textContent,'Conectar');
    f.api.unmount();
});

test('Home offers markWatched only on Continue watching and rejects duplicates and stale actions', async t=>{
    for (const service of ['plex','jelly']) {
        const f=fixture(t);
        await f[service]();
        const [resume,latest]=f.api.home();
        assert.equal(latest.items[0].markWatched,undefined);
        const card=resume.items[0];
        const one=card.markWatched();
        assert.equal(await card.markWatched(),false);
        assert.equal(await one,true);
        await turn();await turn();
        assert.ok(!f.api.home().some(row=>row.section==='resume'));
        f.api.reset();
        assert.equal(await card.markWatched(),false);
        assert.equal(f.requests.filter(r=>r.p==='/:/scrobble'||r.p.startsWith('/UserPlayedItems/')).length,1);
    }
});

test('A failed mark leaves Continue watching available for retry',async t=>{
    const f=fixture(t,{response:(url,init,reply)=>{
        if(url.pathname.startsWith('/UserPlayedItems/'))return reply({},403);
    }});
    await f.jelly();
    assert.equal(await f.api.home()[0].items[0].markWatched(),false);
    assert.equal(f.api.home()[0].section,'resume');
});

test('Plex and Jellyfin collections persist only the ID. Reopen, refresh and remove from Home',async t=>{
    for (const plex of [true,false]) {
        const stored=new Map(), id=plex?'47':uuid(47), section=plex?'movies':'series';
        const options={stored,response:(url,init,reply)=>{
            const p=url.pathname, q=url.searchParams;
            if(plex) {
                const item={ratingKey:id,type:'collection',title:'Demo collection'};
                if(url.hostname==='plex.invalid' && p==='/library/sections')return reply({MediaContainer:{Directory:[{type:'movie',key:'1',title:'Demo folder'}]}});
                if(p==='/library/sections/1/collections'||p==='/library/metadata/47')return reply({MediaContainer:{Metadata:[item]}});
                if(p==='/library/metadata/47/children')return reply({MediaContainer:{Metadata:[plexMovie('61')]}});
            } else {
                const item={Id:id,Type:'BoxSet',Name:'Demo collection'};
                if(p==='/Items'&&q.get('includeItemTypes')==='BoxSet')return reply({Items:[item],TotalRecordCount:1});
                if(p==='/Items/'+id)return reply(item);
                if(p==='/Items'&&q.get('parentId')===id)return reply({Items:[movie(88,'Series')]});
            }
        }};
        const f=fixture(t,options),login=plex?'plex':'jelly';
        await f[login]();
        f.ctx.go(section);await turn();
        f.click('Colecciones en Inicio');await turn();
        if(plex){f.click('Demo folder');await turn();}
        f.click('Demo collection');await turn();await turn();
        const extra=f.api.home(true)[2];
        assert.equal(extra.id,(plex?'plex-':'jellyfin-')+section);
        assert.equal(extra.section,section);
        assert.match(extra.title,/Demo collection/);
        assert.deepEqual([...stored.values()],[id]);
        f.api.reset();
        const g=fixture(t,options);
        await g[login]();
        assert.equal(g.api.home()[2].id,extra.id);
        g.click('Actualizar');await g.ready();
        assert.equal(g.api.home()[2].items.length,1);
        g.ctx.go(section);await turn();
        g.click('Colecciones en Inicio');await turn();
        g.click('Quitar de Inicio');await turn();
        assert.equal(g.api.home().length,2);
    }
});

test('Jellyfin Next Up merges one episode per series, preserves resumable priority and tolerates missing support', async t=>{
    const f=fixture(t,{response:(url,init,reply)=>{
        if(url.pathname==='/UserItems/Resume')return reply({Items:[movie(3,'Episode')]});
        if(url.pathname==='/Shows/NextUp')return reply({Items:[
            {...movie(4,'Episode'),UserData:{}},
            {...movie(5,'Episode'),SeriesId:uuid(10),SeriesName:'Series 10',UserData:{}},
            {...movie(6,'Episode'),SeriesId:uuid(10),SeriesName:'Series 10',UserData:{}},
            {...movie(7,'Episode'),SeriesId:uuid(11),UserData:{Played:true}}
        ]});
    }});
    await f.jelly();
    const [active,upcoming]=f.api.home(true)[0].items;
    assert.equal(active.title,'Series 2');
    assert.equal(active.secondsLeft,3390);
    assert.equal(active.nextEpisode,false);
    assert.equal(active.service,'Jellyfin');
    assert.equal(upcoming.title,'Series 10');
    assert.equal(upcoming.secondsLeft,0);
    assert.equal(upcoming.nextEpisode,true);
    assert.equal(f.api.home(true)[0].items.length,2);
    const q=f.requests.find(r=>r.p==='/Shows/NextUp').q;
    assert.equal(q.get('userId'),uuid(42));
    assert.equal(q.get('enableResumable'),'false');
    const g=fixture(t,{response:(url,init,reply)=>url.pathname==='/Shows/NextUp'?reply({},404):null});
    await g.jelly();
    assert.equal(g.api.home()[0].items[0].secondsLeft,3390);
});

test('A Plex update removes the watched episode before choosing an upcoming one from the same series',async t=>{
    const f=fixture(t,{response:(url,init,reply)=>{
        if(url.pathname==='/hubs/continueWatching')return reply({MediaContainer:{Metadata:['21','22'].map(id=>({
            ...plexMovie(id),type:'episode',grandparentTitle:'Demo show',grandparentRatingKey:'90',
            parentIndex:2,index:id==='21'?1:2,viewOffset:id==='21'?1800000:0
        }))}});
    }});
    await f.plex();
    const c=f.api.home(true)[0].items[0];
    assert.equal(c.secondsLeft,5400);
    assert.equal(c.service,'Plex');
    assert.equal(c.nextEpisode,false);
    assert.equal(await c.markWatched(),true);
    await turn();await turn();
    const n=f.api.home(true)[0].items[0];
    assert.equal(n.nextEpisode,true);
    assert.match(n.subtitle,/E2/);
});

test('Plex server filters resolve section-scoped genre IDs, apply them and reset',async t=>{
    const f=fixture(t,{response:(url,init,reply)=>{
        if(url.hostname!=='plex.invalid')return;
        if(url.pathname==='/library/sections')return reply({MediaContainer:{Directory:[
            {type:'movie',key:'1',title:'Movies'},{type:'show',key:'2',title:'Series'}
        ]}});
        if(url.pathname==='/library/sections/1/genre')return reply({MediaContainer:{Directory:[{title:'Drama',key:'112'}]}});
        if(url.pathname==='/library/sections/1/all')return reply({MediaContainer:{Metadata:[plexMovie()]}});
    }});
    await f.plex();f.ctx.go('movies');await turn();
    f.click('Filtros');f.click('Género');await turn();await turn();
    f.click('Drama');f.click('Aplicar');await turn();
    const q=f.requests.find(r=>r.p==='/library/sections/1/all').q;
    assert.equal(q.get('genre'),'112');
    assert.equal(q.get('type'),'1');
    assert.equal(q.get('X-Plex-Container-Start'),'0');
    f.click('Filtros');f.click('Restablecer');await turn();
    assert.ok(f.requests.filter(r=>r.p==='/library/all').length===2);
});

test('Jellyfin server filters combine year, favorites, watch status and subtitles across pages',async t=>{
    const f=fixture(t,{response:(url,init,reply)=>{
        if(url.pathname==='/Items/Filters')return reply({Genres:['Drama','Comedy'],Years:[2024],OfficialRatings:['PG']});
    }});
    await f.jelly();f.ctx.go('movies');await turn();
    f.click('Todo');await turn();f.click('Filtros');f.click('Año');await turn();
    f.click('2024');f.click('Favoritos');f.click('Subtítulos');f.click('Aplicar');await turn();
    f.press('ChannelUp');await turn();
    const qs=f.requests.filter(r=>r.p==='/Items'&&r.q.get('years')==='2024');
    assert.equal(qs.length,2);
    for(const {q} of qs){
        assert.equal(q.get('hasSubtitles'),'true');
        assert.equal(q.get('isPlayed'),'false');
        assert.equal(q.get('isFavorite'),'true');
    }
    assert.equal(qs[1].q.get('startIndex'),'14');
});

test('A single backdrop is loaded on demand, sized and released on focus change or profile exit',async t=>{
    const f=fixture(t,{response:(url,init,reply)=>{
        if(url.pathname==='/hubs/continueWatching')return reply({MediaContainer:{Metadata:[
            {...plexMovie(),art:'/library/metadata/21/art/234'},
            {...plexMovie('23'),art:'/library/metadata/23/art'},
            {...plexMovie('24'),art:'https://other.invalid/poster'}
        ]}});
    }});
    await f.plex();
    const requests=()=>f.requests.filter(r=>(r.q.get('url')||'').includes('/art'));
    const [a,b,c]=f.api.home(true)[0].items;
    assert.equal(c.loadBackdrop,undefined);
    assert.equal(requests().length,0);
    const hero=await a.loadBackdrop();
    assert.match(hero,/^blob:demo-/);
    assert.equal(await a.loadBackdrop(),hero);
    assert.equal(requests().length,1);
    assert.equal(requests()[0].q.get('height'),'540');
    assert.equal(requests()[0].q.get('width'),'960');
    const second=await b.loadBackdrop();
    assert.ok(f.revoke.includes(hero));
    f.api.clearBackdrop();
    assert.ok(f.revoke.includes(second));
    const first=a.loadBackdrop();
    const final=await b.loadBackdrop();
    assert.equal(await first,'');
    assert.ok(requests()[2].signal.aborted);
    f.ctx.set('performance','eco');
    assert.equal(f.api.home(true)[0].items[0].loadBackdrop,undefined);
    f.api.reset();
    assert.ok(f.revoke.includes(final));
    assert.equal(await b.loadBackdrop(),'');
});

test('Resume position in the details panel survives a stale metadata response after Back', async t=>{
    const f=fixture(t);
    await f.jelly();
    f.api.home()[0].items[0].open();await turn();
    f.click('Continuar');await turn();
    const first=f.stream();
    first.onStart();first.onProgress(450);first.onClose();
    await turn();await turn();
    f.click('Continuar');await turn();
    assert.equal(f.stream().start,450);
    assert.ok(!JSON.stringify([...f.stored.entries()]).includes('450'));
});

test('Cancelling a lazy filter request keeps the editor focused and ignores a late response',async t=>{
    let release;
    const f=fixture(t,{response:(url,init,reply)=>{
        if(url.pathname==='/Items/Filters')return new Promise(ok=>{release=()=>ok(reply({Genres:['Late genre']}));});
    }});
    await f.jelly();f.ctx.go('movies');await turn();
    f.click('Filtros');f.click('Género');await turn();
    f.press('Back');release();await turn();
    assert.match(f.focus().textContent,/Género/);
    assert.ok(!f.pane.textContent.includes('Late genre'));
    f.press('Back');await turn();
    assert.match(f.focus().textContent,/Filtros/);
});

function mockSession() {
    const records = new Map(), stored = new Map([['remember', true]]);
    const vault = {
        ready: async () => true,
        read: async key => records.get(key),
        save: async (key, rec) => {records.set(key, JSON.parse(JSON.stringify(rec)));return true;},
        remove: async key => records.delete(key)
    };
    function response(url, init, reply) {
        if (url.pathname === '/Users/Me') return reply({Id: uuid(42), ServerId:'demo-jelly'});
        if (url.pathname === '/' && init.headers['X-Plex-Token'] === plexToken) {
            return reply({MediaContainer: {machineIdentifier:'demo-plex', friendlyName: 'Plex Demo'}});
        }
    }
    return {vault, stored, records, response};
}

test('Native opt-in restores only the validated session, sign-out clears it for both providers', async t => {
    for (const key of ['plex','jelly']) {
        const opt = mockSession();
        const f = fixture(t,opt);
        await f[key]();
        const provider = key === 'jelly' ? 'Jellyfin' : 'Plex';
        const record = opt.records.get(provider.toLowerCase());
        assert.deepEqual(Object.keys(record).sort(), ['base','device','server','token','user']);
        assert.equal(record.token, key === 'jelly' ? jellyToken : plexToken);
        assert.doesNotMatch(JSON.stringify(record), /tester|demo-password|DEMO|test-plex-account/);
        assert.equal(f.w.localStorage.length, 0);
        assert.deepEqual([...f.stored.keys()], ['remember']);
        f.api.reset();
        const g = fixture(t,opt);
        await g.ready();
        assert.equal(g.api.home(true)[0].items[0].service, provider);
        assert.ok(!g.requests.some(r=>r.p.includes('Authenticate')||r.url.hostname==='plex.tv'));
        assert.equal(g.w.localStorage.length, 0);
        g.click(provider);
        g.click('Desconectar ' + provider);
        await turn();
        assert.equal(opt.records.size,0);
        assert.equal(g.api.home(true).length,0);
    }
});

test('Private by default. A native profile can opt in after sign-in, a web preview never persists', async t => {
    for (const native of [true,false]) {
        const opt = mockSession();
        opt.stored.clear();
        const f = fixture(t,{...opt,native});
        await f.jelly();
        assert.equal(opt.records.size,0);
        opt.stored.set('remember',true);
        assert.equal(await f.api.persist(),native);
        assert.equal(opt.records.size,native ? 1 : 0);
    }
});

test('A late session read cannot reconnect after a profile change, and invalid accounts allow manual login', async t => {
    const opt=mockSession(), f=fixture(t,opt);
    await f.jelly();f.api.reset();
    let release;
    const g=fixture(t,{...opt,vault:{...opt.vault,read: key => key==='jellyfin' ?
        new Promise(resolve=>{release=resolve;}) : null}});
    await turn();
    g.ctx.profileId='guest';
    g.ctx.go('library');
    release(opt.records.get('jellyfin'));
    await turn();await turn();
    assert.equal(g.requests.length,0);
    assert.equal(g.api.home(true).length,0);
    const h=fixture(t,{...opt,response:(url,init,reply)=>url.pathname==='/Users/Me'?reply({Id:uuid(20)}):undefined});
    await turn();await turn();
    assert.equal(h.api.home(true).length,0);
    await h.jelly();
    assert.ok(h.api.home(true).length>0);
});

test('Signing out while a native session is being saved clears the record after the write finishes', async t => {
    const opt = mockSession();
    const save = opt.vault.save;
    let unlock;
    opt.vault.save = async (key, value) => {
        await new Promise(resolve => { unlock = resolve; });
        return save(key,value);
    };
    const f = fixture(t,opt);
    await f.jelly();
    f.click('Jellyfin');
    f.click('Desconectar Jellyfin');
    unlock();
    await turn();await turn();
    assert.equal(opt.records.size,0);
    assert.equal(f.api.home(true).length,0);
});

test('A vault error leaves the library usable and never stores account data in web storage', async t => {
    const opt = mockSession();
    opt.vault.ready = async () => { throw Error('unavailable'); };
    const f = fixture(t,opt);
    await f.plex();
    assert.equal(opt.records.size,0);
    assert.equal(f.w.localStorage.length,0);
    assert.ok(f.api.home(true).length>0);
    assert.equal(await f.api.persist(),false);
});

test('Jellyfin season picker pages locally, keeps focus and only fetches the selected episodes', async t => {
    const f = fixture(t, {response(url, init, reply) {
        if (url.pathname === '/Shows/' + uuid(2) + '/Seasons') return reply({Items: Array.from({length: 8},
            (_, i) => ({Id: uuid(20 + i), Type:'Season', SeriesId:uuid(2), IndexNumber:i+1}))});
        if (url.searchParams.get('seasonId') === uuid(26))
            return reply({Items:[{...movie(7,'Episode'), ParentIndexNumber:7}]});
    }});
    await f.jelly();
    f.click('Series');await turn();f.press('OK');await turn();
    f.click('Temporadas');await turn();
    assert.equal(f.focus().textContent,'Temporada 1');
    assert.equal(f.requests.filter(r => r.p.endsWith('/Episodes')).length,0);
    f.press('ChannelUp');assert.equal(f.focus().textContent,'Temporada 7');
    f.press('OK');await turn();
    assert.match(f.focus().textContent,/T7 · E1/);
    f.click('Temporada 7');await turn();
    assert.equal(f.focus().getAttribute('aria-current'),'true');
    f.press('Back');await turn();
    assert.match(f.focus().textContent,/Temporada 7/);
    assert.ok(f.requests.every(r => !r.p.endsWith('/Episodes') || r.q.get('seasonId') === uuid(26)));
});

function jellyEpisodes(url, init, reply) {
    const next = {...movie(4, 'Episode'), IndexNumber:2, UserData:{}};
    if (url.pathname === '/UserItems/Resume') return reply({Items:[movie(3,'Episode')]});
    if (url.searchParams.get('startItemId') === uuid(3)) return reply({Items:[movie(3,'Episode'),next]});
    if (url.pathname === '/Items/' + uuid(4)) return reply(next);
}

test('show shortcut launches the correct resumable Jellyfin episode and waits for OK on next', async t => {
    const f=fixture(t,{response:jellyEpisodes});
    await f.jelly();
    f.click('Series');await turn();f.press('OK');await turn();
    assert.match(f.focus().textContent,/Continuar.*T2 · E1/);
    f.press('OK');await turn();
    const first=f.stream();
    assert.ok(first.url.includes(uuid(3)));
    first.onStart();first.onPause(true,250);first.onPause(true,251);first.onPause(false,250);first.onClose(false);first.onEnd();
    await turn();await turn();
    const reports=f.requests.filter(r=>r.p === '/Sessions/Playing/Progress').map(r=>JSON.parse(r.body));
    assert.deepEqual(reports.map(r=>r.IsPaused),[true,false]);
    assert.deepEqual(reports.map(r=>r.PositionTicks),[250e7,250e7]);
    assert.equal(f.stream(),first);
    assert.match(f.focus().textContent,/Siguiente episodio.*T2 · E2/);
    assert.equal(f.requests.filter(r=>r.p === '/Items/'+uuid(3)).length,1);
    f.press('OK');await turn();
    assert.ok(f.stream().url.includes(uuid(4)));
    assert.equal(f.stream().start,0);
    assert.ok(f.pane.textContent.includes('Episode 4'));
    assert.equal(f.pane.outerHTML.includes('session-code'),false);
});

test('a late Next Up response never steals focus or crosses series boundaries', async t => {
    let finish;
    const f=fixture(t,{response(url,init,reply) {
        if(url.searchParams.get('startItemId'))return new Promise(ok=>{finish=()=>ok(reply({Items:[movie(3,'Episode'),
            {...movie(4,'Episode'),IndexNumber:2,SeriesId:uuid(19)}]}));});
        return jellyEpisodes(url,init,reply);
    }});
    await f.jelly();
    f.api.home()[0].items[0].open();await turn();
    f.press('OK');await turn();
    const stream=f.stream();stream.onStart();stream.onClose(false);stream.onEnd();await turn();
    f.press('Down');const button=f.focus();
    finish();await turn();
    assert.equal(f.focus(),button);
    assert.equal(f.pane.textContent.includes('Siguiente episodio'),false);
    assert.equal(f.requests.some(r=>r.p === '/Items/'+uuid(4)),false);
});

test('a Plex season finale can continue to the next season with one OK, including pause state',async t=>{
    const make=(ratingKey,season,index)=>({...plexMovie(ratingKey),type:'episode',grandparentTitle:'Show',
        parentRatingKey:String(10+season),grandparentRatingKey:'10',parentIndex:season,index,viewOffset:0});
    const a=make('37',1,3),b=make('38',2,1);
    const f=fixture(t,{response(url,init,reply){
        const path=url.pathname;
        const pack=(...items)=>reply({MediaContainer:{Metadata:items}});
        if(path==='/hubs/continueWatching')return pack(a);
        if(path==='/library/metadata/37')return pack(a);
        if(path==='/library/metadata/38')return pack(b);
        if(path==='/library/metadata/11/children')return pack(a);
        if(path==='/library/metadata/10/children')return pack(...[1,2].map(index=>({type:'season',ratingKey:String(10+index),index})));
        if(path==='/library/metadata/12/children')return pack(b);
    }});
    await f.plex();f.api.home()[0].items[0].open();await turn();
    f.press('OK');await turn();const first=f.stream();
    first.onStart();first.onPause(true,111);first.onPause(false,111);first.onClose(false);first.onEnd();
    await turn();await turn();
    assert.deepEqual(f.requests.filter(r=>r.p==='/:/timeline').map(r=>r.q.get('state')),['playing','paused','playing','stopped']);
    assert.match(f.focus().textContent,/Siguiente episodio.*T2 · E1/);
    assert.equal(f.stream(),first);f.press('OK');await turn();
    assert.notEqual(f.stream(),first);
    assert.equal(f.stream().title,'Film 38');
});

test('hidden rows and disabled services keep metadata for editing without fetching art on Home',async t=>{
    const stored=new Map([['shelves',{continue:{hidden:true},'plex-latest':{hidden:true}}]]);
    const f=fixture(t,{stored});
    await f.plex();
    const photos=()=>f.requests.filter(r=>r.p==='/photo/:/transcode');
    assert.ok(photos().length>=2); // Library, not Home.
    f.api.unmount();
    const before=photos().length;
    const card=f.api.home()[0].items[0];
    assert.ok(card.id);
    assert.equal(f.api.home(true)[0].items[0].id,card.id);
    assert.equal(card.image,'');
    stored.set('resumePlex',false);
    assert.equal(f.api.home().length,1);
    assert.equal(f.api.home(true,{includeHiddenResume:true}).length,2);
    stored.set('resumePlex',true);
    stored.set('shelves',{});
    stored.set('libRows',false);
    f.api.home();await turn();await turn();
    assert.equal(photos().length,before);
    stored.set('libRows',true);
    f.api.home();await turn();await turn();
    assert.equal(photos().length,before+2);
});

test('leaving a catalog aborts unnecessary artwork requests while Home keeps active images',async t=>{
    const jobs=[];
    const f=fixture(t,{response(url,init){
        if(url.pathname.endsWith('/Images/Primary')&&!url.pathname.includes(uuid(1))&&!url.pathname.includes(uuid(2))){
            jobs.push(init.signal);
            return new Promise((ok,fail)=>init.signal.addEventListener('abort',()=>fail(Error('cancelled'))));
        }
    }});
    await f.jelly();f.ctx.go('movies');await turn();await turn();
    assert.ok(jobs.length>=1&&jobs.length<=3);
    f.api.unmount();await turn();
    assert.ok(jobs.every(signal=>signal.aborted));
    assert.ok(f.api.home()[0].items[0].image.startsWith('blob:'));
});

test('native quick play starts from Home and returns there without mounting the library',async t=>{
    const f=fixture(t);
    await f.jelly();
    f.api.unmount();
    f.ctx.section='home';
    const rows=f.api.home();
    assert.equal(rows[1].items[0].play,undefined);
    const card=rows[0].items[0];
    const play=card.play();
    assert.equal(await card.play(),null);
    assert.equal(await play,true);
    const stream=f.stream();
    assert.equal(stream.start,210);
    stream.onStart();stream.onProgress(321);stream.onClose(false);
    await turn();await turn();
    assert.equal(f.pane.childElementCount,0);
    assert.equal(f.ctx.section,'home');
    assert.equal(f.api.home()[0].items[0].secondsLeft,3600-321);
    const browser=fixture(t,{native:false});
    await browser.plex();
    assert.equal(browser.api.home()[0].items[0].play,undefined);
});

test('moving out of Home while a Plex film loads cancels it and ignores late replies',async t=>{
    let release,signal;
    const f=fixture(t,{response(url,init,reply){
        if(url.pathname==='/library/metadata/21'){
            signal=init.signal;
            return new Promise(ok=>{release=()=>ok(reply({MediaContainer:{Metadata:[plexMovie()]}}));});
        }
    }});
    await f.plex();
    f.api.unmount();f.ctx.section='home';
    const card=f.api.home()[0].items[0];
    const start=card.play();await turn();
    f.api.cancelQuickPlay();
    assert.ok(signal.aborted);
    release();assert.equal(await start,null);assert.equal(f.stream(),null);
    assert.equal(f.notices.length,0);
    f.ctx.section='settings';
    assert.equal(await card.play(),null);
});

test('delayed starts offer feedback and only a real playback failure suggests a details fallback',async t=>{
    let done;
    const f=fixture(t,{response(url,init,reply) {
        if (url.pathname.endsWith('/PlaybackInfo')) return new Promise(ok=>{done=()=>ok(reply({MediaSources:[]}));});
    }});
    await f.jelly();
    f.api.unmount();
    f.ctx.section='home';
    const original=f.w.setTimeout;
    f.w.setTimeout=(fn,ms)=>original(fn,ms===450?0:ms);
    const start=f.api.home()[0].items[0].play();
    await new Promise(resolve=>setTimeout(resolve,10));
    assert.deepEqual(f.notices,['Cargando…']);
    done();assert.equal(await start,false);
    assert.deepEqual(f.notices,['Cargando…','']);
    assert.equal(f.stream(),null);
});

test('episode pages request at most eight real landscape frames without replacing the series poster', async t=>{
    const f=fixture(t,{response(url,init,reply){
        if(!url.pathname.endsWith('/Episodes'))return;
        const start=+url.searchParams.get('startIndex');
        return reply({Items:Array.from({length:start ? 1:8},(_,i)=>({
            ...movie(30+start+i,'Episode'),IndexNumber:start+i+1,ImageTags:{Primary:'tag'}
        })),TotalRecordCount:9});
    }});
    await f.jelly();
    f.click('Series');await turn();f.press('OK');await turn();f.click('Ver episodios');
    for(let i=0;i<10;i++)await turn();
    assert.equal(f.pane.querySelectorAll('.vl-episodes .vl-art img').length,8);
    assert.equal(f.pane.querySelectorAll('.vl-episodes .vl-covers').length,2);
    assert.match(f.focus().textContent,/57 min restantes/);
    const wide=f.requests.filter(r=>r.p.endsWith('/Images/Primary')&&r.q.get('maxWidth')==='400');
    assert.equal(wide.length,8);
    assert.equal(wide[0].p,'/Items/'+uuid(30)+'/Images/Primary');
    assert.equal(wide[0].q.get('maxHeight'),'225');
    f.press('ChannelUp');await turn();
    assert.ok(f.requests.some(r=>r.p.endsWith('/Episodes')&&r.q.get('limit')==='8'&&r.q.get('startIndex')==='8'));
    assert.match(f.focus().textContent,/T2 · E9/);
    assert.ok(f.api.home()[1].items[0].image.startsWith('blob:'));
});

test('Movies keeps one strip on screen, loads the next on demand, and returns to a title after reordering', async t => {
    let order = Array.from({length: 14}, (_, i) => i + 1);
    const f = fixture(t, {response(url, init, reply) {
        if (url.pathname === '/Items') return reply({Items: order.map(i => movie(i)), TotalRecordCount: 14});
        if (url.pathname === '/Items/' + uuid(8)) return reply(movie(8));
    }});
    await f.jelly();
    f.ctx.go('movies');
    for (let i=0; i<10; i++) await turn();
    const hero = () => f.pane.querySelector('.vl-spot h1').textContent;
    const visible = () => f.pane.querySelectorAll('.vl-covers:not([hidden]) .vl-card');
    const onPage = n => f.requests.some(r => r.p === '/Items/' + uuid(n) + '/Images/Primary');
    assert.equal(hero(), 'Movie 1');
    assert.equal(visible().length, 7);
    assert.ok(onPage(7) && !onPage(8));
    f.press(...Array(7).fill('Right'));
    assert.equal(hero(), 'Movie 8');
    assert.equal(f.focus(), visible()[0]);
    assert.equal(f.pane.querySelector('.vl-page').textContent, '8 / 14');
    assert.ok(onPage(8));
    f.press('Left');
    assert.equal(hero(), 'Movie 7');
    f.press('Right', 'Up', 'Down');
    assert.equal(f.focus(), visible()[0]);
    assert.equal(hero(), 'Movie 8');
    f.press('OK'); await turn();
    assert.equal(f.pane.querySelector('.vl-detail .vl-heading').textContent, 'Movie 8');
    order = [8, ...order.filter(id => id !== 8)];
    f.press('Back'); await turn();
    assert.equal(hero(), 'Movie 8');
    assert.equal(f.focus(), visible()[0]);
    assert.equal(f.pane.querySelector('.vl-page').textContent, '1 / 14');
});

test('Movie hero starts the selected movie only after an explicit request and supports saving from the catalogue', async t => {
    const f = fixture(t);
    await f.jelly();
    f.ctx.go('movies'); await turn();
    f.press('Up', 'Up');
    assert.match(f.focus().textContent, /Continuar/);
    f.press('Right', 'Right', 'OK');
    assert.equal(f.focus().getAttribute('aria-pressed'), 'true');
    assert.equal(f.api.saved()[0].title, 'Movie 1');
    assert.equal(f.stream(), null);
    f.press('Left', 'Left', 'OK'); await turn();
    assert.equal(f.stream().start, 210);
    assert.equal(f.stream().title, 'Movie 1');
    assert.ok(f.stream().private);
    assert.doesNotMatch(f.pane.outerHTML, /jelly.invalid|test-jelly-token/);
});

test('The catalogue debounces backdrops and releases the active panorama on exit', async t => {
    const f = fixture(t, {response(url, init, reply) {
        if (url.pathname === '/library/all') return reply({MediaContainer: {
            Metadata: ['21', '22', '23'].map(id => ({
                ...plexMovie(id), art:'/library/metadata/' + id + '/art',
                summary:'Synopsis ' + id, audienceRating:8.3, year:2020
            }))
        }});
    }});
    await f.plex();
    f.ctx.go('movies'); await turn();
    const shots = () => f.requests.filter(r => (r.q.get('url') || '').endsWith('/art'));
    f.press('Right', 'Right');
    assert.equal(shots().length, 0);
    assert.match(f.pane.querySelector('.vl-spot .vl-summary').textContent, /Synopsis 23/);
    assert.match(f.pane.querySelector('.vl-spot .vl-description').textContent, /2020 · 2 h · ★ 8\.3.*1 h 30 min restantes/);
    await new Promise(resolve => setTimeout(resolve,240));
    assert.deepEqual(shots().map(r => r.q.get('url')), ['/library/metadata/23/art']);
    const image = f.pane.querySelector('.vl-scene').src;
    f.api.unmount();
    assert.ok(f.revoke.includes(image));
});

test('Local sample catalogue, direct clip, details, save, sort and return use only bundled assets', async t => {
    const f = fixture(t, {native:false});
    f.w.eval(readFileSync(resolve(__dirname,'../web/data.js'), 'utf8'));
    let played = 0;
    f.w.VelaHub = {demo() { played++; }};
    f.ctx.go('movies');
    assert.equal(f.pane.querySelector('.vl-scene').getAttribute('src'), 'media/sintel.jpg');
    assert.equal(f.pane.querySelectorAll('.vl-card').length, 7);
    f.press('Up','Up','OK');
    assert.equal(played, 1);
    f.press('Down','Down','Right','OK');
    assert.match(f.pane.querySelector('.vl-heading').textContent, /Spring/);
    assert.match(f.pane.textContent, /Vídeo no incluido/);
    f.press('OK', 'Back');
    assert.deepEqual(Array.from(f.stored.get('saved')), [7]);
    assert.equal(f.focus().getAttribute('aria-label'), 'Spring');
    f.press('Up', 'Right', 'OK');
    assert.equal(f.focus().getAttribute('aria-label'), 'Spring');
    assert.match(f.pane.textContent, /De la A/);
    assert.equal(f.requests.length, 0);
    f.stored.set('samples',false);
    f.ctx.go('movies');
    assert.ok(f.pane.querySelector('.vl-services'));
});

test('Eco discards each previously shown strip, preserving shared Home art and loading only seven posters', async t => {
    const f = fixture(t, {stored: new Map([['performance', 'eco']])});
    await f.jelly();
    f.ctx.go('movies');
    const posters = () => f.pane.querySelectorAll('.vl-card img');
    for (let i=0; i<10; i++) await turn();
    const first = posters()[0].src;
    const third = posters()[2].src;
    assert.equal(posters().length, 7);
    f.press('Down');
    for (let i=0; i<10; i++) await turn();
    assert.equal(posters().length, 7);
    assert.ok(f.revoke.includes(third));
    assert.ok(!f.revoke.includes(first));
    assert.equal(f.pane.querySelector('.vl-spot h1').textContent, 'Movie 8');
    f.press('Left');
    for (let i=0; i<10; i++) await turn();
    assert.equal(posters().length, 7);
    assert.equal(posters()[0].src, first);
    assert.equal(f.pane.querySelector('.vl-spot h1').textContent, 'Movie 7');
});

test('Media Play resumes a movie without opening another title, while OK still opens its detail', async t => {
    const f = fixture(t);
    await f.plex();
    f.ctx.go('movies'); await turn();
    f.press('OK'); await turn();
    assert.equal(f.stream(), null);
    f.press('Back'); await turn();
    f.press('Play'); await turn();
    assert.equal(f.stream().start, 1800);
    assert.equal(f.stream().title, 'Film 21');
    const manifest = readFileSync(resolve(__dirname,'../web/config.xml'), 'utf8');
    const version = manifest.match(/<widget[^>]+version="([^"]+)"/)[1];
    assert.equal(f.requests.find(r => r.p === '/library/all').headers['X-Plex-Version'], version);
});

test('Play on a recent Plex film resolves its own metadata and cannot auto-start the wrong id',async t=>{
    let wrong=true;
    const f=fixture(t,{response(url,init,reply){
        if(url.pathname==='/library/metadata/22')
            return reply({MediaContainer:{Metadata:[plexMovie(wrong?'21':'22')]}});
    }});
    await f.plex();f.api.unmount();f.ctx.section='home';
    const item=f.api.home()[1].items[0];
    assert.equal(item.title,'Film 22');
    assert.equal(await item.playFromHome(),false);
    assert.equal(f.stream(),null);
    wrong=false;
    assert.equal(await item.playFromHome(),true);
    assert.equal(f.stream().title,'Film 22');
    assert.equal(f.ctx.section,'home');
});
