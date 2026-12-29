package tv.vela.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.ImageDecoder;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import java.io.*;
import java.security.MessageDigest;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.nio.file.AtomicMoveNotSupportedException;
import java.util.*;
import java.util.concurrent.*;

/** Coalesced, cancellable requests with bounded memory, disk and work queues. */
final class CinemaImages {
    // Shared with Home so a display-sized 16:9 backdrop never enters the poster LRU.
    static final int MIN_BACKDROP_WIDTH=640;
    interface Ready { void accept(Bitmap image); }
    private interface Download { void write(OutputStream out) throws Exception; }
    final class Request {
        private Ready ready;
        private Work owner;
        private Request(Ready ready) { this.ready=ready; }
        void cancel() {
            synchronized(pending) {
                ready=null;
                Work work=owner;owner=null;
                if(work==null)return;
                work.requests.remove(this);
                if(!work.requests.isEmpty())return;
                if(pending.get(work.key)==work)pending.remove(work.key);
                work.discardDelivery();
                if(work.future!=null){work.future.cancel(true);if(work.future instanceof Runnable)io.remove((Runnable)work.future);}
            }
        }
        boolean pending() { synchronized(pending) { return ready!=null; } }
    }
    private final LibraryClient plex;
    private final Context context;
    private final File folder;
    private final ThreadPoolExecutor io=Visuals.worker(2);
    private final Handler main=new Handler(Looper.getMainLooper());
    private final Map<String,Work> pending=new HashMap<>();
    private final LruCache<String,Bitmap> images;
    private int generation;
    private boolean closed;
    // Sample the cached file on the decoder worker. Hardware bitmaps cannot be
    // read on the UI thread. Only the brightness, never the thumbnail, survives.
    private float lastBrightness;
    float brightness(){return lastBrightness;}
    private static float brightness(File file){
        android.graphics.BitmapFactory.Options options=new android.graphics.BitmapFactory.Options();
        options.inSampleSize=64;
        options.inPreferredConfig=Bitmap.Config.RGB_565;
        Bitmap tiny=null;
        try{
            tiny=android.graphics.BitmapFactory.decodeFile(file.getPath(),options);
            if(tiny==null)return 0;
            int total=0;
            for(int y=1;y<=4;y++)for(int x=1;x<=4;x++){
                int color=tiny.getPixel(tiny.getWidth()*x/10,tiny.getHeight()*y/6);
                total+=3*android.graphics.Color.red(color)+6*android.graphics.Color.green(color)+android.graphics.Color.blue(color);
            }
            return total/40800f;
        }catch(RuntimeException invalid){return 0;}
        finally{if(tiny!=null)tiny.recycle();}
    }

