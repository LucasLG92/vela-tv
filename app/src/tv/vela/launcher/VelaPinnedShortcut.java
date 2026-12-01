package tv.vela.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.LauncherApps;
import android.content.pm.ShortcutInfo;
import android.os.Process;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Android owns the destination. Only its publisher and opaque ID are kept on this TV. */
final class VelaPinnedShortcut {
    static final String TARGET="pinned";
    final String pkg,id,name;
    private VelaPinnedShortcut(String pkg,String id,String name){this.pkg=pkg;this.id=id;this.name=name;}

    static VelaPinnedShortcut read(SharedPreferences prefs){
        String pkg=prefs.getString("pinnedPackage",""),id=prefs.getString("pinnedId","");
        return pkg.isEmpty()||id.isEmpty()?null:new VelaPinnedShortcut(pkg,id,prefs.getString("pinnedName",""));
    }
    static VelaPinnedShortcut read(Context c){return read(VelaWidgets.prefs(c));}

    boolean matches(VelaPinnedShortcut other){return other!=null&&pkg.equals(other.pkg)&&id.equals(other.id);}
    String display(ShortcutInfo info){return info==null&&!name.isEmpty()?name:label(info);}
    static String label(ShortcutInfo info){
        CharSequence value=info==null?null:info.getShortLabel();
        String label=value==null?"":VelaWorkspace.clean(value.toString(),80);
        return label.isEmpty()?L10n.text("Pinned shortcut"):label;
    }
    private static LauncherApps.ShortcutQuery query(String pkg){
        return new LauncherApps.ShortcutQuery().setPackage(pkg)
                .setQueryFlags(LauncherApps.ShortcutQuery.FLAG_MATCH_PINNED);
    }
    ShortcutInfo resolve(Context c){
        try{
            LauncherApps apps=c.getSystemService(LauncherApps.class);
            List<ShortcutInfo> matches=apps.getShortcuts(query(pkg).setShortcutIds(Collections.singletonList(id)),Process.myUserHandle());
            return matches==null||matches.isEmpty()?null:matches.get(0);
        }catch(IllegalArgumentException|IllegalStateException|SecurityException unavailable){return null;}
    }
    boolean open(Context c){
        try{
            c.getSystemService(LauncherApps.class).startShortcut(pkg,id,null,null,Process.myUserHandle());
            return true;
        }catch(android.content.ActivityNotFoundException|IllegalArgumentException|IllegalStateException|SecurityException unavailable){return false;}
    }
    static boolean accept(Context c,LauncherApps.PinItemRequest request,ShortcutInfo info,String profile){
        synchronized(VelaWorkspace.class){
            if(!profile.equals(VelaWorkspace.active(c))||VelaSessions.blocked(c)||!request.isValid())return false;
            VelaWidgets.State state=VelaWidgets.read(c);
            if(!state.has("shortcut")){
                if(state.items.size()>=VelaWidgets.LIMIT)return false;
                state.items.add("shortcut");
            }
            SharedPreferences prefs=VelaWidgets.prefs(c);
            VelaPinnedShortcut previous=read(prefs);
            if(!request.accept())return false;
            state.shortcut=TARGET;
            boolean saved=VelaWidgets.write(prefs.edit().putString("pinnedPackage",info.getPackage())
                    .putString("pinnedId",info.getId()).putString("pinnedName",label(info)),state);
            if(previous!=null)previous.releaseIfUnused(c);
            return saved;
        }
    }
    static boolean remove(Context c){
        synchronized(VelaWorkspace.class){
            SharedPreferences prefs=VelaWidgets.prefs(c);
            VelaPinnedShortcut previous=read(prefs);
            VelaWidgets.State state=VelaWidgets.read(c);
            if(TARGET.equals(state.shortcut))state.shortcut="apps";
            if(!VelaWidgets.write(prefs.edit().remove("pinnedPackage").remove("pinnedId").remove("pinnedName"),state))return false;
            if(previous!=null)previous.releaseIfUnused(c);
            return true;
        }
    }
    void releaseIfUnused(Context c){
        for(String profile:VelaWorkspace.profiles(c).keySet()){
            VelaPinnedShortcut other=read(VelaWorkspace.profilePrefs(c,profile,"vela-widgets"));
            if(matches(other))return;
        }
        try{
            LauncherApps apps=c.getSystemService(LauncherApps.class);
            List<ShortcutInfo> existing=apps.getShortcuts(query(pkg),Process.myUserHandle());
            if(existing==null)return;
            List<String> keep=new ArrayList<>();
            for(ShortcutInfo s:existing)if(!id.equals(s.getId()))keep.add(s.getId());
            if(keep.size()!=existing.size())apps.pinShortcuts(pkg,keep,Process.myUserHandle());
        }catch(IllegalArgumentException|IllegalStateException|SecurityException unavailable){
            // Android can withdraw the launcher role or remove the publisher while settings are open.
        }
    }
}
