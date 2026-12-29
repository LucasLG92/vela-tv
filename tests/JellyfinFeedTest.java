package tv.vela.launcher;
import org.json.*;
import java.util.*;
public final class JellyfinFeedTest {
    static int count;
    static void check(boolean ok,String why){count++;if(!ok)throw new AssertionError(why);}
    static String item="0123456789abcdef0123456789abcdef",series="abcdef0123456789abcdef0123456789";
    static JSONObject movie()throws Exception{return new JSONObject().put("Id",item).put("Name","Película de prueba").put("Type","Movie").put("RunTimeTicks",108_000_000_000L).put("DateCreated","2026-10-20T12:30:00.1234567Z").put("ImageTags",new JSONObject().put("Primary","poster").put("Logo","logo")).put("BackdropImageTags",new JSONArray().put("backdrop")).put("UserData",new JSONObject().put("PlaybackPositionTicks",27_000_000_000L).put("LastPlayedDate","2026-10-21T10:00:00Z").put("Played",false));}
    static PlexClient.Film plexMovie()throws Exception{
        JSONArray ids=new JSONArray().put(new JSONObject().put("id","tmdb://55")).put(new JSONObject().put("id","imdb://tt1234567"));
        JSONObject film=new JSONObject().put("type","movie").put("ratingKey","101").put("title","Fixture").put("Guid",ids);
        JSONObject container=new JSONObject().put("Metadata",new JSONArray().put(film));
        return PlexClient.parsePage(new JSONObject().put("MediaContainer",container),0).films.get(0);
    }
    static void sharedIds()throws Exception{
        PlexClient.Film plex=plexMovie();
        JSONObject source=movie().put("ProviderIds",new JSONObject().put("Imdb","tt1234567"));
        PlexClient.Film jf=JellyfinClient.parseFilm(source,false,true);
        List<PlexClient.Film> row=VelaHomeRows.merge("recent_movies",Arrays.asList(plex),Arrays.asList(jf));
        check(row.size()==1&&row.get(0).key.equals(jf.key)&&row.get(0).packageName.equals(jf.packageName)&&row.get(0).alternative==plex,"A shared secondary IMDb ID must retain the newer card and the other provider");
        check(jf.alternative==null&&plex.alternative==null,"Merging provider feeds changed their source cards");
        PlexClient.Film fromCache=VelaHomeRows.restore(VelaHomeRows.cache(Arrays.asList(jf)),true).get(0);
        check(fromCache.key.equals(item)&&fromCache.title.equals(jf.title)&&fromCache.section.equals("Jellyfin")
                &&fromCache.packageName.equals(JellyfinClient.PACKAGE)&&fromCache.progress==jf.progress
                &&fromCache.thumb.equals(jf.thumb)&&fromCache.externalIds.equals(jf.externalIds),"Jellyfin cache lost media");
        check(VelaHomeRows.merge("recent_movies",Arrays.asList(plex),Arrays.asList(fromCache)).get(0).alternative==plex,
                "Cached Jellyfin item no longer matched Plex");
        source.getJSONObject("ProviderIds").put("Tmdb","99");
        jf=JellyfinClient.parseFilm(source,false,true);
        row=VelaHomeRows.merge("recent_movies",Arrays.asList(plexMovie()),Arrays.asList(jf));
        check(row.size()==2&&jf.alternative==null,"Two different TMDB IDs must override a shared IMDb ID");
        source.getJSONObject("ProviderIds").remove("Tmdb");
        jf=JellyfinClient.parseFilm(source,false,true);
        VelaHomeRows.Row limited=new VelaHomeRows.Row(1);
        limited.add(plexMovie());
        limited.add(jf);
        check(limited.films.size()==1&&limited.films.get(0).alternative==jf,"A full row must still record an alternate provider");
        PlexClient.Film contradictory=plexMovie();
        contradictory.addExternalId("tmdb://99");
        VelaHomeRows.Row ambiguous=new VelaHomeRows.Row(12);
        ambiguous.add(contradictory);
        ambiguous.add(jf);
        check(ambiguous.films.size()==2,"A record containing contradictory IDs must stay separate");
        VelaHomeRows.Row accumulated=new VelaHomeRows.Row(12);
        accumulated.add(JellyfinClient.parseFilm(source,false,true));
        accumulated.add(plexMovie());
        source.getJSONObject("ProviderIds").put("Tmdb","99");
        accumulated.add(JellyfinClient.parseFilm(source.put("Id",series),false,true));
        check(accumulated.films.size()==2,"Conflict with an alternate source was overlooked");
        JSONObject legacy=new JSONObject().put("k",item).put("y","movie").put("external","imdb://tt1234567");
        PlexClient.Film old=VelaHomeRows.restore(new JSONArray().put(legacy).toString(),true).get(0);
        check(old.externalIds.equals(Collections.singletonMap("imdb","tt1234567")),"Lost the ID of an existing cache entry");
        legacy.put("y","show").put("series",item);
        old=VelaHomeRows.restore(new JSONArray().put(legacy).toString(),true).get(0);
        check(old.externalIds.isEmpty(),"Old cache assigned season identifiers to the series");
        JSONObject season=source.put("Type","Season").put("SeriesId",series).put("SeriesName","Fixture");
        check(JellyfinClient.parseFilm(season,false,true).externalIds.isEmpty(),"Latest season used a season ID for its parent series");
        check(!JellyfinClient.parseFilm(season,false,false).externalIds.isEmpty(),"Native season lost its own IDs");
    }
    static void crowdedResumeFeed()throws Exception{
        JSONArray started=new JSONArray();
        for(int i=1;i<=12;i++){
            started.put(movie().put("Id",String.format(Locale.ROOT,"%032x",i))
                    .put("Type","Episode").put("SeriesId",series));
        }
        String otherSeries="22222222222222222222222222222222";
        JSONObject inProgress=movie().put("Type","Episode").put("SeriesId",otherSeries);
        started.put(inProgress);
        List<PlexClient.Film> resume=JellyfinClient.parse(started,true,false,12);
        JSONObject upcoming=movie().put("Id","33333333333333333333333333333333")
                .put("Type","Episode").put("SeriesId",otherSeries);
        upcoming.getJSONObject("UserData").put("PlaybackPositionTicks",0);
        List<PlexClient.Film> merged=JellyfinClient.withNextEpisodes(resume,new JSONObject().put("Items",new JSONArray().put(upcoming)));
        check(merged.size()==2&&merged.get(1).key.equals(item)&&!merged.get(1).nextEpisode&&merged.get(1).positionMs==2_700_000,
                "Next Up replaced a started episode beyond the first twelve server records");
        check(resume.size()==2&&resume.get(0).key.equals(started.getJSONObject(0).getString("Id")),
                "Resume alone must show one card per series in server order when Next Up is unavailable");
        check(JellyfinClient.parse(started,false,false,24).size()==13,
                "Browsing a season must still list each episode");
    }
    static void seasonPosters()throws Exception{
        JSONObject season=movie().put("Type","Season").put("SeriesId",series).put("SeriesName","Fixture series");
        JSONObject older=new JSONObject(season.toString()).put("DateCreated","2024-01-01T00:00:00Z");
        JSONObject newer=new JSONObject(season.toString()).put("DateCreated","2025-01-01T00:00:00Z");
        List<PlexClient.Film> latestSeasons=JellyfinClient.parse(new JSONArray().put(older).put(newer),false,true,1);
        check(latestSeasons.size()==1&&latestSeasons.get(0).addedAtMs==JellyfinClient.time("2025-01-01T00:00:00Z"),"Recent season grouped before choosing the newest addition");
        String seasonPoster=JellyfinClient.imagePath(item,"Primary","poster");
        String seriesPoster=JellyfinClient.imagePath(series,"Primary","seriesposter");
        PlexClient.Film latest=JellyfinClient.parseFilm(season,false,true);
        check(latest.key.equals(series)&&latest.thumb.equals(seasonPoster),
                "Latest season paired a season's poster tag with the series ID");
        season.put("SeriesPrimaryImageTag","seriesposter");
        check(JellyfinClient.parseFilm(season,false,true).thumb.equals(seriesPoster),
                "Latest season should show the series poster when available");
        PlexClient.Film nativeSeason=JellyfinClient.parseFilm(season,false,false);
        check(nativeSeason.key.equals(item)&&nativeSeason.thumb.equals(seasonPoster),
                "Season browser replaced the season's own poster with the series poster");
        season.getJSONObject("ImageTags").remove("Primary");
        check(JellyfinClient.parseFilm(season,false,false).thumb.equals(seriesPoster),
                "Season without its own poster should use the series poster");
    }
    public static void main(String[] args)throws Exception{
        String uuid=JellyfinClient.guid(item).toUpperCase(Locale.ROOT);
        check(JellyfinClient.id(uuid).equals(item),"Uppercase UUID not normalized");
        for(String bad:new String[]{null,"",item.substring(1),item+"7",item.substring(0,31)+"-",item.substring(0,31)+"G",item.substring(0,31)+"\uFF10",item+"/more"})
            check(JellyfinClient.id(bad).isEmpty(),"Malformed ID accepted");
        String tag=String.join("",Collections.nCopies(32,"A_9-"));
        check(JellyfinClient.imagePath(uuid,"Primary",tag).equals("/Items/"+item+"/Images/Primary?tag="+tag),"Valid tag rejected");
        for(String bad:new String[]{null,"",tag+"1","tag/part","tag&query","tag\n","abc\uFF10"})
            check(JellyfinClient.imagePath(item,"Primary",bad).isEmpty(),"Invalid image tag accepted");
        seasonPosters();
        crowdedResumeFeed();
        sharedIds();
        PlexClient.Film movie=JellyfinClient.parseFilm(movie(),true,false);check(movie!=null&&movie.provider.equals("Jellyfin")&&movie.packageName.equals(JellyfinClient.PACKAGE),"Source identity lost");check(movie.durationMs==10_800_000&&movie.positionMs==2_700_000&&movie.remainingMs()==8_100_000,"100ns ticks not converted to exact milliseconds");check(Math.abs(movie.progress-.25)<.001,"Progress mapping failed");check(movie.thumb.startsWith("/Items/"+item+"/Images/Primary?tag=")&&movie.art.contains("Backdrop")&&movie.logo.contains("Logo"),"Original image references lost");check(movie.addedAtMs>0&&movie.lastPlayedMs>movie.addedAtMs,"ISO timestamps, including tick precision, lost");
        JSONObject episode=movie().put("Type","Episode").put("SeriesName","Serie de prueba").put("SeriesId",series).put("SeriesPrimaryImageTag","seriesposter").put("ParentIndexNumber",2).put("IndexNumber",3);PlexClient.Film ep=JellyfinClient.parseFilm(episode,true,false);check(ep.key.equals(item)&&ep.title.equals("Serie de prueba")&&ep.thumb.contains(series)&&ep.episodeLabel.equals("T2 · E3"),"Episode lost playable ID, series artwork or season/episode");
        episode.remove("BackdropImageTags");episode.put("ParentBackdropItemId",series).put("ParentBackdropImageTags",new JSONArray().put("seriesbackdrop"));check(JellyfinClient.parseFilm(episode,true,false).art.contains(series),"Parent backdrop ignored");
        JSONObject season=movie().put("Type","Season").put("SeriesId",series).put("SeriesName","Serie nueva").put("SeriesPrimaryImageTag","seriesposter");PlexClient.Film recent=JellyfinClient.parseFilm(season,false,true);check(recent.key.equals(series)&&recent.title.equals("Serie nueva")&&recent.recentlyAdded&&recent.type.equals("show"),"Latest season was not represented by its series poster");check(JellyfinClient.parseFilm(season,true,false)==null,"Season offered for resume");
        JSONObject complete=movie();complete.getJSONObject("UserData").put("PlaybackPositionTicks",108_000_000_000L);check(JellyfinClient.parseFilm(complete,true,false)==null,"Finished playback offered");complete=movie();complete.getJSONObject("UserData").put("Played",true);check(JellyfinClient.parseFilm(complete,true,false)==null,"Played item offered");
        JSONObject missing=movie();missing.remove("UserData");PlexClient.Film unknown=JellyfinClient.parseFilm(missing,false,true);check(unknown.positionMs==-1&&unknown.remainingMs()==-1,"Missing offset invented");check(JellyfinClient.parseFilm(missing,true,false)==null,"Unstarted item offered for resume");
        check(JellyfinClient.parseFilm(movie().put("Id","../bad"),false,true)==null,"Invalid item ID accepted");check(JellyfinClient.parseFilm(movie().put("Type","Audio"),false,true)==null,"Audio displayed as a movie");check(JellyfinClient.imagePath(item,"Primary","../../bad").isEmpty(),"Image tag traversal accepted");
        List<PlexClient.Film> list=JellyfinClient.parse(new JSONArray().put(movie()).put(movie()),false,true,12);check(list.size()==1,"Duplicate media not removed within a shelf");JSONArray many=new JSONArray();for(int i=0;i<25;i++)many.put(movie());boolean refused=false;try{JellyfinClient.parse(many,false,true,12);}catch(Exception expected){refused=true;}check(refused,"Unbounded feed accepted");
        JSONArray folders=new JSONArray().put(new JSONObject().put("Id",item).put("Name","Cine").put("CollectionType","movies")).put(new JSONObject().put("Id",series).put("Name","Series").put("CollectionType","tvshows")).put(new JSONObject().put("Id","bad").put("CollectionType","movies"));List<PlexClient.Section> sections=JellyfinClient.parseSections(new JSONObject().put("Items",folders));check(sections.size()==2&&sections.get(0).type.equals("movie")&&sections.get(1).type.equals("show"),"Library types or UUID validation failed");
        check(JellyfinClient.guid(item).equals("01234567-89ab-cdef-0123-456789abcdef"),"Official Android TV item extra needs a UUID");check(JellyfinClient.id(JellyfinClient.guid(item)).equals(item),"Guid normalization failed");check(JellyfinClient.normalizeBase("https://example.org/jellyfin/").equals("https://example.org/jellyfin"),"Reverse proxy base path lost");
        for(String bad:new String[]{"file:///server","https://user:password@example.org","https://example.org?token=secret","https://example.org/#fragment","https://example.org/a/../b","https://example.org/%2e%2e/b","https://example.org:0"}){refused=false;try{JellyfinClient.normalizeBase(bad);}catch(Exception expected){refused=true;}check(refused,"Unsafe server address accepted");}
        JellyfinClient.validateAddress("http://127.0.0.1:18096/jellyfin");refused=false;try{JellyfinClient.validateAddress("http://8.8.8.8:8096");}catch(Exception expected){refused=true;}check(refused,"Public plaintext server accepted");
        JSONObject pending=new JSONObject(episode.toString()).put("Id","11111111111111111111111111111111");pending.getJSONObject("UserData").put("PlaybackPositionTicks",0);List<PlexClient.Film> next=JellyfinClient.withNextEpisodes(Collections.emptyList(),new JSONObject().put("Items",new JSONArray().put(pending).put(pending)));check(next.size()==1&&next.get(0).nextEpisode&&next.get(0).continuing&&next.get(0).positionMs==0&&next.get(0).remainingMs()>0,"Next Up item/progress/dedup failed");check(JellyfinClient.withNextEpisodes(Collections.singletonList(ep),new JSONObject().put("Items",new JSONArray().put(pending))).size()==1,"Next Up displaced a started episode of the same series");pending.getJSONObject("UserData").put("Played",true);check(JellyfinClient.withNextEpisodes(Collections.emptyList(),new JSONObject().put("Items",new JSONArray().put(pending))).isEmpty(),"played next episode accepted");check(JellyfinClient.watchedPath(item,series).equals("/UserPlayedItems/"+item+"?userId="+series),"watched item scope lost");refused=false;try{JellyfinClient.watchedPath("../bad",series);}catch(Exception expected){refused=true;}check(refused,"unsafe watched item accepted");
        System.out.println("PASS "+count+" Jellyfin metadata, progress, images, library, limits and URL checks");
    }
}
