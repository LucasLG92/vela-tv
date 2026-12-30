const { IDBFactory }=require('fake-indexeddb');
const { webcrypto }=require('node:crypto');
const fs=require('node:fs'),path=require('node:path'),vm=require('node:vm');
const test=require('node:test'), assert=require('node:assert/strict');
function fixture(crypto=webcrypto){
    const indexedDB=new IDBFactory(),window={indexedDB,crypto,TextEncoder,TextDecoder};
    vm.runInNewContext(fs.readFileSync(path.resolve(__dirname,'../web/vault.js'),'utf8'),{window,Uint8Array,JSON});
    async function records(){
        const db=await new Promise(ok=>{const r=indexedDB.open('vela-tv-sessions-v1-1');r.onsuccess=()=>ok(r.result);});
        const data=await new Promise(ok=>{const r=db.transaction('vault').objectStore('vault').getAll();r.onsuccess=()=>ok(r.result);});
        db.close();return data;
    }
    return {make:window.VelaVault,records};
}
test('real Web Crypto with simulated TV storage, fresh IV, local key, repeat launch and profile isolation',async()=>{
    const {make,records}=fixture();
    const v=make('1',()=>true),sample={token:'session-fixture'};
    assert.equal(make('guest',()=>true),null);
    assert.equal(await v.ready(),true);
    assert.equal(await v.save('plex',sample),true);
    const [key,first]=await records();
    assert.equal(key.extractable,false);
    assert.deepEqual(Object.keys(first).sort(),['bytes','iv']);
    assert.equal(await v.save('plex',sample),true);
    assert.notDeepEqual(first.iv,(await records())[1].iv);
    v.close();
    assert.equal(await v.read('plex'),null);
    const again=make('1',()=>true),other=make('2',()=>true);
    assert.deepEqual(await again.read('plex'),sample);
    assert.equal(await other.read('plex'),null);
    assert.equal(await again.remove('plex'),true);
    assert.equal(await again.read('plex'),null);
    again.close();other.close();
});
test('opt-in, size limit, ordered logout and full erase including key',async()=>{
    const {make,records}=fixture();let consent=false;
    const v=make('1',()=>consent);
    assert.equal(await v.save('live',{type:'demo'}),false);
    consent=true;
    assert.equal(await v.save('key',{}),false);
    assert.equal(await v.save('live',{note:'x'.repeat(32768)}),false);
    const work=v.save('live',{type:'demo'});const done=v.remove('live');
    assert.equal(await work,true);
    assert.equal(await done,true);
    assert.equal(await v.read('live'),null);
    assert.equal(await v.save('jellyfin',{token:'sample'}),true);
    consent=false;
    assert.equal(await v.read('jellyfin'),null);
    assert.equal(await v.clear(),true);
    assert.deepEqual(await records(),[]);
    v.close();
});
test('missing Web Crypto leaves connections temporary',async()=>{
    const {make,records}=fixture(null);
    const v=make('1',()=>true);
    assert.equal(await v.ready(),false);
    assert.equal(await v.save('live',{}),false);
    assert.equal(await v.read('live'),null);
    assert.equal(await v.clear(),true);
    assert.deepEqual(await records(),[]);
    v.close();
});
