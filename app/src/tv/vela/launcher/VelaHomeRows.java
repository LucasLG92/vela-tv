package tv.vela.launcher;

import java.io.IOException;
import java.util.*;
import org.json.*;

/** Optional home feeds: one small request per enabled row/provider, no resident catalogue. */
final class VelaHomeRows {
    static final int LIMIT=12;
    private VelaHomeRows(){}
    // Only the two Home rows belong in preferences. Plex hubs also contain
    // unrelated recommendations and nested media, stream and file metadata.
    static final int CACHE_CHARS=192*1024;
    static String cache(List<PlexClient.Film> films)throws JSONException{
        StringBuilder json=new StringBuilder("[");
        for(int i=0;i<Math.min(films.size(),2*LIMIT);i++){
            PlexClient.Film f=films.get(i);
            if(f.summary!=null&&f.summary.length()>CACHE_CHARS-json.length())continue;
            String item=new JSONObject().put("k",f.key).put("t",f.title).put("s",f.summary)
                    .put("genres",f.genres).put("p",f.thumb).put("a",f.art).put("l",f.logo).put("m",f.meta)
                    .put("score",f.homeRating).put("quality",f.videoQuality).put("audio",f.audioFormat)
                    .put("y",f.type).put("e",f.episodeLabel).put("episodeTitle","episode".equals(f.type)?f.detailTitle:null)
                    .put("d",f.durationMs).put("v",f.positionMs).put("r",f.continuing).put("n",f.recentlyAdded)
                    .put("at",f.addedAtMs).put("last",f.lastPlayedMs).put("next",f.nextEpisode)
                    .put("series",f.seriesKey).put("externalIds",new JSONObject(f.externalIds)).toString();
            if(item==null||json.length()+item.length()+2>CACHE_CHARS)continue;
            if(json.length()>1)json.append(',');
            json.append(item);
        }
        return json.append(']').toString();
    }

    static List<PlexClient.Film> restore(String json,boolean jellyfin){
        if(json==null||json.isEmpty()||"[]".equals(json))return Collections.emptyList();
        try{
            // Existing Plex installations replace their old hubs after a successful refresh.
            if(!jellyfin&&json.startsWith("{"))return PlexClient.parseHubs(new JSONObject(json));
            JSONArray items=new JSONArray(json);
            int count=Math.min(2*LIMIT,items.length());
            List<PlexClient.Film> out=new ArrayList<>(count);
            for(int i=0;i<count;i++){
                JSONObject o=items.optJSONObject(i);
                if(o==null)continue;
                PlexClient.Film f=new PlexClient.Film();
                f.key=jellyfin?JellyfinClient.id(o.optString("k")):o.optString("k");
                if(f.key.isEmpty())continue;
                f.seriesKey=jellyfin?JellyfinClient.id(o.optString("series")):o.optString("series");
                f.title=o.optString("t");f.summary=o.optString("s");f.genres=o.optString("genres");
                f.thumb=o.optString("p");f.art=o.optString("a");f.logo=o.optString("l");
                f.meta=o.optString("m");f.homeRating=rating(o.optDouble("score",0));
                f.videoQuality=o.optString("quality");f.audioFormat=o.optString("audio");
                f.type=o.optString("y");f.episodeLabel=o.optString("e");
                f.detailTitle=o.optString("episodeTitle","episode".equals(f.type)?"":f.title);
                f.durationMs=o.optLong("d");f.positionMs=o.optLong("v",-1);
                f.continuing=o.optBoolean("r");f.recentlyAdded=o.optBoolean("n");
                f.addedAtMs=o.optLong("at");f.lastPlayedMs=o.optLong("last");f.nextEpisode=o.optBoolean("next");
                if(f.durationMs>0&&(f.positionMs>0||f.nextEpisode&&f.positionMs==0))
                    f.progress=Math.min(1,(float)f.positionMs/f.durationMs);
                if(jellyfin){
                    f.provider=f.section="Jellyfin";
                    f.packageName=JellyfinClient.PACKAGE;
                }else f.section=f.continuing?Ui.problem("Continue watching","Seguir viendo"):L10n.text("In your library");
                readCachedIds(f,o);
                out.add(f);
            }
            return out;
        }catch(Exception invalid){return Collections.emptyList();}
    }
    private static final String[] ID_SOURCES={"tmdb","imdb","tvdb"};
    private static void readCachedIds(PlexClient.Film film,JSONObject entry){
        // Old recent-season records carry their series key but their season's external ID.
        if("show".equals(film.type)&&film.key.equals(film.seriesKey))return;
        JSONObject ids=entry.optJSONObject("externalIds");
        if(ids==null){
            film.addExternalId(entry.optString("external"));
            return;
        }
        for(String source:ID_SOURCES){
            if(!ids.has(source))continue;
            String value=ids.optString(source);
            if(value.isEmpty())film.externalIds.put(source,"");
            else film.addExternalId(source,value);
        }
    }
    static String type(String row)throws IOException{
        if(!Arrays.asList("recent_movies","recent_series","unwatched","top_rated").contains(row))throw new IOException("Unknown home row");
        return row.equals("recent_series")?"show":"movie";
    }
    static CatalogFilters.Query query(String row,boolean jellyfin)throws IOException{
        type(row);CatalogFilters.Query q=new CatalogFilters.Query();
        if(row.equals("top_rated"))q.sort=jellyfin?"CommunityRating":"audienceRating";
        if(row.equals("unwatched"))q.values.put("$state",Arrays.asList(new CatalogFilters.Choice("unwatched","unwatched")));
        return q;
    }
    /** Keep the first card in feed order and all identity evidence for its matched copies. */
    static final class Row {
        final List<PlexClient.Film> films=new ArrayList<>();
        private final List<Match> matches=new ArrayList<>();
        private final int limit;
        Row(int limit){this.limit=limit;}

