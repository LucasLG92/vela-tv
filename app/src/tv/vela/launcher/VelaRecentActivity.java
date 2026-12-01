package tv.vela.launcher;

import android.content.*;
import android.content.pm.*;
import android.view.*;
import android.widget.*;
import org.json.*;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** Profile-local shortcuts. Only package names enter app history. */
final class VelaRecentActivity {
    static final int MAX_APPS = 12;
    private static final Pattern PACKAGE = Pattern.compile("[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)+");

    static SharedPreferences prefs(Context c){return VelaWorkspace.prefs(c,"vela-last-activity");}
    static JSONObject read(Context c){return read(c,prefs(c));}

    private static JSONObject read(Context c,SharedPreferences prefs) {
        try {
            JSONObject item = new JSONObject(prefs.getString("item","{}"));
            if (VelaWorkspace.active(c).equals(item.optString("profile"))) return item;
        } catch (JSONException | ClassCastException ignored) {}
        return new JSONObject();
    }

    private static boolean externalPackage(Context c,String pkg) {
        return pkg != null && pkg.length() <= 255 && !pkg.equals(c.getPackageName()) && PACKAGE.matcher(pkg).matches();
    }

    /** Sorted package IDs, newest first. The caller can intersect them with its installed app catalogue. */
    static List<String> apps(Context c) {
        synchronized (VelaWorkspace.class) {
            List<String> result=apps(c,prefs(c));
            result.removeAll(VelaLayout.hiddenApps(c));
            return result;
        }
    }

    private static List<String> apps(Context c,SharedPreferences prefs) {
        List<String> result = new ArrayList<>();
        if (!prefs.contains("apps")) {
            JSONObject old = read(c,prefs);
            String pkg = old.optString("key");
            if ("app".equals(old.optString("kind")) && externalPackage(c,pkg)) result.add(pkg);
            return result;
        }
        try {
            JSONArray saved = new JSONArray(prefs.getString("apps","[]"));
            for (int i=0; i<Math.min(MAX_APPS,saved.length()); i++) {
                String pkg = saved.optString(i);
                if (externalPackage(c,pkg) && !result.contains(pkg)) result.add(pkg);
            }
        } catch (JSONException | ClassCastException ignored) {}
        return result;
    }

    static void clearApps(Context c) {
        synchronized (VelaWorkspace.class) {
            SharedPreferences prefs = prefs(c);
            SharedPreferences.Editor edit = prefs.edit().putString("apps","[]");
            if ("app".equals(read(c,prefs).optString("kind"))) edit.remove("item");
            edit.apply();
        }
    }

    static JSONObject available(Context c){
        JSONObject item=read(c);String kind=item.optString("kind");
        if(kind.equals("app")&&VelaLayout.hiddenApps(c).contains(item.optString("key")))return new JSONObject();
        if(kind.equals("hdmi")){
            TvInputs.Entry entry=recentInput(c,item.optString("key"));
            if(entry==null)return new JSONObject();
            try{item.put("title",entry.title);}catch(JSONException invalid){return new JSONObject();}
            return item;
        }
        return kind.equals("channel")||intent(c,item)!=null?item:new JSONObject();
    }
    private static TvInputs.Entry recentInput(Context c,String key){
        for(TvInputs.Entry entry:TvInputs.list(c))if(entry.key.equals(key)&&entry.state==TvInputs.CONNECTED)return entry;
        return null;
    }
    static void channel(Context c,String key,String name,String scope){save(c,"channel",key,name,scope);}

    static void save(Context c,String kind,String key,String title,String scope) {
        if (key==null || key.isEmpty() || key.length()>512 || title==null) return;
        boolean app = "app".equals(kind);
        if (app && !externalPackage(c,key)) return;
        synchronized (VelaWorkspace.class) {
            SharedPreferences prefs = prefs(c);
            try {
                JSONObject item = new JSONObject().put("kind",kind).put("key",key)
                        .put("title",VelaWorkspace.clean(title,120)).put("scope",scope)
                        .put("profile",VelaWorkspace.active(c));
                SharedPreferences.Editor edit = prefs.edit().putString("item",item.toString());
                // Capture an older installation's single app before another activity overwrites it.
                if (app || !prefs.contains("apps")) {
                    List<String> history = apps(c,prefs);
                    if (app) {
                        history.remove(key);
                        history.add(0,key);
                        if (history.size()>MAX_APPS) history.remove(MAX_APPS);
                    }
                    edit.putString("apps",new JSONArray(history).toString());
                }
                edit.apply();
            } catch (JSONException impossible) {}
        }
    }

