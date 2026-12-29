package tv.vela.launcher;

import android.content.*;
import android.content.pm.*;
import android.graphics.*;
import android.graphics.drawable.*;
import org.json.JSONArray;
import java.text.Collator;
import java.util.*;

/** Local shortcuts. Only the picker inventories apps; icons remain small regardless of list length. */
final class SidebarApps {
    static final String YOUTUBE="com.google.android.youtube.tv";
    private static final String[] DEFAULTS={"com.plexapp.android",YOUTUBE,"com.amazon.amazonvideo.livingroom","com.tv.tdtspain"};
    private SidebarApps() {}
    static SharedPreferences prefs(Context c){return VelaWorkspace.prefs(c,"sidebar_apps");}
    private static final java.util.regex.Pattern PACKAGE_NAME=
            java.util.regex.Pattern.compile("[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)+");
    static final class Selection {
        final String[] packages;
        final boolean[] available;
        Selection(String[] packages){
            this.packages=packages;
            this.available=new boolean[packages.length];
        }
    }
    static String savedDocument(Context c){
        try{return prefs(c).getString("slots",null);}
        catch(ClassCastException invalid){return null;}
    }
    static Selection resolve(Context c,String document){
        // Detection already checked each package. Retest only persisted pins,
        // whose apps may have been disabled or removed since the last launch.
        String[] saved=savedSlots(c,document);
        Selection pins=new Selection(saved==null?detected(c):saved);
        if(saved==null)Arrays.fill(pins.available,true);
        else for(int i=0;i<saved.length;i++)pins.available[i]=launchable(c,saved[i]);
        return pins;
    }
    static String[] slots(Context c){
        String[] saved=savedSlots(c,savedDocument(c));
        return saved==null?detected(c):saved;
    }
    private static String[] savedSlots(Context c,String saved){
        try {
            if(saved==null)return null;
            JSONArray data=new JSONArray(saved);
            String[] out=new String[data.length()];Set<String> seen=new HashSet<>();
            for(int i=0;i<out.length;i++){
                String pkg=data.optString(i,"");
                out[i]=PACKAGE_NAME.matcher(pkg).matches()&&!pkg.equals(c.getPackageName())&&seen.add(pkg)?pkg:"";
            }
            return out;
        }catch(Exception ignored){return null;}
    }
    static void assign(Context c,int slot,String pkg){
        String[] out=slots(c);validate(c,pkg);
        if(slot<0||slot>=out.length)throw new IllegalArgumentException("Invalid shortcut position");
        String previous=out[slot];
        // Selecting an existing shortcut swaps positions instead of creating duplicates.
        if(!pkg.isEmpty())for(int i=0;i<out.length;i++)if(i!=slot&&pkg.equals(out[i]))out[i]=previous;
        out[slot]=pkg;save(c,out);
    }
    static int add(Context c,String pkg){
        validate(c,pkg);if(pkg.isEmpty())throw new IllegalArgumentException("Cannot add an empty shortcut");
        String[] current=slots(c);for(int i=0;i<current.length;i++)if(pkg.equals(current[i]))return i;
        String[] out=Arrays.copyOf(current,current.length+1);out[current.length]=pkg;save(c,out);return current.length;
    }
    static void remove(Context c,int slot){
        List<String> out=new ArrayList<>(Arrays.asList(slots(c)));out.remove(slot);save(c,out.toArray(new String[0]));
    }
    /** Context actions use the captured selection, never a stale numeric position. */
    static boolean remove(Context c,String[] expected,String pkg){
        String[] current=slots(c);if(!Arrays.equals(current,expected))return false;
        int slot=Arrays.asList(current).indexOf(pkg);if(slot<0||pkg.isEmpty())return false;
        remove(c,slot);return true;
    }
    /** A draft may only reorder the unchanged selection, including hidden and unavailable entries. */
    static boolean reorder(Context c,String[] expected,String[] order){
        if(!Arrays.equals(slots(c),expected)||expected.length!=order.length)return false;
        String[] before=expected.clone(),after=order.clone();Arrays.sort(before);Arrays.sort(after);
        if(!Arrays.equals(before,after))return false;
        save(c,order);return true;
    }
    private static void validate(Context c,String pkg){
        if(pkg==null||(!pkg.isEmpty()&&(!PACKAGE_NAME.matcher(pkg).matches()||pkg.equals(c.getPackageName()))))throw new IllegalArgumentException("Invalid app");
    }
    private static void save(Context c,String[] slots){prefs(c).edit().putString("slots",new JSONArray(Arrays.asList(slots)).toString()).apply();}
    static void reset(Context c){detect(c);}
    static void detect(Context c){save(c,detected(c));}
    private static String[] detected(Context c){
        List<String> out=new ArrayList<>();
        for(String pkg:DEFAULTS)if(launchable(c,pkg))out.add(pkg);
        if(launchable(c,JellyfinClient.PACKAGE))out.add(JellyfinClient.PACKAGE);
        if(out.isEmpty()){
            // Prefer launchable TV apps. Skip the mobile catalogue entirely
            // when the TV group already fills the four automatic slots.
            Set<String> excluded=new HashSet<>(VelaLayout.hiddenApps(c));
            for(String category:new String[]{Intent.CATEGORY_LEANBACK_LAUNCHER,Intent.CATEGORY_LAUNCHER}){
                Map<String,Choice> group=new HashMap<>();
                collect(c,category,excluded,group);
                for(Choice choice:sorted(group)){
                    out.add(choice.pkg);
                    if(out.size()==4)return out.toArray(new String[0]);
                    excluded.add(choice.pkg);
                }
            }
        }
        return out.toArray(new String[0]);
    }
    static boolean launchable(Context c,String pkg){
        if(pkg.isEmpty()||pkg.equals(c.getPackageName()))return false;
        try{return HomeApps.launchIntent(c.getPackageManager(),pkg)!=null;}catch(RuntimeException ignored){return false;}
    }
    static String label(Context c,String pkg){return label(c,pkg,null);}
    private static String label(Context c,String pkg,ApplicationInfo known){
        if(pkg.isEmpty())return Ui.tr("Sem acesso","No shortcut","Sin acceso");
        if(pkg.equals(DEFAULTS[0]))return "Plex";
        if(pkg.equals(YOUTUBE))return "YouTube";
        if(pkg.equals(DEFAULTS[2]))return "Prime Video";
        if(pkg.equals(DEFAULTS[3]))return "TDT España";
        try{
            PackageManager pm=c.getPackageManager();
            return String.valueOf(pm.getApplicationLabel(known!=null?known:pm.getApplicationInfo(pkg,0)));
        }
        catch(PackageManager.NameNotFoundException ignored){return pkg;}
    }
    static final class Choice {
        final String pkg,label;
        Choice(String pkg,String label){this.pkg=pkg;this.label=label;}
    }
    static List<Choice> choices(Context c){
        Map<String,Choice> found=new HashMap<>();
        collect(c,Intent.CATEGORY_LEANBACK_LAUNCHER,Collections.emptySet(),found);
        collect(c,Intent.CATEGORY_LAUNCHER,Collections.emptySet(),found);
        return sorted(found);
    }
    private static void collect(Context c,String category,Set<String> excluded,Map<String,Choice> found){
        PackageManager pm=c.getPackageManager();
        for(ResolveInfo info:pm.queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(category),0)){
            // The MAIN query has already resolved this launcher entry. Reuse its
            // metadata instead of issuing up to four more binder calls per app.
            ActivityInfo entry=info.activityInfo;
            if(entry==null||!entry.enabled||!entry.exported)continue;
            String pkg=entry.packageName;
            if(!c.getPackageName().equals(pkg)&&!excluded.contains(pkg)&&!found.containsKey(pkg))
                found.put(pkg,new Choice(pkg,label(c,pkg,entry.applicationInfo)));
        }
    }
    private static List<Choice> sorted(Map<String,Choice> found){
        List<Choice> out=new ArrayList<>(found.values());Collator order=Collator.getInstance(Ui.locale());
        out.sort((a,b)->{int compare=order.compare(a.label,b.label);return compare==0?a.pkg.compareTo(b.pkg):compare;});
        return out;
    }
    static final class Pin {
        final String label;
        final Drawable icon;
        Pin(String label,Drawable icon){this.label=label;this.icon=icon;}
    }
    // Opening another app's resources to draw a tiny icon can map megabytes
    // of APK data into the Home process. Keep a bounded, disposable disk copy
    // of the raster and label, never a second in-memory drawable cache.
    static Pin pin(Context c,String pkg,boolean available,boolean changed,java.util.concurrent.Executor io){
        if(!available||pkg.isEmpty())return new Pin(label(c,pkg),null);
        for(int i=0;i<3;i++)if(pkg.equals(DEFAULTS[i]))return new Pin(label(c,pkg),icon(c,pkg));
        java.io.File file=null;
        String key=null;
        try{
            PackageInfo app=c.getPackageManager().getPackageInfo(pkg,0);
            android.content.res.Configuration config=c.getResources().getConfiguration();
            // The complete identity is checked inside the file. A slot collision
            // can only cost a miss. No package name is used as a path.
            key=pkg+"|"+app.lastUpdateTime+"|"+app.firstInstallTime+"|"+config.getLocales().toLanguageTags()
                +"|"+config.densityDpi+"|"+config.uiMode+"|"+android.os.Build.FINGERPRINT;
            file=new java.io.File(c.getCacheDir(),"rail-v1-"+(pkg.hashCode()&63));
            if(!changed&&file.length()>0&&file.length()<=24576){
                try(java.io.DataInputStream in=new java.io.DataInputStream(
                        new java.io.BufferedInputStream(new java.io.FileInputStream(file)))){
                    if(in.readUTF().equals(key)){
                        String title=in.readUTF();
                        Bitmap b=BitmapFactory.decodeStream(in);
                        if(b!=null&&b.getWidth()==64&&b.getHeight()==64)
                            return new Pin(title,new BitmapDrawable(c.getResources(),b));
                    }
                }
            }
        }catch(Exception ignored){ /* missing, corrupt or changed during lookup */ }
        Pin fresh=new Pin(label(c,pkg),icon(c,pkg));
        if(file!=null&&key!=null&&fresh.icon instanceof BitmapDrawable){
            final java.io.File target=file;
            final String version=key;
            final String title=fresh.label;
            final Bitmap image=((BitmapDrawable)fresh.icon).getBitmap();
            try{io.execute(()->savePin(target,version,title,image));}
            catch(java.util.concurrent.RejectedExecutionException busy){ /* optional cache */ }
        }
        return fresh;
    }
    private static void savePin(java.io.File file,String key,String title,Bitmap bitmap){
        java.io.File tmp=null;
        try{
            tmp=java.io.File.createTempFile("rail-",".tmp",file.getParentFile());
            try(java.io.DataOutputStream out=new java.io.DataOutputStream(
                    new java.io.BufferedOutputStream(new java.io.FileOutputStream(tmp)))){
                out.writeUTF(key);
                out.writeUTF(title);
                if(!bitmap.compress(Bitmap.CompressFormat.PNG,100,out))return;
            }
            if(tmp.length()<=24576&&tmp.renameTo(file))tmp=null;
        }catch(Exception ignored){ /* App icons must also work on full storage. */ }
        finally{if(tmp!=null)tmp.delete();}
    }
    static Drawable icon(Context c,String pkg){
        for(int i=0;i<3;i++)if(pkg.equals(DEFAULTS[i])){
            String file="brands/icon-"+(i==0?"plex":i==1?"youtube":"prime")+".png";
            try{
                BitmapFactory.Options options=new BitmapFactory.Options();options.inJustDecodeBounds=true;
                try(java.io.InputStream in=c.getAssets().open(file)){BitmapFactory.decodeStream(in,null,options);}
                int sample=1;while(Math.max(options.outWidth,options.outHeight)/sample>192)sample*=2;
                options.inJustDecodeBounds=false;options.inSampleSize=sample;
                Bitmap bitmap;try(java.io.InputStream in=c.getAssets().open(file)){bitmap=BitmapFactory.decodeStream(in,null,options);}
                if(bitmap!=null){
                    int largest=Math.max(bitmap.getWidth(),bitmap.getHeight());
                    if(largest>96){Bitmap smaller=Bitmap.createScaledBitmap(bitmap,Math.max(1,Math.round(bitmap.getWidth()*96f/largest)),Math.max(1,Math.round(bitmap.getHeight()*96f/largest)),true);if(smaller!=bitmap)bitmap.recycle();bitmap=smaller;}
                    return new BitmapDrawable(c.getResources(),bitmap);
                }
            }catch(java.io.IOException ignored){}
        }
        if(pkg.isEmpty())return null;
        try{
            Drawable original=c.getPackageManager().getApplicationIcon(pkg);
            Bitmap bitmap=Bitmap.createBitmap(64,64,Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(bitmap);
            int w=Math.max(1,original.getIntrinsicWidth()),h=Math.max(1,original.getIntrinsicHeight());
            float scale=64f/Math.max(w,h);int width=Math.round(w*scale),height=Math.round(h*scale);
            original.setBounds((64-width)/2,(64-height)/2,(64+width)/2,(64+height)/2);original.draw(canvas);
            return new BitmapDrawable(c.getResources(),bitmap);
        }catch(PackageManager.NameNotFoundException|RuntimeException ignored){return null;}
    }
}