        void add(PlexClient.Film film){
            Match candidate=new Match(film,films.size()), match=null;
            for(Match existing:matches){
                if(!existing.matches(candidate))continue;
                if(match!=null){
                    // Two distinct cards share this incomplete set of IDs.
                    match=null;
                    break;
                }
                match=existing;
            }
            if(match!=null){
                match.remember(candidate);
                PlexClient.Film card=films.get(match.index);
                if(card.alternative==null&&!card.packageName.equals(film.packageName)){
                    films.set(match.index,card.withAlternative(film));
                }
            }else if(films.size()<limit){
                matches.add(candidate);
                films.add(film);
            }
        }

        private static final class Match {
            final int index;
            final String type;
            final Set<String> localKeys=new HashSet<>();
            final Map<String,String> ids=new HashMap<>();
            Match(PlexClient.Film film,int index){
                this.index=index;
                type=film.type;
                record(film);
                if(film.alternative!=null)record(film.alternative);
            }
            private void record(PlexClient.Film film){
                localKeys.add(film.packageName+"|"+film.key);
                rememberIds(film.externalIds);
            }
            void remember(Match other){
                localKeys.addAll(other.localKeys);
                rememberIds(other.ids);
            }
            private void rememberIds(Map<String,String> other){
                for(Map.Entry<String,String> id:other.entrySet()){
                    String previous=ids.get(id.getKey());
                    ids.put(id.getKey(),previous==null||previous.equals(id.getValue())?id.getValue():"");
                }
            }
            boolean matches(Match other){
                if(!Objects.equals(type,other.type))return false;
                boolean shared=!Collections.disjoint(localKeys,other.localKeys);
                if(ids.containsValue("")||other.ids.containsValue(""))return false;
                for(Map.Entry<String,String> id:ids.entrySet()){
                    String value=other.ids.get(id.getKey());
                    if(value==null)continue;
                    if(value.isEmpty()||!value.equals(id.getValue()))return false;
                    shared=true;
                }
                return shared;
            }
        }
    }
    static List<PlexClient.Film> merge(String row,List<PlexClient.Film> first,List<PlexClient.Film> second)throws IOException{
        String type=type(row);List<PlexClient.Film> all=new ArrayList<>(first);all.addAll(second);
        all.sort(row.equals("top_rated")?(a,b)->Double.compare(b.homeRating,a.homeRating):(a,b)->Long.compare(b.addedAtMs,a.addedAtMs));
        Row out=new Row(LIMIT);
        for(PlexClient.Film film:all){
            if(!type.equals(film.type))continue;
            film.recentlyAdded=row.startsWith("recent_");
            out.add(film);
        }
        return out.films;
    }
    static double rating(double value){return Double.isNaN(value)||Double.isInfinite(value)?0:Math.max(0,Math.min(10,value));}
}
