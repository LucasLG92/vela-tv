package tv.vela.launcher;

import android.content.*;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.media.tv.TvContract;
import android.net.Uri;
import java.util.*;

/** Read-only Watch Next metadata. No account scraping and no invented playback times. */
final class ContinueWatching {
    static final int LIMIT=12;
    static final String[] COLUMNS={"_id","package_name","title","short_description","poster_art_uri","thumbnail_uri","intent_uri","duration_millis","last_playback_position_millis","last_engagement_time_utc_millis","watch_next_type","browsable","season_display_number","episode_display_number","type","poster_art_aspect_ratio","poster_thumbnail_aspect_ratio"};
    private ContinueWatching(){}
    static List<PlexClient.Film> read(Context context,boolean plexConnected){return read(context,plexConnected?"com.plexapp.android":"");}
    static List<PlexClient.Film> read(Context context,String linkedPackage){
        return read(context,linkedPackage.isEmpty()?Collections.emptySet():Collections.singleton(linkedPackage));
    }
    static List<PlexClient.Film> read(Context context,Set<String> linkedPackages){
        List<PlexClient.Film> result=new ArrayList<>();
        if(context.checkSelfPermission(TvSuggestions.PERMISSION)!=PackageManager.PERMISSION_GRANTED)return result;
        try(Cursor cursor=context.getContentResolver().query(TvContract.WatchNextPrograms.CONTENT_URI,COLUMNS,null,null,"last_engagement_time_utc_millis DESC")){
            if(cursor==null)return result;Map<String,String> names=new HashMap<>();Set<String> seen=new HashSet<>();int scanned=0;
            while(cursor.moveToNext()&&scanned++<240){
                PlexClient.Film film=parse(cursor);if(film==null||film.packageName.equals(context.getPackageName()))continue;
                String pkg=film.packageName;if(linkedPackages.contains(pkg)||!VelaLayout.service(context,pkg,VelaLayout.appResume(context)))continue;
                if(!names.containsKey(pkg))names.put(pkg,SidebarApps.launchable(context,pkg)?SidebarApps.label(context,pkg):"");
                if(names.get(pkg).isEmpty()||!seen.add(pkg+"|"+film.intent))continue;
                film.provider=names.get(pkg);film.meta=film.provider+(film.episodeLabel.isEmpty()?"":" · "+film.episodeLabel);result.add(film);
                if(result.size()==48)break;
            }
        }catch(RuntimeException unavailable){return Collections.emptyList();}
        result.sort((a,b)->Long.compare(b.lastPlayedMs,a.lastPlayedMs));
        return new ArrayList<>(result.subList(0,Math.min(LIMIT,result.size())));
    }
    // Both Watch Next and library refreshes return fresh objects. Compare the
    // bounded snapshots without persisting playback intents or image addresses.
    static boolean sameEntries(List<PlexClient.Film> a,List<PlexClient.Film> b){
        if(a==b)return true;
        if(a.size()!=b.size())return false;
        for(int i=0;i<a.size();i++){
            PlexClient.Film x=a.get(i),y=b.get(i);
            if(x==y)continue;
            if(!sameItem(x,y))return false;
            // A combined card can launch either provider. Compare one alternate
            // and conservatively refresh if a deeper chain is ever supplied.
            if(x.alternative!=y.alternative&&(!sameItem(x.alternative,y.alternative)
                    ||x.alternative.alternative!=y.alternative.alternative))return false;
        }
        return true;
    }
    private static boolean sameItem(PlexClient.Film x,PlexClient.Film y){
        return x!=null&&y!=null&&Objects.equals(x.key,y.key)&&Objects.equals(x.packageName,y.packageName)
                &&x.positionMs==y.positionMs&&x.durationMs==y.durationMs&&x.lastPlayedMs==y.lastPlayedMs
                &&x.progress==y.progress&&x.nextEpisode==y.nextEpisode&&x.landscape==y.landscape
                &&x.thumbAspect==y.thumbAspect&&Objects.equals(x.intent,y.intent)
                &&Objects.equals(x.thumb,y.thumb)&&Objects.equals(x.art,y.art)
                &&Objects.equals(x.title,y.title)&&Objects.equals(x.summary,y.summary)
                &&Objects.equals(x.provider,y.provider)&&Objects.equals(x.meta,y.meta)
                &&Objects.equals(x.episodeLabel,y.episodeLabel)&&Objects.equals(x.section,y.section)
                &&x.continuing==y.continuing&&x.recentlyAdded==y.recentlyAdded&&x.tvSource==y.tvSource
                &&x.addedAtMs==y.addedAtMs&&x.homeRating==y.homeRating&&Objects.equals(x.type,y.type)
                &&Objects.equals(x.detailTitle,y.detailTitle)&&Objects.equals(x.logo,y.logo)
                &&Objects.equals(x.seriesKey,y.seriesKey)&&Objects.equals(x.videoQuality,y.videoQuality)
                &&Objects.equals(x.audioFormat,y.audioFormat)&&Objects.equals(x.genres,y.genres)
                &&x.externalIds.equals(y.externalIds);
    }
    static PlexClient.Film parse(Cursor cursor){
        int kind=cursor.getInt(10);boolean next=kind==TvContract.WatchNextPrograms.WATCH_NEXT_TYPE_NEXT||kind==TvContract.WatchNextPrograms.WATCH_NEXT_TYPE_NEW;if(cursor.getInt(11)!=1||(!next&&kind!=TvContract.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE)||(next&&cursor.getInt(14)!=TvContract.WatchNextPrograms.TYPE_TV_EPISODE))return null;
        PlexClient.Film film=new PlexClient.Film();film.packageName=value(cursor,1);film.title=value(cursor,2);film.summary=value(cursor,3);film.thumb=value(cursor,4);boolean thumbnail=!imageUri(film.thumb);if(thumbnail)film.thumb=value(cursor,5);film.art=film.thumb;film.intent=value(cursor,6);
        if(!film.packageName.matches("[A-Za-z0-9_]+(?:\\.[A-Za-z0-9_]+)+")||film.title.isEmpty()||!imageUri(film.thumb)||film.intent.isEmpty())return null;
        film.durationMs=cursor.isNull(7)?0:Math.max(0,cursor.getLong(7));film.positionMs=cursor.isNull(8)?-1:Math.max(-1,cursor.getLong(8));film.lastPlayedMs=cursor.isNull(9)?0:Math.max(0,cursor.getLong(9));
        if(film.durationMs>0&&film.positionMs>=film.durationMs)return null;
        if(film.durationMs>0&&film.positionMs>=0)film.progress=Math.min(1f,(float)film.positionMs/film.durationMs);
        String season=value(cursor,12),episode=value(cursor,13);if(!season.isEmpty()&&!episode.isEmpty())film.episodeLabel="T"+season+" · E"+episode;
        film.key="watchnext:"+film.packageName+":"+cursor.getLong(0);film.type="video";film.tvSource=true;film.continuing=true;film.nextEpisode=next&&film.positionMs<=0;if(film.nextEpisode){film.positionMs=0;if(film.durationMs>0)film.progress=0;}
        film.thumbAspect=aspect(cursor,thumbnail?16:15);
        if(film.thumbAspect==0)film.thumbAspect=film.packageName.equals(TvSuggestions.YOUTUBE)||cursor.getInt(14)==TvContract.WatchNextPrograms.TYPE_CLIP?16f/9:2f/3;
        film.landscape=film.thumbAspect>=1;
        // Keep the poster for portrait surfaces. Use a separate widescreen still
        // only when the provider declares one for this same Watch Next entry.
        if(!thumbnail&&film.thumbAspect<=1&&aspect(cursor,16)>1){
            String still=value(cursor,5);
            if(!still.equals(film.thumb)&&imageUri(still,true)){
                film.art=still;
                film.landscape=true;
            }
        }
        film.section=Ui.tr("Continuar assistindo","Continue watching","Seguir viendo");return film;
    }
    private static float aspect(Cursor cursor,int column){
        if(cursor.isNull(column))return 0;
        switch(cursor.getInt(column)){
            case TvContract.WatchNextPrograms.ASPECT_RATIO_16_9:return 16f/9;
            case TvContract.WatchNextPrograms.ASPECT_RATIO_3_2:return 3f/2;
            case TvContract.WatchNextPrograms.ASPECT_RATIO_4_3:return 4f/3;
            case TvContract.WatchNextPrograms.ASPECT_RATIO_1_1:return 1;
            case TvContract.WatchNextPrograms.ASPECT_RATIO_2_3:return 2f/3;
            default:return 0;
        }
    }
    private static String value(Cursor cursor,int index){return cursor.isNull(index)?"":cursor.getString(index);}
    static boolean imageUri(String path){return imageUri(path,false);}
    private static boolean imageUri(String path,boolean replacement){
        try{
            Uri uri=Uri.parse(path);
            if("content".equals(uri.getScheme()))return !android.text.TextUtils.isEmpty(uri.getAuthority());
            // Match CinemaImages.loadTv so a rejected URL cannot displace usable artwork.
            return "https".equals(uri.getScheme())&&!android.text.TextUtils.isEmpty(uri.getHost())
                    &&uri.getUserInfo()==null&&(!replacement||uri.getPort()==-1||uri.getPort()==443);
        }catch(RuntimeException invalid){return false;}
    }
    static List<PlexClient.Film> merge(List<PlexClient.Film> plex,List<PlexClient.Film> shared,boolean plexConnected){
        return merge(plex,shared,plexConnected?"com.plexapp.android":"");
    }
    static List<PlexClient.Film> merge(List<PlexClient.Film> plex,List<PlexClient.Film> shared,String linkedPackage){
        List<PlexClient.Film> result=new ArrayList<>(plex);Set<String> seen=new HashSet<>();for(PlexClient.Film film:plex)seen.add(film.packageName+"|"+film.key);
        for(PlexClient.Film film:shared){if(film.packageName.equals(linkedPackage))continue;if(seen.add(film.packageName+"|"+film.key))result.add(film);}
        return result;
    }
    static List<PlexClient.Film> personalized(Context c,List<PlexClient.Film> base,List<PlexClient.Film> extra,List<PlexClient.Film> shared){
        org.json.JSONObject settings=VelaLayout.read(c);
        List<PlexClient.Film> out=new ArrayList<>(),candidates=new ArrayList<>();
        for(List<PlexClient.Film> group:Arrays.asList(base,extra,shared)){
            for(PlexClient.Film film:group){
                if(!film.continuing){
                    if(group==base)out.add(film);
                    continue;
                }
                // A combined library already returns merged cards. Treat both copies
                // like independent feeds until per-service choices and hides are applied.
                PlexClient.Film alt=film.alternative;
                if(VelaLayout.service(settings,film.packageName,!film.tvSource||settings.optBoolean("appResume",true)))
                    candidates.add(alt==null?film:film.withAlternative(null));
                if(alt!=null&&alt.continuing&&VelaLayout.service(settings,alt.packageName,!alt.tvSource||settings.optBoolean("appResume",true)))
                    candidates.add(alt);
            }
        }
        VelaResumeHidden.filter(c,candidates);
        candidates.sort((a,b)->Long.compare(b.lastPlayedMs,a.lastPlayedMs));
        VelaHomeRows.Row resume=new VelaHomeRows.Row(Integer.MAX_VALUE);
        for(PlexClient.Film film:candidates)resume.add(film);
        out.addAll(0,resume.films.subList(0,Math.min(LIMIT,resume.films.size())));
        return out;
    }
    static String remaining(PlexClient.Film film){
        long ms=film.remainingMs();if(film.nextEpisode){String label=Ui.tr("Próximo episódio","Next episode","Siguiente episodio");return ms>0?label+" · "+duration(ms):label;}if(ms<=0)return Ui.tr("Continuar","Resume","Continuar");
        long minutes=1+(ms-1)/60_000;String duration=duration(ms);
        return minutes==1?Ui.tr("Falta "+duration,duration+" left","Queda "+duration):Ui.tr("Faltam "+duration,duration+" left","Quedan "+duration);
    }
    static String duration(long ms){long minutes=1+(ms-1)/60_000;return minutes>60?minutes/60+" h"+(minutes%60==0?"":" "+minutes%60+" min"):minutes+" min";}
    static Intent launch(Context context,PlexClient.Film film){
        try{
            Intent supplied=Intent.parseUri(film.intent,Intent.URI_INTENT_SCHEME);Uri data=supplied.getData();
            if(data==null||data.getScheme()==null||Arrays.asList("file","content","javascript","data","intent").contains(data.getScheme().toLowerCase(Locale.ROOT)))return null;
            Intent safe=new Intent(Intent.ACTION_VIEW,data).setPackage(film.packageName);
            return safe.resolveActivity(context.getPackageManager())==null?null:safe;
        }catch(Exception invalid){return null;}
    }
}
