// Public metadata only. The PC signs and installs widgets. No APK, tokens or local data here.
(function(root){
    'use strict';
    const version='0.6.2-beta.1';
    const repo='LucasLG92/vela-tv';
    const base='https://api.github.com/repos/'+repo+'/releases?per_page=24&page=';
    const limit=512*1024,hour=3600000;
    const valid=s=>typeof s==='string'&&/^(?:0|[1-9]\d{0,5})\.(?:0|[1-9]\d{0,5})\.(?:0|[1-9]\d{0,5})-beta\.1$/.test(s);
    const parts=s=>s.split('-')[0].split('.');
    function compare(a,b){
        const x=parts(a),y=parts(b);
        return (x[0]-y[0])||(x[1]-y[1])||(x[2]-y[2]);
    }
    function notes(body){
        if(typeof body!=='string')return [];
        // Retain a small, readable changelog. GitHub Markdown never becomes markup or links.
        const lines=body.slice(0,12000).split(/\r?\n/).filter(s=>/^\s*[-*] /.test(s));
        return lines.slice(0,8).map(s=>s.replace(/^\s*[-*] /,'').replace(/!?\[([^\]]*)\]\([^)]+\)/g,'$1')
            .replace(/https?:\/\/\S+|<[^>]*>|[*`]|[\u0000-\u001f\u202a-\u202e\u2066-\u2069]/g,'').trim().slice(0,360)).filter(Boolean);
    }
    function entry(r){
        if(!r||r.draft!==false||r.prerelease!==true||!r.published_at||
            typeof r.tag_name!=='string'||!r.tag_name.startsWith('tizen-v')||!Array.isArray(r.assets))return null;
        const id=r.tag_name.slice(7);
        if(!valid(id))return null;
        const prefix='https://github.com/'+repo+'/releases/download/'+r.tag_name+'/';
        const expected=['Vela-Samsung-'+id+'.zip','Vela-Tizen-'+id.split('-')[0]+'-unsigned.wgt','SHA256SUMS'];
        for(const name of expected){
            const assets=r.assets.filter(a=>a&&a.name===name);
            if(assets.length!==1)return null;
            const a=assets[0];
            if(a.state!=='uploaded'||!Number.isSafeInteger(a.size)||a.size<=0||
                a.size>(name==='SHA256SUMS'?16*1024:64*1024*1024)||a.browser_download_url!==prefix+name)return null;
        }
        return {id,notes:notes(r.body)};
    }
    async function page(index,signal){
        const res=await root.fetch(base+index,{signal,credentials:'omit',cache:'no-store',redirect:'error',referrerPolicy:'no-referrer'});
        if(!res.ok||Number(res.headers.get('content-length'))>limit)throw Error();
        // Limit the decoded stream too, including chunked and gzip responses.
        const reader=res.body.getReader(),utf8=new TextDecoder();
        let size=0,text='';
        while(true){
            const chunk=await reader.read();
            if(chunk.done)break;
            size+=chunk.value.byteLength;
            if(size>limit)throw Error();
            text+=utf8.decode(chunk.value,{stream:true});
        }
        const list=JSON.parse(text+utf8.decode());
        if(!Array.isArray(list)||list.length>24)throw Error();
        return list;
    }
    async function releases(signal){
        const past=new Map();
        for(let i=1;i<=3;i++){
            const list=await page(i,signal);
            for(const r of list){
                const release=entry(r);
                if(release)past.set(release.id,release);
            }
            if(past.size>=3||list.length<24)break;
        }
        if(!past.size)throw Error();
        return [...past.values()].sort((a,b)=>compare(b.id,a.id)).slice(0,3);
    }
    function create({read,write,native,ready,notify,changed}){
        const key='updates.'+version;
        const cached=read('updates.latest',null);
        let history=Array.isArray(cached)?cached.filter(r=>r&&valid(r.id)&&Array.isArray(r.notes)&&
            r.notes.length<=8&&r.notes.every(s=>typeof s==='string'&&s.length<=360)).slice(0,3):[];
        let enabled=read('updates.enabled',native)===true;
        let failed=false,manual=false,job=null,retry=0;
        const next=()=>history.length&&compare(history[0].id,version)>0?history[0].id:'';
        function announce(){
            if(next()&&ready()&&read('updates.announced','')!==next()){
                notify(next());write('updates.announced',next());
            }
        }
        function cancel(){
            if(job){job.abort();job=null;}
        }
        async function check(requested=false){
            if(job){if(requested)manual=true;return;}
            const controller=job=new AbortController();
            manual=requested;
            const timeout=setTimeout(()=>controller.abort(),12000);
            failed=false;changed();
            try{
                const items=await releases(controller.signal);
                if(job!==controller)return;
                if(controller.signal.aborted)throw Error();
                history=items;retry=0;
                write('updates.latest',history);write('updates.checked',{key,at:Date.now()});
                if(manual&&next())write('updates.announced',next());
                else if(enabled)announce();
            }catch(_){
                if(job!==controller)return;
                failed=true;retry=Date.now()+hour;
            }finally{
                clearTimeout(timeout);controller.abort();
                if(job===controller){job=null;changed();}
            }
        }
        function tick(){
            if(!enabled||job||!ready())return;
            const prev=read('updates.checked',null);
            const age=prev&&prev.key===key?Date.now()-prev.at:Infinity;
            if(!(age>=0&&age<24*hour)&&Date.now()>=retry)return check();
            announce();
        }
        return {check:()=>check(true),tick,cancel,
            toggle(){
                enabled=!enabled;write('updates.enabled',enabled);
                if(!enabled&&!manual)cancel();
                changed();
            },
            state:()=>({enabled,busy:!!job,failed,history,available:next()})};
    }
    root.VelaUpdates={version,create};
})(window);
