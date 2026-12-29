package tv.vela.launcher;

import android.content.Context;
import android.graphics.*;
import android.net.Uri;
import android.os.*;
import android.util.LruCache;
import android.view.*;
import android.widget.ImageView;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.*;

/** Visible EPG images only: one disposable worker, 512 KiB cache, bounded decode and cancellation. */
final class VelaProgrammeArt implements AutoCloseable {
    private final Context context;private final View root;private final Handler main=new Handler(Looper.getMainLooper());
    private final ThreadPoolExecutor worker=new ThreadPoolExecutor(0,1,3,TimeUnit.SECONDS,new ArrayBlockingQueue<>(8),r->{Thread t=new Thread(r,"vela-programme-art");t.setPriority(Thread.MIN_PRIORITY);return t;});
    private final LruCache<String,Bitmap> cache=new LruCache<String,Bitmap>(512*1024){protected int sizeOf(String k,Bitmap b){return b.getAllocationByteCount();}};
    private final Map<ImageView,Binding> bindings=new WeakHashMap<>();private final Rect visible=new Rect();private boolean closed,scheduled;
    private final Runnable update=()->{scheduled=false;check();};
    private final ViewTreeObserver.OnScrollChangedListener scroll=this::schedule;private final ViewTreeObserver.OnGlobalLayoutListener layout=this::schedule;
    private static final class Binding {final String url,key;final int width,height;boolean attempted,mayRetry;final int frameHeight;Runnable retry;Bitmap shown;Future<?> task;final CancellationSignal signal=new CancellationSignal();Binding(String u,int w,int h,boolean retryOnce,int frame){frameHeight=frame;mayRetry=retryOnce;url=u;width=w;height=h;key=u+"|"+w+"x"+h+"@"+frame;}}
    VelaProgrammeArt(Context c,View root){context=c.getApplicationContext();this.root=root;
        // A fixed hero has its own visibility and size callbacks. Do not visit its binding
        // on every unrelated layout pass, list scroll or clock change in the launcher.
        if(!(root instanceof VelaGuideBackdrop)){
            root.getViewTreeObserver().addOnScrollChangedListener(scroll);
            root.getViewTreeObserver().addOnGlobalLayoutListener(layout);
        }
    }
    static String url(String value){if(value==null||value.length()>2048)return "";try{URI u=new URI(value);if(u.getRawUserInfo()!=null||u.getFragment()!=null)return "";if(("https".equalsIgnoreCase(u.getScheme())||"http".equalsIgnoreCase(u.getScheme()))&&u.getHost()!=null)return value;if("content".equals(u.getScheme())&&"android.media.tv".equals(u.getAuthority()))return value;}catch(Exception ignored){}return "";}
    void bind(ImageView view,String url){bind(view,url,640,360);}
    void bind(ImageView view,String url,int width,int height){
        bindSized(view,url,Math.max(32,Math.min(640,width)),Math.max(32,Math.min(360,height)),false,0);
    }
    void bindBackdrop(ImageView view,String url){
        android.app.ActivityManager manager=context.getSystemService(android.app.ActivityManager.class);
        boolean small=VelaPerformance.light(context)||manager!=null&&manager.isLowRamDevice();
        // Full and Lite draw the still in the top portion of a 1920 x 1080 stage.
        android.util.DisplayMetrics dm=view.getResources().getDisplayMetrics();
        float stageScale=Math.min(dm.widthPixels/1920f,dm.heightPixels/1080f);
        // Expanding the illustrated area must not grow the decoded bitmap. Keep
        // the smaller of the original guide budgets in 1920 × 1080 coordinates.
        int frame=Math.min(454,view.getHeight());
        int target=(int)Math.ceil(frame*stageScale*VelaGuideBackdrop.PHOTO_HEIGHT);
        bindSized(view,url,small?960:1280,small?540:720,true,target);
    }
    private void bindSized(ImageView view,String url,int w,int h,boolean retryOnce,int frame){
        String safe=url(url);
        Binding old=bindings.get(view);
        if(!closed&&old!=null&&old.url.equals(safe)&&old.width==w&&old.height==h&&old.frameHeight==frame){schedule();return;}
        bindings.remove(view);if(old!=null)cancel(old);
        // Recycled programme cards must never keep artwork belonging to the previous programme.
        view.setImageDrawable(null);
        if(closed||safe.isEmpty())return;
        bindings.put(view,new Binding(safe,w,h,retryOnce,frame));schedule();
    }
    private void cancel(Binding binding){if(binding.retry!=null)main.removeCallbacks(binding.retry);binding.signal.cancel();if(binding.task!=null){binding.task.cancel(true);if(binding.task instanceof Runnable)worker.remove((Runnable)binding.task);}}
    private void schedule(){if(!closed&&!scheduled){scheduled=true;main.post(update);}}
    private void check(){
        if(closed)return;
        for(Map.Entry<ImageView,Binding> e:new ArrayList<>(bindings.entrySet())){
            ImageView v=e.getKey();Binding b=e.getValue();
            if(v==null||!v.isAttachedToWindow()||!v.isShown()||!v.getGlobalVisibleRect(visible)){
                if(v!=null&&(b.shown!=null||b.task!=null&&!b.task.isDone())){cancel(b);v.setImageDrawable(null);bindings.put(v,new Binding(b.url,b.width,b.height,b.mayRetry,b.frameHeight));}
                continue;
            }
            Bitmap hit=cache.get(b.key);if(hit!=null){if(b.shown!=hit){b.shown=hit;v.setImageBitmap(hit);}continue;}
            // A full page can have six logos plus six photos. Completion schedules the next pass.
            if(b.attempted||worker.getQueue().remainingCapacity()==0)continue;
            b.attempted=true;
            try{b.task=worker.submit(()->{
                Bitmap image=null;
                boolean networkFailure=false;
                try{image=load(b.url,b.signal,b.width,b.height,b.frameHeight);}
                catch(FileNotFoundException unavailable){/* The source has no picture here. */}
                catch(IOException interrupted){networkFailure=true;}
                catch(RuntimeException unavailable){/* The source or decode was cancelled. */}
                Bitmap result=image;
                boolean retry=networkFailure;
                main.post(()->{
                    if(closed||b.signal.isCanceled()||bindings.get(v)!=b){if(result!=null)result.recycle();return;}
                    if(result!=null){if(result.getAllocationByteCount()<=(b.frameHeight>0?cache.maxSize()/2:cache.maxSize()))cache.put(b.key,result);b.shown=result;v.setImageBitmap(result);}
                    else if(retry&&b.mayRetry){
                        b.mayRetry=false;
                        b.retry=()->{
                            if(!closed&&bindings.get(v)==b&&!b.signal.isCanceled()){
                                b.attempted=false;
                                schedule();
                            }
                        };
                        main.postDelayed(b.retry,1200);
                    }else if(v instanceof VelaGuideBackdrop){
                        ((VelaGuideBackdrop)v).unavailable();
                    }
                    schedule();
                });
            });}catch(RejectedExecutionException busy){b.attempted=false;}
        }
    }
    private static final int MAX_ENCODED=2*1024*1024;
    private Bitmap load(String value,CancellationSignal signal,int width,int height,int frame)throws IOException{
        String target=value;
        for(int redirects=0;redirects<4;redirects++){
            signal.throwIfCanceled();
            if(target.startsWith("content:")){
                try(InputStream in=context.getContentResolver().openInputStream(Uri.parse(target))){
                    return readBitmap(context,in,-1,signal,width,height,frame);
                }
            }
            HttpURLConnection c=(HttpURLConnection)new URL(target).openConnection();
            c.setConnectTimeout(5000);c.setReadTimeout(6000);c.setInstanceFollowRedirects(false);
            c.setRequestProperty("User-Agent","Vela-Programme-Art");signal.setOnCancelListener(c::disconnect);
            try{
                int code=c.getResponseCode();
                if(code>=300&&code<400){
                    String next=url(new URL(new URL(target),c.getHeaderField("Location")).toString());
                    if(next.isEmpty()||target.startsWith("https:")&&!next.startsWith("https:"))throw new IOException("Invalid image redirect");
                    target=next;continue;
                }
                if(code==408||code==429||code>=500)throw new IOException("Image temporarily unavailable");
                long length=c.getContentLengthLong();
                if(code!=200||length>MAX_ENCODED)throw new FileNotFoundException("Image unavailable");
                try(InputStream in=c.getInputStream()){return readBitmap(context,in,length,signal,width,height,frame);}
            }finally{signal.setOnCancelListener(null);c.disconnect();}
        }
        throw new IOException("Image redirects");
    }
    private static final int MEMORY_LIMIT=64*1024;
    private static void checkReading(CancellationSignal signal)throws InterruptedIOException{
        signal.throwIfCanceled();
        if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();
    }
    static Bitmap readBitmap(Context context,InputStream in,long expected,CancellationSignal signal,int width,int height)throws IOException{
        return readBitmap(context,in,expected,signal,width,height,0);
    }
    static Bitmap readBitmap(Context context,InputStream in,long expected,CancellationSignal signal,int width,int height,int frame)throws IOException{
        if(in==null||expected>MAX_ENCODED)throw new IOException("Image unavailable");
        checkReading(signal);
        // Keep ordinary thumbnails in memory. An absent or inaccurate Content-Length
        // must never force a growing sequence of full-response copies.
        int initial=expected>0?Math.min((int)expected,MEMORY_LIMIT):8192;
        byte[] buffer=new byte[Math.max(8192,initial)];
        int length=0;
        while(true){
            checkReading(signal);
            if(length==buffer.length){
                if(length==MEMORY_LIMIT)break;
                int extra=in.read();
                if(extra<0)return decode(buffer,length,null,signal,width,height,frame);
                buffer=Arrays.copyOf(buffer,MEMORY_LIMIT);
                buffer[length++]=(byte)extra;
            }
            int n=in.read(buffer,length,Math.min(16384,buffer.length-length));
            if(n<0)break;
            if(n==0)throw new IOException("Image stream stalled");
            length+=n;
        }
        checkReading(signal);
        int next=length==buffer.length?in.read():-1;
        if(next<0)return decode(buffer,length,null,signal,width,height,frame);
        File temp=File.createTempFile("programme-", ".part",context.getCacheDir());
        try(RandomAccessFile spool=new RandomAccessFile(temp,"rw")){
            // Android keeps the open descriptor usable after unlink, even on cancellation.
            if(temp.delete())temp=null;
            spool.write(buffer,0,length);
            spool.write(next);
            length++;
            while(true){
                checkReading(signal);
                int n=in.read(buffer,0,Math.min(buffer.length,MAX_ENCODED-length+1));
                if(n<0)break;
                if(n==0)throw new IOException("Image stream stalled");
                if(length+n>MAX_ENCODED)throw new IOException("Image limit");
                spool.write(buffer,0,n);
                length+=n;
            }
            return decode(null,length,spool,signal,width,height,frame);
        }finally{if(temp!=null)temp.delete();}
    }
    private static Bitmap decode(byte[] data,int length,RandomAccessFile spool,CancellationSignal signal,int width,int height,int frame)throws IOException{
        checkReading(signal);
        BitmapFactory.Options o=new BitmapFactory.Options();
        o.inJustDecodeBounds=true;
        if(spool==null)BitmapFactory.decodeByteArray(data,0,length,o);
        else{spool.seek(0);BitmapFactory.decodeFileDescriptor(spool.getFD(),null,o);}
        if(o.outWidth<=0||o.outHeight<=0||o.outWidth>16384||o.outHeight>16384)return null;
        o.inSampleSize=1;
        while(o.outWidth/o.inSampleSize>width||o.outHeight/o.inSampleSize>height)o.inSampleSize*=2;
        checkReading(signal);
        // Downsample whole powers first, then let the decoder finish the
        // remaining scale. Never enlarge a small still or change its aspect.
        if(frame>0){
            while(o.outHeight/(2*o.inSampleSize)>=frame)o.inSampleSize*=2;
            int sampled=o.outHeight/o.inSampleSize;
            if(sampled>frame+frame/8){
                o.inScaled=true;
                o.inDensity=sampled;
                o.inTargetDensity=frame;
            }
        }
        o.inJustDecodeBounds=false;o.inPreferredConfig=Bitmap.Config.RGB_565;
        if(spool==null)return BitmapFactory.decodeByteArray(data,0,length,o);
        spool.seek(0);
        return BitmapFactory.decodeFileDescriptor(spool.getFD(),null,o);
    }
    void trimMemory(){cache.evictAll();}
    void clear(){for(Binding b:bindings.values())cancel(b);for(ImageView v:bindings.keySet())if(v!=null)v.setImageDrawable(null);bindings.clear();scheduled=false;main.removeCallbacks(update);worker.purge();}
    public void close(){if(closed)return;closed=true;clear();worker.shutdownNow();cache.evictAll();if(!(root instanceof VelaGuideBackdrop)&&root.getViewTreeObserver().isAlive()){root.getViewTreeObserver().removeOnScrollChangedListener(scroll);root.getViewTreeObserver().removeOnGlobalLayoutListener(layout);}}
}
