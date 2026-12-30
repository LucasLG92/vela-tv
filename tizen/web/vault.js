// Optional, profile-local storage for an installed TV widget. Guest and preview have no vault.
(function(root) {
    'use strict';
    root.VelaVault = function(profile, enabled) {
        if (!/^[123]$/.test(profile)) return null;
        const name = 'vela-tv-sessions-v1-' + profile, bucket = 'vault', limit = 32768;
        const valid = k => ['live','plex','jellyfin'].includes(k);
        let db, key, closed = false, chain = Promise.resolve();
        function run(job, fallback = false) {
            const result = chain.then(job).catch(() => fallback);
            chain = result.then(() => undefined);
            return result;
        }
        function release() {
            if (db) db.close();
            db = key = null;
        }
        async function connect() {
            if (!db) db = await new Promise((ok,fail) => {
                const req = root.indexedDB.open(name,1);
                let blocked = false;
                req.onupgradeneeded = () => req.result.createObjectStore(bucket);
                req.onerror = fail;
                req.onblocked = () => {blocked = true; fail();};
                req.onsuccess = () => {
                    if (blocked) {req.result.close();return;}
                    req.result.onversionchange = release;
                    ok(req.result);
                };
            });
        }
        function access(write, action) {
            return new Promise((ok,fail) => {
                const tx = db.transaction(bucket,write ? 'readwrite' : 'readonly');
                tx.onabort = tx.onerror = fail;
                const request = action(tx.objectStore(bucket));
                tx.oncomplete = () => ok(request.result);
            });
        }
        async function prepare() {
            if (closed) return false;
            if (key) return true;
            const subtle = root.crypto.subtle;
            if (!subtle || !root.TextEncoder || !root.TextDecoder) return false;
            await connect();
            let entry = await access(false,s => s.get('key'));
            if (!entry) {
                const generated = await subtle.generateKey({name:'AES-GCM',length:256},false,['encrypt','decrypt']);
                await access(true,s => s.add(generated,'key'));
                entry = await access(false,s => s.get('key'));
            }
            if (!entry || entry.extractable !== false || closed) return false;
            const probe = {name:'AES-GCM',iv:root.crypto.getRandomValues(new Uint8Array(12))};
            const data = await subtle.encrypt(probe,entry,new Uint8Array([1]));
            await subtle.decrypt(probe,entry,data);
            key = entry;
            return !closed;
        }
        const allowed = () => !closed && enabled() === true;
        const aad = k => new root.TextEncoder().encode(name + '/' + k);
        return {
            ready: () => run(prepare),
            save: (k,value) => run(async () => {
                if (!valid(k) || !allowed() || !await prepare()) return false;
                const data = new root.TextEncoder().encode(JSON.stringify(value));
                if (!data.length || data.length > limit) return false;
                const iv = root.crypto.getRandomValues(new Uint8Array(12));
                const bytes = await root.crypto.subtle.encrypt({name:'AES-GCM',iv,additionalData:aad(k)},key,data);
                if (!allowed()) return false;
                await access(true,s => s.put({iv,bytes},k));
                return true;
            }),
            read: k => run(async () => {
                if (!valid(k) || !allowed() || !await prepare()) return null;
                const row = await access(false,s => s.get(k));
                if (!row || row.iv.byteLength !== 12 || row.bytes.byteLength > limit+16) return null;
                const bytes = await root.crypto.subtle.decrypt({name:'AES-GCM',iv:row.iv,additionalData:aad(k)},key,row.bytes);
                return allowed() ? JSON.parse(new root.TextDecoder().decode(bytes)) : null;
            },null),
            remove: k => run(async () => {
                if (!valid(k)) return false;
                await connect();
                await access(true,s => s.delete(k));
                return true;
            }),
            clear: () => run(async () => {
                await connect();
                await access(true,s => s.clear());
                release();
                return true;
            }),
            close() {closed = true; run(release);}
        };
    };
})(window);
