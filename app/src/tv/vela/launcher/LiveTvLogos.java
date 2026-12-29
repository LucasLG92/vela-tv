package tv.vela.launcher;

import android.content.Context;
import android.graphics.*;
import android.os.*;
import android.util.LruCache;
import android.widget.ImageView;
import java.io.*;
import java.net.HttpURLConnection;
import java.util.*;
import java.util.concurrent.*;

/** At most one page of decoded logos; no threads or images retained while hidden. */
final class LiveTvLogos {
    /** One layer: transparent logos replace the initials instead of revealing letters underneath. */
    static final class LogoView extends ImageView {
        private final Paint initials=new Paint(Paint.ANTI_ALIAS_FLAG);private String label;
        private boolean plated,lightPlate,film;
        void label(String name){label=name.substring(0,Math.min(2,name.length())).toUpperCase(Ui.locale());invalidate();}
        void onFilm(){film=true;plated();}
        void plated(){plated=true;skinPlate();}
        private void skinPlate(){
            if(!plated)return;
            if(film&&!lightPlate){setBackground(null);setPadding(0,0,0,0);return;}
            int w=getWidth(),h=getHeight(),side=Math.min(w,h),pad=Math.max(6,Math.round(side*.12f));
            int dx=0,dy=0;
            android.graphics.drawable.Drawable mark=getDrawable();
            // Fit the light backing to the actual FIT_CENTER mark, including wide and square logos.
            if(film&&side>2*pad&&mark!=null&&mark.getIntrinsicWidth()>0&&mark.getIntrinsicHeight()>0){
                int mw=mark.getIntrinsicWidth(),mh=mark.getIntrinsicHeight();
                float scale=Math.min((w-2*pad)/(float)mw,(h-2*pad)/(float)mh);
                dx=Math.max(0,Math.round((w-2*pad-mw*scale)/2));
                dy=Math.max(0,Math.round((h-2*pad-mh*scale)/2));
            }
            int radius=Math.max(12,Math.round(Math.min(w-2*dx,h-2*dy)*.22f));
            android.graphics.drawable.Drawable plate=VelaTheme.shape(lightPlate?0xFFF0F1F6:VelaTheme.CARD,radius);
            setBackground(dx==0&&dy==0?plate:new android.graphics.drawable.InsetDrawable(plate,dx,dy,dx,dy));
            setPadding(pad,pad,pad,pad);
        }
        @Override protected void onSizeChanged(int w,int h,int oldw,int oldh){super.onSizeChanged(w,h,oldw,oldh);skinPlate();}
        private Runnable onArtwork;
        void onArtwork(Runnable callback){onArtwork=callback;}
        @Override public void setImageDrawable(android.graphics.drawable.Drawable drawable){
            super.setImageDrawable(drawable);
            if(drawable==null&&lightPlate){lightPlate=false;skinPlate();}
        }
        @Override public void setImageBitmap(Bitmap bitmap){
            super.setImageBitmap(bitmap);
            if(plated){lightPlate=VelaPlayerUi.needsContrast(bitmap);skinPlate();}
            if(onArtwork!=null&&bitmap!=null)onArtwork.run();
        }
        LogoView(Context c,String name){super(c);label=name.substring(0,Math.min(2,name.length())).toUpperCase(Ui.locale());initials.setColor(VelaTheme.SECONDARY);initials.setTextSize(33);initials.setTypeface(Ui.semibold);initials.setTextAlign(Paint.Align.CENTER);}
        @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);if(getDrawable()==null){initials.setTextSize(Math.max(18,Math.min(getWidth(),getHeight())*.32f));canvas.drawText(label,getWidth()/2f,getHeight()/2f-(initials.ascent()+initials.descent())/2f,initials);}}
    }
    private final Context context;private final Handler main=new Handler(Looper.getMainLooper());
    private final ThreadPoolExecutor io=Visuals.worker(2);private final Map<String,Future<?>> jobs=new HashMap<>();
    private final Map<ImageView,String> bindings=new WeakHashMap<>();
    private final LruCache<String,Bitmap> cache=new LruCache<String,Bitmap>(768){@Override protected int sizeOf(String key,Bitmap b){return Math.max(1,b.getAllocationByteCount()/1024);}};
    private int epoch;private boolean closed;
    LiveTvLogos(Context c){context=c.getApplicationContext();}
    void load(String url,ImageView view){load(url,view,false,false,null);}
    void load(LiveTvData.Channel channel,ImageView view){if(view instanceof LogoView)((LogoView)view).label(channel.antenna()&&!channel.number.isEmpty()?channel.number:TvChannelNames.display(channel.name));load(channel.logo,view,true,channel.antenna(),channel);}
    private static Bitmap displayed(ImageView view){
        android.graphics.drawable.Drawable shown=view.getDrawable();
        if(!(shown instanceof android.graphics.drawable.BitmapDrawable))return null;
        Bitmap image=((android.graphics.drawable.BitmapDrawable)shown).getBitmap();
        return image==null||image.isRecycled()?null:image;
    }
    private void load(String url,ImageView view,boolean privateLogo,boolean local,LiveTvData.Channel channel){
        if(closed)return;
        String mapping=channel==null?"":VelaGuideFix.alias(context,channel.name);
        String key=channel==null?url:channel.id+":"+url+":"+mapping;
        boolean same=key.equals(bindings.put(view,key));
        if(!same)view.setImageDrawable(null);
        Bitmap current=same?displayed(view):null;
        Bitmap ready=cache.get(key);
        if(ready!=null){
            if(current!=ready)view.setImageBitmap(ready);
            return;
        }
        // A trim drops the cache, but the header and rows can still display the
        // same bitmap. Share it without repopulating the LRU or retaining views.
        if(current!=null||jobs.containsKey(key))return;
        for(Map.Entry<ImageView,String> entry:bindings.entrySet()){
            ImageView other=entry.getKey();
            if(other==null||other==view||!key.equals(entry.getValue()))continue;
            Bitmap visible=displayed(other);
            if(visible!=null){view.setImageBitmap(visible);return;}
        }
        final int generation=epoch;
        try{
            jobs.put(key,io.submit(()->{
                Bitmap decoded=null;
                try{
                    if(channel!=null&&!mapping.isEmpty())decoded=image(new XmlTvGuide(context).logo(channel,mapping),true,false);
                    if(decoded==null&&!Thread.currentThread().isInterrupted())decoded=image(url,privateLogo,local);
                    if(decoded==null&&channel!=null&&mapping.isEmpty()&&!Thread.currentThread().isInterrupted()){
                        String fallback=new XmlTvGuide(context).logo(channel,mapping);
                        if(!fallback.equals(url))decoded=image(fallback,true,false);
                    }
                }catch(Exception unavailable){/* Keep the channel initials. */}
                Bitmap bitmap=decoded;
                main.post(()->{
                    if(closed||generation!=epoch){if(bitmap!=null)bitmap.recycle();return;}
                    jobs.remove(key);
                    if(bitmap==null)return;
                    cache.put(key,bitmap);
                    for(Map.Entry<ImageView,String> entry:bindings.entrySet()){
                        ImageView target=entry.getKey();
                        if(target!=null&&key.equals(entry.getValue()))target.setImageBitmap(bitmap);
                    }
                });
            }));
        }catch(RejectedExecutionException ignored){}
    }
    private Bitmap image(String url,boolean privateLogo,boolean local){
        if(url.isEmpty()||Thread.currentThread().isInterrupted()||!(local?AntennaClient.localLogo(url):LiveTvData.https(url)||privateLogo&&url.startsWith("http://")))return null;
        File file=LiveTvData.cached(context,"logo-"+LiveTvData.hash(url)+".img");
        boolean fresh=LiveTvData.fresh(file,7*86400_000L);
        if(fresh){
            Bitmap cached=decode(file);
            if(cached!=null)return cached;
        }
        File pending=null;
        try{
            pending=File.createTempFile("fetch-",".part",file.getParentFile());
            if(local){
                try(InputStream in=context.getContentResolver().openInputStream(android.net.Uri.parse(url));OutputStream out=new FileOutputStream(pending)){
                    if(in==null)throw new IOException("Logo unavailable");
                    LiveTvData.copy(in,out,512*1024);
                }
            }else if(privateLogo)XtreamClient.logo(url,pending);
            else LiveTvData.download(url,pending,512*1024);
            Bitmap candidate=decode(pending);
            if(candidate!=null){
                if(pending.renameTo(file))prune(context);
                return candidate;
            }
        }catch(Exception unavailable){
            // A stale logo remains usable while its provider is unavailable.
        }finally{if(pending!=null)pending.delete();}
        return !fresh&&file.isFile()&&!Thread.currentThread().isInterrupted()?decode(file):null;
    }
    private static Bitmap decode(File file){
        BitmapFactory.Options options=new BitmapFactory.Options();
        options.inJustDecodeBounds=true;BitmapFactory.decodeFile(file.getPath(),options);
        if(options.outWidth<=0||options.outHeight<=0||options.outWidth>8192||options.outHeight>8192)return null;
        options.inSampleSize=1;
        while(Math.max(options.outWidth,options.outHeight)/options.inSampleSize>256)options.inSampleSize*=2;
        options.inJustDecodeBounds=false;
        Bitmap decoded=BitmapFactory.decodeFile(file.getPath(),options);
        if(decoded==null)return null;
        float scale=Math.min(1,128f/Math.max(decoded.getWidth(),decoded.getHeight()));
        if(scale==1)return decoded;
        Bitmap resized=Bitmap.createScaledBitmap(decoded,Math.max(1,Math.round(decoded.getWidth()*scale)),Math.max(1,Math.round(decoded.getHeight()*scale)),true);
        if(resized!=decoded)decoded.recycle();
        return resized;
    }
    void drawer(boolean open){cache.resize(open?768:96);}
    void trim(){cache.evictAll();}
    void page(){epoch++;for(Future<?> job:jobs.values())job.cancel(true);jobs.clear();bindings.clear();io.purge();}
    void close(){closed=true;page();io.shutdownNow();main.removeCallbacksAndMessages(null);cache.evictAll();}
    static synchronized void prune(Context c){
        File folder=LiveTvData.cached(c,"epg.json").getParentFile();
        File[] parts=folder.listFiles((dir,name)->name.startsWith("fetch-")&&name.endsWith(".part"));
        long cutoff=System.currentTimeMillis()-3600_000;
        if(parts!=null)for(File part:parts)if(part.lastModified()<cutoff)part.delete();
        File[] logos=folder.listFiles((dir,name)->name.startsWith("logo-")&&name.endsWith(".img"));
        ArtworkDiskBudget.trim(logos,64,4*1024*1024);
    }
}