    static void launched(Context c,Intent intent) {
        if (intent==null) return;
        try {
            if (Intent.ACTION_VIEW.equals(intent.getAction()) && intent.getData()!=null
                    && "android.media.tv".equals(intent.getData().getAuthority())
                    && intent.getData().getPath()!=null && intent.getData().getPath().startsWith("/passthrough/")) {
                for (TvInputs.Entry entry : TvInputs.list(c)) {
                    if (entry.state==TvInputs.CONNECTED && intent.getData().equals(android.media.tv.TvContract.buildChannelUriForPassthroughInput(entry.inputId))) {
                        save(c,"hdmi",entry.key,entry.title,entry.port);
                        break;
                    }
                }
                return;
            }
            // Jellyfin title links use MAIN with ItemId extras. Plex and tuner links use VIEW.
            if (!Intent.ACTION_MAIN.equals(intent.getAction()) || intent.getData()!=null
                    || intent.getExtras()!=null || intent.getSelector()!=null || intent.getClipData()!=null) return;
            String pkg = intent.getComponent()==null ? intent.getPackage() : intent.getComponent().getPackageName();
            if (appIntent(c,pkg)==null) return;
            PackageManager pm = c.getPackageManager();
            save(c,"app",pkg,pm.getApplicationLabel(pm.getApplicationInfo(pkg,0)).toString(),"");
        } catch (PackageManager.NameNotFoundException | RuntimeException unavailable) {
            // The target may have disappeared after Android accepted the launch.
        }
    }

    /** Resolve at click time and only accept an entry point belonging to this package. */
    static Intent appIntent(Context c,String pkg) {
        if (!externalPackage(c,pkg)) return null;
        PackageManager pm = c.getPackageManager();
        try {
            Intent intent = pm.getLeanbackLaunchIntentForPackage(pkg);
            if (intent==null) intent = pm.getLaunchIntentForPackage(pkg);
            return intent!=null && intent.getComponent()!=null && pkg.equals(intent.getComponent().getPackageName()) ? intent : null;
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    static Intent intent(Context c,JSONObject item) {
        String kind=item.optString("kind"), key=item.optString("key");
        if (kind.equals("app")) return appIntent(c,key);
        if (kind.equals("hdmi")) {
            TvInputs.Entry entry=recentInput(c,key);
            if (entry!=null)
                return new Intent(Intent.ACTION_VIEW,android.media.tv.TvContract.buildChannelUriForPassthroughInput(entry.inputId));
        }
        return null;
    }
    /** One compact launcher action in Apps, with no artwork over the Home hero. */
    static final class Card extends FrameLayout {
        Card(Context c,JSONObject item,Runnable open){
            super(c);setId(View.generateViewId());setFocusable(true);setFocusableInTouchMode(true);setDefaultFocusHighlightEnabled(false);
            ImageView icon=new ImageView(c);icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);icon.setScaleType(ImageView.ScaleType.FIT_CENTER);
            LayoutParams ip=new LayoutParams(44,44);ip.leftMargin=16;ip.gravity=Gravity.CENTER_VERTICAL;addView(icon,ip);
            android.graphics.drawable.Drawable mark=null;
            if(item.optString("kind").equals("app"))try{mark=c.getPackageManager().getApplicationIcon(item.optString("key"));}catch(PackageManager.NameNotFoundException ignored){}
            if(mark!=null)icon.setImageDrawable(mark);
            else if(item.optString("kind").equals("hdmi")){for(TvInputs.Entry entry:TvInputs.list(c))if(entry.key.equals(item.optString("key"))){new DeviceIcons(c).load(entry.model,icon);break;}}
            if(icon.getDrawable()==null){icon.setImageResource(android.R.drawable.ic_media_play);icon.setColorFilter(VelaTheme.SECONDARY);}
            TextView caption=new TextView(c);caption.setText(L10n.text("Recent activity"));caption.setSingleLine(true);caption.setEllipsize(android.text.TextUtils.TruncateAt.END);VelaReading.textSize(caption,15);caption.setTextColor(VelaTheme.SECONDARY);caption.setTypeface(Ui.medium);caption.setIncludeFontPadding(false);
            LayoutParams cp=new LayoutParams(-1,25);cp.leftMargin=78;cp.rightMargin=24;cp.topMargin=8;addView(caption,cp);
            TextView title=new TextView(c);title.setText(item.optString("title"));VelaReading.textSize(title,21);title.setTypeface(Ui.medium);title.setTextColor(VelaTheme.WHITE);title.setSingleLine(true);title.setEllipsize(android.text.TextUtils.TruncateAt.END);title.setIncludeFontPadding(false);
            LayoutParams tp=new LayoutParams(-1,32);tp.leftMargin=78;tp.rightMargin=24;tp.topMargin=35;addView(title,tp);
            setContentDescription(caption.getText()+" · "+title.getText());setOnClickListener(v->open.run());
            setOnFocusChangeListener((v,f)->{setBackground(f?VelaTheme.shape(Appearance.accent(c),VelaTheme.CONTROL_RADIUS):null);caption.setTextColor(f?0xFF626773:VelaTheme.SECONDARY);title.setTextColor(f?VelaTheme.INK:VelaTheme.WHITE);});
        }
    }
}
