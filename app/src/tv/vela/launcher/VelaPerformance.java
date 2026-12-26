package tv.vela.launcher;

import android.app.Activity;
import android.content.Context;
import android.os.*;
import android.view.*;
import java.io.File;
import java.util.*;

/** Explicit, temporary measurements of this process. Never a background monitor. */
final class VelaPerformance {
    private static volatile long lastReady=-1,lastGuide=-1,pressureUntil;
    private static volatile boolean constrained;
    private static volatile long sampledAt=-1;

    // Sample on foreground entry only. No timer or background service.
    static void foreground(Context c){
        long now=SystemClock.elapsedRealtime();
        if(sampledAt>=0&&now-sampledAt<15000)return;
        android.app.ActivityManager am=c.getSystemService(android.app.ActivityManager.class);
        if(am==null)return;
        android.app.ActivityManager.MemoryInfo info=new android.app.ActivityManager.MemoryInfo();
        am.getMemoryInfo(info);
        constrained=am.isLowRamDevice()||am.getMemoryClass()<=96;
        if(info.lowMemory||info.availMem<info.threshold+48L*1024*1024)pressure();
        sampledAt=now;
    }
    static void pressure(){pressureUntil=SystemClock.elapsedRealtime()+120000;}
    static void trim(int level){
        if(level>=android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW&&
                level<android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN||
                level>=android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND)pressure();
    }
    private static android.content.SharedPreferences prefs(Context c){return VelaWorkspace.prefs(c,"visuals");}
    static boolean light(Context c){
        android.content.SharedPreferences p=prefs(c);
        if(p.contains("light"))return p.getBoolean("light",false);
        if(sampledAt<0)foreground(c);
        return constrained||SystemClock.elapsedRealtime()<pressureUntil;
    }
    static boolean limitMotion(Context c){
        return (constrained||SystemClock.elapsedRealtime()<pressureUntil)&&!prefs(c).contains("light");
    }
    static String quality(Context c){
        String current=light(c)?L10n.text("Light"):L10n.text("High");
        return prefs(c).contains("light")?current:L10n.text("Adaptive")+" · "+current;
    }
    static void cycle(Context c){
        android.content.SharedPreferences p=prefs(c);
        if(!p.contains("light"))p.edit().putBoolean("light",true).apply();
        else if(p.getBoolean("light",false))p.edit().putBoolean("light",false).apply();
        else p.edit().remove("light").apply();
    }
    static void guideReady(long start){lastGuide=Math.max(0,SystemClock.elapsedRealtime()-start);}
    static int stride(int repeats){return repeats<6?1:repeats<15?2:3;}

    static void firstFrame(View root,long created){ViewTreeObserver.OnDrawListener listener=new ViewTreeObserver.OnDrawListener(){boolean done;public void onDraw(){if(done)return;done=true;lastReady=Math.max(0,(SystemClock.elapsedRealtimeNanos()-created)/1_000_000);root.post(()->{if(root.getViewTreeObserver().isAlive())root.getViewTreeObserver().removeOnDrawListener(this);});}};root.getViewTreeObserver().addOnDrawListener(listener);}
    static final class Session implements AutoCloseable {
        private final Window window;private final HandlerThread thread=new HandlerThread("vela-frame-measurement",android.os.Process.THREAD_PRIORITY_BACKGROUND);private final Handler main=new Handler(Looper.getMainLooper());
        private long frames,slow,total,max;private boolean closed,listening;private long threshold;
        private final Runnable stop=this::close;private final Window.OnFrameMetricsAvailableListener listener=(w,f,dropped)->{long n=f.getMetric(FrameMetrics.TOTAL_DURATION);if(n<0||f.getMetric(FrameMetrics.FIRST_DRAW_FRAME)==1)return;synchronized(this){if(closed)return;frames++;total+=n;max=Math.max(max,n);if(n>threshold*1.5)slow++;}};
        Session(Activity a){window=a.getWindow();float hz=window.getDecorView().getDisplay()==null?60:window.getDecorView().getDisplay().getRefreshRate();threshold=(long)(1_000_000_000d/Math.max(24,hz));thread.start();try{window.addOnFrameMetricsAvailableListener(listener,new Handler(thread.getLooper()));listening=true;main.postDelayed(stop,30000);}catch(RuntimeException unavailable){close();}}
        synchronized String frames(){return frames==0?L10n.text("Navigate to collect frame timings"):String.format(Ui.locale(),L10n.text("%d frames · %.1f ms average · %.1f ms maximum · %d slow"),frames,total/(double)frames/1_000_000,max/1_000_000d,slow);}
        synchronized boolean active(){return !closed;}
        public synchronized void close(){if(closed)return;closed=true;main.removeCallbacks(stop);if(listening)window.removeOnFrameMetricsAvailableListener(listener);thread.quitSafely();}
    }
    static String sample(Context c,CancellationSignal cancel){cancel.throwIfCanceled();float pss=Debug.getPss()/1024f;Runtime runtime=Runtime.getRuntime();float heap=(runtime.totalMemory()-runtime.freeMemory())/1048576f,nativeHeap=Debug.getNativeHeapAllocatedSize()/1048576f;long size=0;int visited=0;ArrayDeque<File> pending=new ArrayDeque<>();pending.add(c.getCacheDir());while(!pending.isEmpty()&&visited++<5000){cancel.throwIfCanceled();File f=pending.removeFirst();if(f.isDirectory()){File[] children=f.listFiles();if(children!=null)for(File child:children)if(pending.size()<5000)pending.add(child);}else size+=Math.max(0,f.length());}return String.format(Ui.locale(),L10n.text("This process: %.1f MiB PSS\nJava heap: %.1f MiB · Native heap: %.1f MiB\nDisk cache: %.1f MiB"),pss,heap,nativeHeap,size/1048576f)+"\n"+L10n.text("Last home first draw")+": "+(lastReady<0?"—":lastReady+" ms")+"\n"+L10n.text("Guide load")+" · "+(lastGuide<0?"—":lastGuide+" ms")+"\n"+L10n.text("Image quality")+" · "+quality(c);}
}
