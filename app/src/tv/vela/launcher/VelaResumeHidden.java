package tv.vela.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import java.util.Arrays;
import java.util.Iterator;
import java.util.IdentityHashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;

/** Local to one profile and deliberately outside the backup and sync allowlists.
 * Only opaque IDs and relative playback checkpoints are saved. */
final class VelaResumeHidden {
    private static final String STORE="vela-resume-hidden",ORDER="order";
    private static final int LIMIT=64;
    private final Context context;
    private final String profile;
    private String plex,jellyfin;

    private VelaResumeHidden(Context context,String profile){
        this.context=context;
        this.profile=profile;
    }

    private String source(PlexClient.Film film){
        if(film.tvSource)return "app";
        if(JellyfinClient.PACKAGE.equals(film.packageName)){
            if(jellyfin==null){
                SharedPreferences p=VelaWorkspace.profilePrefs(context,profile,"jellyfin");
                jellyfin=p.getString("base","")+"\n"+p.getString("userId","");
            }
            return jellyfin;
        }
        if(plex==null){
            SharedPreferences p=VelaWorkspace.profilePrefs(context,profile,"plex");
            plex=p.getString("serverId","")+"\n"+PlexClient.profileKey(p.getString("serverToken",""));
        }
        return plex;
    }

    private String id(PlexClient.Film f){
        if(!f.continuing||f.key==null||f.key.isEmpty()||f.packageName==null||f.packageName.isEmpty())return null;
        // Watch Next can reuse a row ID for a different title or the next episode.
        return LiveTvData.hash(f.packageName+"\n"+source(f)+"\n"+f.key+"\n"+f.type+"\n"+f.title+"\n"+f.episodeLabel);
    }

    // Keep a small eviction list so the normal Home refresh needs only keyed lookups.
    private static LinkedHashSet<String> order(SharedPreferences prefs){
        String ids=prefs.getString(ORDER,"");
        return ids.isEmpty()?new LinkedHashSet<>():new LinkedHashSet<>(Arrays.asList(ids.split(",")));
    }

    // A group holds one or two opaque IDs. Each provider keeps its own position.
    private static void forget(SharedPreferences.Editor edit,String group){
        for(String key:group.split(":"))edit.remove(key);
    }
    private static boolean sameProgramme(PlexClient.Film first,PlexClient.Film second){
        // Only accept an existing provider match. Never infer one from a series title.
        return second!=null&&first.type!=null&&first.type.equals(second.type)
                &&("movie".equals(first.type)||"episode".equals(first.type)
                    &&!first.episodeLabel.isEmpty()&&first.episodeLabel.equals(second.episodeLabel));
    }
    static boolean hide(Context c,PlexClient.Film f){
        return hide(c,f,null);
    }
    static boolean hide(Context c,PlexClient.Film f,PlexClient.Film origin){
        String profile=VelaWorkspace.active(c);
        VelaResumeHidden scope=new VelaResumeHidden(c,profile);
        String key=scope.id(f);
        if(key==null)return false;
        PlexClient.Film other=origin!=null&&origin.alternative==f?origin:f.alternative;
        String alt=sameProgramme(f,other)?scope.id(other):null;
        SharedPreferences prefs=VelaWorkspace.profilePrefs(c,profile,STORE);
        LinkedHashSet<String> ids=order(prefs);
        SharedPreferences.Editor edit=prefs.edit();
        // Both keys are fixed-length SHA-256 digests, separated by a non-hex delimiter.
        for(Iterator<String> it=ids.iterator();it.hasNext();){
            String group=it.next();
            if(group.contains(key)||alt!=null&&group.contains(alt)){it.remove();forget(edit,group);}
        }
        if(ids.size()>=LIMIT){
            String oldest=ids.iterator().next();
            ids.remove(oldest);
            forget(edit,oldest);
        }
        ids.add(alt==null?key:key+":"+alt);
        if(alt!=null)edit.putLong(alt,Math.max(0,other.positionMs));
        edit.putString(ORDER,String.join(",",ids)).putLong(key,Math.max(0,f.positionMs)).apply();
        return true;
    }

    static void filter(Context c,List<PlexClient.Film> items){
        if(items.isEmpty())return;
        String profile=VelaWorkspace.active(c);
        SharedPreferences prefs=VelaWorkspace.profilePrefs(c,profile,STORE);
        if(!prefs.contains(ORDER))return;
        VelaResumeHidden scope=new VelaResumeHidden(c,profile);
        IdentityHashMap<PlexClient.Film,String> held=null;
        HashSet<String> resumed=null;
        for(PlexClient.Film film:items){
            String key=scope.id(film);
            if(key==null)continue;
            long checkpoint=prefs.getLong(key,-1);
            if(checkpoint<0)continue;
            if(film.positionMs<=checkpoint){
                if(held==null)held=new IdentityHashMap<>();
                held.put(film,key);
            }else{
                if(resumed==null)resumed=new HashSet<>();
                resumed.add(key);
            }
        }
        // Unlock both copies together, even if the stale copy came first in the feed.
        if(resumed!=null){
            LinkedHashSet<String> ids=order(prefs);
            SharedPreferences.Editor edit=prefs.edit();
            for(Iterator<String> it=ids.iterator();it.hasNext();){
                String[] group=it.next().split(":");
                if(!resumed.contains(group[0])&&(group.length==1||!resumed.contains(group[1])))continue;
                it.remove();
                for(String key:group){edit.remove(key);resumed.add(key);}
            }
            if(ids.isEmpty())edit.remove(ORDER);
            else edit.putString(ORDER,String.join(",",ids));
            edit.apply();
        }
        if(held!=null)for(Iterator<PlexClient.Film> it=items.iterator();it.hasNext();){
            String key=held.get(it.next());
            if(key!=null&&(resumed==null||!resumed.contains(key)))it.remove();
        }
    }

    static boolean any(Context c){
        return VelaWorkspace.prefs(c,STORE).contains(ORDER);
    }
    static int count(Context c){
        return order(VelaWorkspace.prefs(c,STORE)).size();
    }
    static void restore(Context c){
        VelaWorkspace.prefs(c,STORE).edit().clear().apply();
    }
}