    CinemaImages(Context c,PlexClient plex){this(c,new LibraryClient(c,plex));}
    CinemaImages(Context c,LibraryClient plex) {
        this.plex=plex;context=c.getApplicationContext();
        folder=new File(c.getCacheDir(),"plex-art");folder.mkdirs();
        images=new LruCache<String,Bitmap>(Visuals.cacheKb(c)) {
            @Override protected int sizeOf(String key,Bitmap b) { return Math.max(1,(b.getAllocationByteCount()+1023)/1024); }
        };
    }
    Request load(String path,int width,int height,Ready ready) {
        if(path==null||path.isEmpty())return new Request(null);
        return enqueue(plex.imageIdentity(path)+path+":"+width+"x"+height,
            width,height,out->plex.writeImage(path,width,height,false,out),ready);
    }
    Request loadLogo(String path,Ready ready) {
        if(path==null||path.isEmpty())return new Request(null);
        // The largest title box is 650 units wide. The queue also uses a taller
        // 286-unit box, so shrinking both dimensions in lockstep blurs tall logos.
        int pixels=context.getResources().getDisplayMetrics().widthPixels;
        int width=CinemaHomeView.cardWidth(650,pixels);
        int height=Math.min(182,CinemaHomeView.cardWidth(286,pixels));
        return enqueue(plex.imageIdentity(path)+path+":logo:"+width+"x"+height,width,height,
            out->plex.writeImage(path,width,height,true,out),ready);
    }
    Request loadAvatar(Ready ready) {
        String key=plex.profileKey();if(key.isEmpty())return new Request(null);
        return enqueue("library-avatar:"+key,96,96,out->out.write(plex.avatar()),ready);
    }
    Request loadTv(String path,Ready ready) {
        return loadTv(path,352,198,ready);
    }
    Request loadTv(String path,int width,int height,Ready ready) {
        if(path==null||path.isEmpty())return new Request(null);
        return enqueue("tv:"+path+":"+width+"x"+height,width,height,out->{
            android.net.Uri uri=android.net.Uri.parse(path);
            InputStream input;java.net.HttpURLConnection connection=null;
            try {
                if("content".equals(uri.getScheme()))input=context.getContentResolver().openInputStream(uri);
                else {
                    String host=uri.getHost();
                    if(!"https".equals(uri.getScheme())||host==null||uri.getUserInfo()!=null||
                        (uri.getPort()!=-1&&uri.getPort()!=443))
                        throw new IOException("Origen de imagen no admitido.");
                    connection=(java.net.HttpURLConnection)new java.net.URL(path).openConnection();
                    connection.setConnectTimeout(8000);connection.setReadTimeout(8000);connection.setInstanceFollowRedirects(false);
                    input=connection.getInputStream();
                }
                try(InputStream in=input) {
                    if(in==null)throw new IOException("Imagen no disponible.");
                    BoundedResponse.copy(in,out,4*1024*1024,0,"Imagen demasiado grande.");
                }
            } finally { if(connection!=null)connection.disconnect(); }
        },ready);
    }
    private Request enqueue(String key,int width,int height,Download download,Ready ready) {
        Request ticket=new Request(ready);
        synchronized(pending) {
            if(closed)return new Request(null);
            Bitmap cached=images.get(key);
            if(cached!=null){ready.accept(cached);ticket.ready=null;return ticket;}
            Work work=pending.get(key);
            if(work!=null){ticket.owner=work;work.requests.add(ticket);return ticket;}
            work=new Work(key,width,height,download,generation);ticket.owner=work;work.requests.add(ticket);pending.put(key,work);
            try { work.future=io.submit(work); }
            catch(RejectedExecutionException ignored){pending.remove(key);ticket.ready=null;ticket.owner=null;work.requests.clear();}
        }
        return ticket;
    }
    private final class Work implements Runnable {
        final String key;final int width,height,epoch;final Download download;
        final List<Request> requests=new ArrayList<>();Future<?> future;
        Work(String key,int w,int h,Download download,int epoch){this.key=key;width=w;height=h;this.download=download;this.epoch=epoch;}
        // The worker owns an image until it posts. Only the last cancellation
        // may reclaim a queued image, never a bitmap already handed to a view.
        private Bitmap unpublished;
        private Runnable delivery;
        private void discardDelivery(){
            if(delivery==null)return;
            main.removeCallbacks(delivery);
            delivery=null;
            unpublished.recycle();
            unpublished=null;
        }
        private void publish(boolean backdrop,float light){
            synchronized(pending){
                Bitmap bitmap=unpublished;
                if(bitmap==null)return;
                unpublished=null;
                delivery=null;
                if(!wanted()){bitmap.recycle();return;}
                // Home already holds the visible backdrop. Keep past backdrops on disk
                // so a few swipes cannot evict the entire poster strip.
                if(backdrop)lastBrightness=light;
                else if(bitmap.getAllocationByteCount()/1024<=images.maxSize()/2)images.put(key,bitmap);
                // Detach before callbacks: a callback may clear/reload the same uncached image.
                pending.remove(key);
                for(Request r:requests)r.owner=null;
                try{
                    for(Request r:requests){
                        Ready callback=r.ready;r.ready=null;
                        if(callback!=null&&!closed&&epoch==generation)callback.accept(bitmap);
                    }
                }finally{requests.clear();}
            }
        }
        private boolean wanted() {
            synchronized(pending) {
                if(closed||epoch!=generation||pending.get(key)!=this||Thread.currentThread().isInterrupted())return false;
                for(Request r:requests)if(r.ready!=null)return true;
                return false;
            }
        }
        @Override public void run() {
            boolean delivering=false;
            Bitmap decoded=null;
            File temporary=null;
            try {
                if(!wanted())return;
                byte[] hash=MessageDigest.getInstance("SHA-256").digest(key.getBytes("UTF-8"));
                char[] hex="0123456789abcdef".toCharArray(),name=new char[hash.length*2];
                for(int i=0;i<hash.length;i++){name[i*2]=hex[(hash[i]&255)>>>4];name[i*2+1]=hex[hash[i]&15];}
                File file=new File(folder,new String(name)+".img");
                if(file.exists()&&System.currentTimeMillis()-file.lastModified()<=86400_000L) {
                    try{decoded=decode(file,width,height);}catch(IOException|IllegalArgumentException badCache){file.delete();}
                }
                if(decoded==null) {
                    if(!wanted())return;
                    temporary=File.createTempFile(new String(name)+"-",".part",folder);
                    try(FileOutputStream out=new FileOutputStream(temporary)){download.write(out);}
                    if(!wanted())return;
                    // Validate before replacing a cache entry; independent loaders never share a temporary file.
                    decoded=decode(temporary,width,height);
                    if(!wanted())return;
                    try{Files.move(temporary.toPath(),file.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}
                    catch(AtomicMoveNotSupportedException unsupported){Files.move(temporary.toPath(),file.toPath(),StandardCopyOption.REPLACE_EXISTING);}
                    prune();
                }
                if(!wanted())return;
                boolean backdrop=width>=MIN_BACKDROP_WIDTH&&height>=MIN_BACKDROP_WIDTH*9/16;
                float light=backdrop?brightness(file):0;
                synchronized(pending){
                    if(!wanted())return;
                    Runnable task=()->publish(backdrop,light);
                    delivering=main.post(task);
                    if(delivering){delivery=task;unpublished=decoded;}
                }
            } catch(Exception ignored) { /* A missing image never blocks navigation. */ }
            finally {
                if(temporary!=null)temporary.delete();
                if(!delivering){if(decoded!=null)decoded.recycle();synchronized(pending){for(Request r:requests){r.ready=null;r.owner=null;}requests.clear();if(pending.get(key)==this)pending.remove(key);}}
            }
        }
    }
    private static Bitmap decode(File file,int width,int height)throws IOException {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(file),(decoder,info,source)->{
            int w=info.getSize().getWidth(),h=info.getSize().getHeight();
            if(w<=0||h<=0||w>16384||h>16384)throw new IllegalArgumentException("Image bounds");
            // Fit without stretching or cropping, including transparent logos and landscape episode art.
            float scale=Math.min(1f,Math.min(Math.max(1,width)/(float)w,Math.max(1,height)/(float)h));
            decoder.setTargetSize(Math.max(1,Math.round(w*scale)),Math.max(1,Math.round(h*scale)));
            decoder.setAllocator(ImageDecoder.ALLOCATOR_HARDWARE);
        });
    }
    private synchronized void prune() {
        File[] files=folder.listFiles((dir,name)->name.endsWith(".img"));
        ArtworkDiskBudget.trim(files,48,24*1024*1024);
    }
    void trim(){images.evictAll();images.resize(Visuals.cacheKb(context));}
    static void purgeDisk(Context c){
        File folder=new File(c.getCacheDir(),"plex-art");File[] files=folder.listFiles();if(files==null)return;
        for(File file:files)if(file.isFile()&&(file.getName().endsWith(".img")||file.getName().endsWith(".part")))file.delete();
    }
    void clear() {
        synchronized(pending) {
            generation++;
            for(Work work:pending.values()){for(Request r:work.requests){r.ready=null;r.owner=null;}work.requests.clear();work.discardDelivery();if(work.future!=null)work.future.cancel(true);}
            pending.clear();io.getQueue().clear();images.evictAll();images.resize(Visuals.cacheKb(context));
        }
    }
    void close(){synchronized(pending){closed=true;clear();io.shutdownNow();}}
}
