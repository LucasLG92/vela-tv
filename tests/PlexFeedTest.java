package tv.vela.launcher;
import org.json.*;
import java.util.*;

public class PlexFeedTest {
    public static void main(String[] args) throws Exception {
        links();
        compactCache();
        cachedIds();
        recentSeasons();
        continueWatchingHubs();
        latestResumePosition();
        refreshEmptyRecent();
        require(PlexClient.avatarAllowed("https://plex.tv/users/example/avatar")&&PlexClient.avatarAllowed("https://secure.gravatar.com/avatar/example"),"Plex avatar sources");
        for(String url:new String[]{"http://plex.tv/users/example/avatar","https://plex.tv.attacker.invalid/avatar","https://user@plex.tv/avatar","https://plex.tv:8080/avatar","file:///avatar.png","https://127.0.0.1/avatar"})require(!PlexClient.avatarAllowed(url),"Unsafe avatar source accepted");
        require(PlexClient.profileKey("").isEmpty(),"Unlinked account must not share a previous avatar");
        require(PlexClient.profileKey("sample-account").equals(PlexClient.profileKey("sample-account"))&&!PlexClient.profileKey("sample-account").equals(PlexClient.profileKey("other-account"))&&!PlexClient.profileKey("sample-account").contains("sample-account"),"Avatar cache must separate accounts without embedding tokens");
        JSONObject movie = new JSONObject().put("ratingKey","11").put("type","movie").put("title","Library movie")
                .put("thumb","/library/metadata/11/thumb/1").put("art","/library/metadata/11/art/1")
                .put("duration",600000).put("viewOffset",300000).put("year",2020)
                .put("Image",new JSONArray().put(new JSONObject().put("type","clearLogo").put("url","/library/metadata/11/clearLogo/1")));
        JSONObject episode = new JSONObject().put("ratingKey","12").put("type","episode").put("title","Episode title")
                .put("grandparentTitle","Library series").put("grandparentRatingKey","8").put("grandparentThumb","/library/metadata/8/thumb/1")
                .put("parentIndex",2).put("index",4).put("duration",100).put("viewOffset",80);
        JSONObject show = new JSONObject().put("ratingKey","13").put("type","show").put("title","New series")
                .put("thumb","/library/metadata/13/thumb/1")
                .put("Image",new JSONArray().put(new JSONObject().put("type","clearLogo").put("url","https://example.invalid/logo.png")));
        JSONObject music = new JSONObject().put("ratingKey","14").put("type","track").put("title","Music");
        JSONObject repeatedSeries = new JSONObject().put("ratingKey","8").put("type","show").put("title","Library series");
        JSONObject recent = new JSONObject().put("hubIdentifier","home.movies.recent")
                .put("Metadata",new JSONArray().put(movie).put(show).put(music).put(repeatedSeries));
        JSONObject resume = new JSONObject().put("hubIdentifier","home.continue")
                .put("Metadata",new JSONArray().put(episode).put(movie));
        List<PlexClient.Film> list = PlexClient.parseHubs(new JSONObject().put("MediaContainer",
                new JSONObject().put("Hub",new JSONArray().put(recent).put(resume))));
        require(list.size()==5,"row-local duplicates or unsupported media types");
        require(list.get(0).title.equals("Library series"),"episode must display its series name");
        require(list.get(0).progress==.8f,"episode progress");
        require(list.get(1).progress==.5f,"watch progress");
        require(list.get(1).thumb.equals("/library/metadata/11/thumb/1"),"poster must come from server metadata");
        require(list.get(1).logo.equals("/library/metadata/11/clearLogo/1"),"title logo must come from real server artwork");
        require(list.get(0).section.equals(Ui.problem("Continue watching","Seguir viendo")),"continue watching must come first in the selected UI language");
        require(list.get(0).continuing&&list.get(1).continuing&&!list.get(2).continuing,"continue-watching rows must use the hub, not just an offset");
        require(list.get(2).key.equals("11")&&!list.get(2).continuing&&list.get(2).recentlyAdded,"a recently added film may also appear in resume without merging the rows");
        require(list.get(3).type.equals("show"),"new series must remain visible");
        require(list.get(3).logo.isEmpty(),"external artwork must not receive Plex credentials");
        require(PlexClient.parseHubs(new JSONObject()).isEmpty(),"empty library must stay empty");
        List<PlexClient.Section> sections=PlexClient.parseSections(new JSONObject().put("MediaContainer",new JSONObject().put("Directory",new JSONArray()
                .put(new JSONObject().put("key","1").put("type","movie").put("title","Movies"))
                .put(new JSONObject().put("key","2").put("type","show").put("title","Shows"))
                .put(new JSONObject().put("key","3").put("type","artist"))
                .put(new JSONObject().put("key","../other").put("type","movie"))
                .put(new JSONObject().put("key","1").put("type","movie")))));
        require(sections.size()==2&&sections.get(1).type.equals("show"),"all movie/show sections, without duplicates, music or unsafe paths");
        JSONArray items=new JSONArray();for(int i=0;i<PlexClient.PAGE_SIZE;i++)items.put(new JSONObject(movie.toString()).put("ratingKey",String.valueOf(100+i)));
        PlexClient.LibraryPage first=PlexClient.parsePage(page(items,0,1001),0);
        require(first.films.size()==24&&first.hasNext()&&first.nextOffset()==24,"large libraries must expose a bounded first page");
        PlexClient.LibraryPage middle=PlexClient.parsePage(page(items,24,1001),24);
        require(middle.offset==24&&middle.nextOffset()==48&&middle.hasNext(),"middle page offsets");
        PlexClient.LibraryPage last=PlexClient.parsePage(page(new JSONArray().put(show),1000,1001),1000);
        require(last.films.size()==1&&!last.hasNext(),"last page must not repeat forever");
        PlexClient.LibraryPage empty=PlexClient.parsePage(page(new JSONArray(),0,0),0);
        require(empty.films.isEmpty()&&!empty.hasNext(),"empty catalog navigation");
        PlexClient.LibraryPage shortPage=PlexClient.parsePage(page(new JSONArray().put(movie).put(movie).put(music),24,100),24);
        require(shortPage.films.size()==1&&shortPage.nextOffset()==27,"pagination must count server entries before filtering and deduplication");
        JSONObject unknown=page(items,0,1001);unknown.getJSONObject("MediaContainer").remove("totalSize");
        require(PlexClient.parsePage(unknown,0).hasNext(),"missing total must still permit a full next page");
        boolean rejected=false;try{PlexClient.parsePage(page(items,0,1001),24);}catch(Exception expected){rejected=true;}
        require(rejected,"servers ignoring the requested offset must not repeat page one");
        items.put(show);rejected=false;try{PlexClient.parsePage(page(items,0,1001),0);}catch(Exception expected){rejected=true;}
        require(rejected,"servers ignoring page size must not load the whole library");
        require(!last.films.get(0).continuing,"catalog browsing must not mark every title as continue watching");
        JSONObject home=new JSONObject().put("MediaContainer",new JSONObject().put("Hub",new JSONArray().put(recent)));
        PlexClient.mergeContinue(home,new JSONObject().put("MediaContainer",new JSONObject().put("Metadata",new JSONArray().put(episode))));
        require(PlexClient.parseHubs(home).get(0).continuing,"dedicated continue-watching response must precede recent hubs");
        JSONObject homeHub=new JSONObject().put("MediaContainer",new JSONObject());
        PlexClient.mergeContinue(homeHub,new JSONObject().put("MediaContainer",new JSONObject().put("Hub",new JSONArray().put(resume))));
        require(PlexClient.parseHubs(homeHub).size()==2,"continue-watching hub response shape");
        JSONObject season=new JSONObject().put("ratingKey","season-1").put("type","season").put("parentRatingKey","series-1").put("parentTitle","Recent series").put("Guid",new JSONArray().put(new JSONObject().put("id","tmdb://8055"))).put("parentThumb","/series/poster").put("addedAt",300);
        JSONObject older=new JSONObject(movie.toString()).put("addedAt",100),newer=new JSONObject(show.toString()).put("addedAt",400);
        JSONObject orderedHome=new JSONObject().put("MediaContainer",new JSONObject().put("Hub",new JSONArray().put(resume).put(recent)));
        PlexClient.mergeRecent(orderedHome,new JSONObject().put("MediaContainer",new JSONObject().put("Metadata",new JSONArray().put(older).put(season).put(newer).put(older))));
        JSONArray sectionsByDate=new JSONArray();
        for(int section=0;section<6;section++){
            JSONArray media=new JSONArray();
            for(int index=0;index<8;index++)media.put(new JSONObject(movie.toString()).put("ratingKey",String.valueOf(1000+section*8+index)).put("addedAt",section*100+index));
            sectionsByDate.put(new JSONObject().put("hubIdentifier","home.movies.recent").put("Metadata",media));
        }
        JSONObject newestSeason=new JSONObject(season.toString()).put("addedAt",1500);
        sectionsByDate.put(new JSONObject().put("hubIdentifier","home.shows.recent").put("Metadata",new JSONArray().put(season).put(newestSeason)));
        List<PlexClient.Film> acrossLibraries=PlexClient.parseHubs(new JSONObject().put("MediaContainer",new JSONObject().put("Hub",sectionsByDate)));
        require(acrossLibraries.size()==12&&acrossLibraries.get(0).key.equals("series-1")&&acrossLibraries.get(0).addedAtMs==1500000L&&acrossLibraries.get(1).key.equals("1047"),"Latest additions in later libraries or newer seasons disappeared");
        List<PlexClient.Film> ordered=PlexClient.parseHubs(orderedHome);require(ordered.size()==5&&ordered.get(2).key.equals("13")&&ordered.get(3).key.equals("series-1")&&ordered.get(4).key.equals("11"),"recent feed must sort by addedAt, deduplicate within the row and preserve resume");
        require(ordered.get(3).externalIds.isEmpty(),"Recent series must never inherit season identifiers");
        require(ordered.get(3).thumb.equals("/series/poster")&&ordered.get(3).title.equals("Recent series")&&ordered.get(3).addedAtMs==300000,"new season must use the series title and original poster");
        PlexClient.mergeRecent(orderedHome,new JSONObject().put("MediaContainer",new JSONObject().put("Metadata",new JSONArray())));require(PlexClient.parseHubs(orderedHome).size()==2,"an empty fresh feed must not resurrect cached recent titles");
        JSONArray tooMany=new JSONArray();for(int i=0;i<25;i++)tooMany.put(movie);rejected=false;try{PlexClient.mergeRecent(orderedHome,new JSONObject().put("MediaContainer",new JSONObject().put("Metadata",tooMany)));}catch(Exception expected){rejected=true;}require(rejected,"unbounded recently-added response was accepted");
        JSONObject upcoming=new JSONObject(episode.toString()).put("ratingKey","102").put("viewOffset",0).put("grandparentRatingKey","8");
        JSONObject nextHome=new JSONObject().put("MediaContainer",new JSONObject().put("Hub",new JSONArray().put(resume)));
        PlexClient.mergeContinue(nextHome,new JSONObject().put("MediaContainer",new JSONObject().put("Metadata",new JSONArray().put(upcoming))));List<PlexClient.Film> nextList=PlexClient.parseHubs(nextHome);require(nextList.size()==1&&nextList.get(0).nextEpisode&&nextList.get(0).positionMs==0,"fresh next episode must replace stale continuation for the same series");
        PlexClient.mergeContinue(nextHome,new JSONObject().put("MediaContainer",new JSONObject().put("Metadata",new JSONArray())));require(PlexClient.parseHubs(nextHome).isEmpty(),"empty authoritative continue feed resurrected watched content");
        JSONObject finished=new JSONObject(episode.toString()).put("viewOffset",100);PlexClient.mergeContinue(nextHome,new JSONObject().put("MediaContainer",new JSONObject().put("Metadata",new JSONArray().put(finished).put(upcoming))));require(PlexClient.parseHubs(nextHome).size()==1&&PlexClient.parseHubs(nextHome).get(0).key.equals("102"),"finished metadata hid the next pending episode");
        require(PlexClient.watchedPath("102").equals("/:/scrobble?identifier=com.plexapp.plugins.library&key=102"),"watched endpoint");for(String bad:new String[]{"", "../42", "42&key=other", "movie", "999999999999999999999"}){rejected=false;try{PlexClient.watchedPath(bad);}catch(Exception expected){rejected=true;}require(rejected,"unsafe Plex watched item accepted");}
        System.out.println("PASS Plex feed and catalog: real artwork, hub-based continue watching, sections, bounded pages, offset validation, deduplication, unknown totals and empty/last pages");
    }
    private static void refreshEmptyRecent()throws Exception{
        JSONObject deleted=new JSONObject().put("type","movie").put("ratingKey","11");
        JSONObject watching=new JSONObject().put("type","movie").put("ratingKey","22").put("viewOffset",500);
        JSONObject home=new JSONObject().put("MediaContainer",new JSONObject().put("Hub",new JSONArray()
                .put(hub("home.movies.recent",deleted)).put(hub("home.continue",watching))
                .put(hub("home.recommendations",deleted))));
        for(JSONObject incomplete:Arrays.asList(new JSONObject(),new JSONObject().put("size",1),
                new JSONObject().put("size",0.5),new JSONObject().put("size",0).put("Metadata","invalid"))){
            PlexClient.mergeRecent(home,new JSONObject().put("MediaContainer",incomplete));
            List<PlexClient.Film> fallback=PlexClient.parseHubs(home);
            require(fallback.size()==2&&fallback.get(1).key.equals("11"),"Incomplete Plex response erased the recent fallback");
        }
        PlexClient.mergeRecent(home,new JSONObject().put("MediaContainer",new JSONObject().put("size",0)));
        List<PlexClient.Film> refreshed=PlexClient.parseHubs(home);
        require(refreshed.size()==1&&refreshed.get(0).continuing&&refreshed.get(0).key.equals("22"),
                "Plex kept a removed recent title after reporting an empty library");
    }
    private static void continueWatchingHubs()throws Exception{
        JSONObject started=new JSONObject().put("type","episode").put("ratingKey","101")
                .put("grandparentRatingKey","10").put("duration",120000).put("viewOffset",45000);
        JSONObject pending=new JSONObject(started.toString()).put("ratingKey","102").put("viewOffset",0);
        JSONObject nextSeries=new JSONObject(pending.toString()).put("ratingKey","201").put("grandparentRatingKey","20");
        JSONObject movie=new JSONObject().put("type","movie").put("ratingKey","301").put("duration",120000).put("viewOffset",60000);
        JSONObject recommendation=new JSONObject(movie.toString()).put("ratingKey","901");
        JSONObject unrelated=hub("home.recommendations",recommendation);
        JSONObject recent=hub("home.movies.recent",recommendation);
        JSONObject show=new JSONObject().put("type","show").put("ratingKey","10");
        JSONObject onDeck=hub("home.ondeck",show,pending,nextSeries,new JSONObject(movie.toString()).put("viewOffset",0));
        JSONObject inProgress=hub("home.continue",started,movie);
        for(JSONArray hubs:Arrays.asList(new JSONArray().put(unrelated).put(onDeck).put(inProgress),
                new JSONArray().put(inProgress).put(unrelated).put(onDeck))){
            JSONObject home=new JSONObject().put("MediaContainer",new JSONObject()
                    .put("Hub",new JSONArray().put(hub("home.continue",recommendation)).put(recent)));
            PlexClient.mergeContinue(home,new JSONObject().put("MediaContainer",new JSONObject().put("Hub",hubs)));
            List<PlexClient.Film> row=PlexClient.parseHubs(home);
            require(row.size()==4,"Continue Watching lost titles from a later Plex hub");
            List<String> keys=new ArrayList<>();
            for(PlexClient.Film film:row)if(film.continuing){
                keys.add(film.key);
                if(film.key.equals("101"))require(!film.nextEpisode&&film.positionMs==45000,"Started episode lost its position");
                if(film.key.equals("301"))require(film.positionMs==60000,"Duplicate movie lost its resume position");
                if(film.key.equals("201"))require(film.nextEpisode&&film.positionMs==0,"On Deck episode lost its next-up state");
            }
            require(keys.size()==3&&keys.containsAll(Arrays.asList("101","201","301")),"Wrong Plex episode or unrelated recommendation in Continue Watching");
            require(row.get(3).recentlyAdded&&row.get(3).key.equals("901"),"Refreshing Continue Watching removed the recent row");
        }
        JSONObject full=hub("home.ondeck",pending);
        for(int i=0;i<12;i++)full.getJSONArray("Metadata").put(new JSONObject(movie.toString()).put("ratingKey",String.valueOf(400+i)));
        JSONObject duplicate=new JSONObject(started.toString());
        duplicate.remove("grandparentRatingKey");
        JSONObject fallback=new JSONObject().put("MediaContainer",new JSONObject()
                .put("Hub",new JSONArray().put(full).put(hub("home.continue",started,duplicate))));
        List<PlexClient.Film> bounded=PlexClient.parseHubs(fallback);
        require(bounded.size()==12&&bounded.get(0).key.equals("101")&&bounded.get(11).key.equals("410"),
                "A full fallback row lost its place, limit or in-progress replacement");
        JSONObject home=new JSONObject().put("MediaContainer",new JSONObject().put("Hub",new JSONArray().put(inProgress).put(recent)));
        PlexClient.mergeContinue(home,new JSONObject().put("MediaContainer",new JSONObject().put("size",0)));
        List<PlexClient.Film> cleared=PlexClient.parseHubs(home);
        require(cleared.size()==1&&cleared.get(0).recentlyAdded,"Explicitly empty Plex response retained finished titles");
    }
    private static JSONObject hub(String id,JSONObject... films)throws Exception{
        return new JSONObject().put("hubIdentifier",id).put("Metadata",new JSONArray(Arrays.asList(films)));
    }
    private static void latestResumePosition()throws Exception{
        JSONObject oldEpisode=new JSONObject().put("type","episode").put("ratingKey","101")
                .put("grandparentRatingKey","10").put("viewOffset",80000).put("lastViewedAt",100);
        JSONObject currentEpisode=new JSONObject(oldEpisode.toString()).put("ratingKey","102")
                .put("viewOffset",20000).put("lastViewedAt",200);
        JSONObject oldMovie=new JSONObject().put("type","movie").put("ratingKey","301")
                .put("viewOffset",90000).put("lastViewedAt",150);
        JSONObject currentMovie=new JSONObject(oldMovie.toString()).put("viewOffset",10000).put("lastViewedAt",300);
        JSONObject older=hub("home.ondeck",oldEpisode,oldMovie);
        JSONObject newer=hub("home.continue",currentEpisode,currentMovie);
        for(JSONArray hubs:Arrays.asList(new JSONArray().put(older).put(newer),new JSONArray().put(newer).put(older))){
            JSONObject home=new JSONObject().put("MediaContainer",new JSONObject().put("Hub",hubs));
            List<PlexClient.Film> row=PlexClient.parseHubs(home);
            require(row.size()==2&&row.get(0).key.equals("102")&&row.get(0).positionMs==20000,
                    "Plex resumed an older episode from the same series");
            require(row.get(1).key.equals("301")&&row.get(1).positionMs==10000,
                    "Plex discarded the latest position after a movie was rewound");
        }
    }
    private static void links()throws Exception{
        PlexClient.Film film=new PlexClient.Film();film.key="123";film.type="movie";film.title="Never placed in the URI";String prefix="plex://libraries/demo-server/unmatched/";
        require(PlexClient.detailUri("demo-server",film,true).equals(prefix+"%2Flibrary%2Fmetadata%2F123"),"movie must target one encoded metadata route, not Plex Home");
        film.type="show";require(PlexClient.detailUri("demo-server",film,true).equals(prefix+"tv/%2Flibrary%2Fmetadata%2F123"),"series must use the TV detail route");
        film.type="season";film.seriesKey="42";require(PlexClient.detailUri("demo-server",film,true).equals(prefix+"tv/%2Flibrary%2Fmetadata%2F42"),"season handoff lost its series");
        JSONObject season=new JSONObject().put("ratingKey","55").put("type","season").put("title","Season 1").put("parentRatingKey","42");PlexClient.Film parsedSeason=PlexClient.parseChildren(page(new JSONArray().put(season),0,1),0,24).films.get(0);require(parsedSeason.seriesKey.equals("42")&&PlexClient.detailUri("demo-server",parsedSeason,true).equals(prefix+"tv/%2Flibrary%2Fmetadata%2F42"),"Parsed season lost its parent-series destination");
        film.type="episode";require(PlexClient.detailUri("demo-server",film,true).equals(prefix+"%2Flibrary%2Fmetadata%2F123"),"episode was replaced by the series key");
        require(PlexClient.detailUri("other-server",film,false).equals("plex://server://other-server/com.plexapp.plugins.library/library/metadata/123?autoPlay=0"),"legacy Android route lost server or selected item");
        require(PlexClient.modernLinks("2026.20.0")&&PlexClient.modernLinks("2025.10.1")&&!PlexClient.modernLinks("10.30.8.4222")&&!PlexClient.modernLinks("9.23.0")&&PlexClient.modernLinks(null),"Plex app generation selection");
        for(String key:new String[]{"","../123","123?token=private","123&key=456","/library/metadata/123","999999999999999999999"}){film.key=key;require(PlexClient.detailUri("demo-server",film,true)==null,"unsafe item handoff");}film.key="123";
        for(String server:new String[]{"","../server","server?X-Plex-Token=private","server/path","server#fragment","https://host.invalid"})require(PlexClient.detailUri(server,film,true)==null,"unsafe server handoff");
        film.type="track";require(PlexClient.detailUri("demo-server",film,true)==null,"unsupported item handoff");
    }
    private static JSONObject page(JSONArray items,int offset,int total)throws Exception{return new JSONObject().put("MediaContainer",new JSONObject().put("Metadata",items).put("offset",offset).put("totalSize",total));}
    private static void require(boolean value,String message) { if(!value)throw new AssertionError(message); }
    private static void cachedIds()throws Exception{
        PlexClient.Film film=new PlexClient.Film();
        film.key="1";film.title="Demo";film.type="movie";
        String limit=String.join("",Collections.nCopies(10,"x_8-"));
        for(String invalid:new String[]{"",limit+"x","a/b","abc?","123\n","abc\uFF10"})film.addExternalId("imdb://"+invalid);
        film.addExternalId("unknown://ok");
        require(film.externalIds.isEmpty(),"Invalid external identifiers accepted");
        film.addExternalId("imdb://"+limit);
        film.addExternalId("tmdb://1");film.addExternalId("tmdb://2");
        require(limit.equals(film.externalIds.get("imdb"))&&"".equals(film.externalIds.get("tmdb")),"External ID boundary or conflict lost");
        String cache=VelaHomeRows.cache(Collections.singletonList(film));
        require(VelaHomeRows.restore(cache,false).get(0).externalIds.equals(film.externalIds),"Cached external ID conflict lost");
        require(!VelaHomeRows.restore(cache.replace(limit,"bad?value"),false).get(0).externalIds.containsKey("imdb"),
                "Structured cached IDs bypassed the validation used for Plex URIs");
    }
    private static void recentSeasons()throws Exception{
        JSONObject season=new JSONObject(){
            @Override public String toString(){throw new AssertionError("Re-serialized whole season metadata");}
        };
        season.put("type","season").put("ratingKey","123").put("title","Season 2")
                .put("parentRatingKey","456").put("parentTitle","Demo").put("thumb","/fallback")
                .put("Guid",new JSONArray().put(new JSONObject().put("id","tmdb://123")))
                .put("Media",new JSONArray().put(new JSONObject().put("height",2160).put("Part",new JSONArray())));
        JSONObject hub=new JSONObject().put("hubIdentifier","home.shows.recent")
                .put("Metadata",new JSONArray().put(season).put(season));
        List<PlexClient.Film> row=PlexClient.parseHubs(new JSONObject().put("MediaContainer",new JSONObject().put("Hub",new JSONArray().put(hub))));
        require(row.size()==1,"Repeated seasons should yield one series");
        PlexClient.Film f=row.get(0);
        require("456".equals(f.key)&&"show".equals(f.type)&&"Demo".equals(f.title)&&f.title.equals(f.detailTitle)
                &&"/fallback".equals(f.thumb)&&f.externalIds.isEmpty(),"Wrong projection of season onto parent series");
        require("season".equals(season.getString("type"))&&"123".equals(season.getString("ratingKey"))
                &&season.getJSONArray("Guid").length()==1,"Home mutated the source season");
    }
    private static void compactCache()throws Exception{
        JSONArray recent=new JSONArray(),resume=new JSONArray();
        String unused=String.join("",Collections.nCopies(64,"discarded-stream-metadata"));
        for(int i=1;i<=24;i++){
            JSONObject film=new JSONObject().put("type","movie").put("ratingKey",String.valueOf(i))
                    .put("title","Movie "+i).put("art","/art/"+i).put("thumb","/poster/"+i)
                    .put("Image",new JSONArray().put(new JSONObject().put("type","clearLogo").put("url","/logo/"+i)))
                    .put("Guid",new JSONArray().put(new JSONObject().put("id","tmdb://"+i)))
                    .put("duration",180000).put("year",2026).put("audienceRating",7.5)
                    .put("summary","An example film").put("addedAt",100+i)
                    .put("Media",new JSONArray().put(new JSONObject().put("height",2160).put("audioCodec","eac3")
                            .put("audioChannels",6).put("Part",new JSONArray().put(new JSONObject().put("Stream",unused)))));
            recent.put(film);
            if(i<=12)resume.put(film.put("viewOffset",i==1?0:60000).put("lastViewedAt",1000+i)
                    .put("type","episode").put("grandparentTitle","Series "+i).put("grandparentRatingKey","series-"+i)
                    .put("parentIndex",1).put("index",3));
        }
        JSONArray hubs=new JSONArray()
                .put(new JSONObject().put("hubIdentifier","home.continue").put("Metadata",resume))
                .put(new JSONObject().put("hubIdentifier","home.movies.recent").put("Metadata",recent))
                .put(new JSONObject().put("hubIdentifier","ignored").put("Metadata",recent));
        String old=new JSONObject().put("MediaContainer",new JSONObject().put("Hub",hubs)).toString();
        List<PlexClient.Film> expected=PlexClient.parseHubs(new JSONObject(old));
        String compact=VelaHomeRows.cache(expected);
        require(expected.size()==24&&!compact.contains("discarded-stream-metadata")&&compact.length()<old.length()/4,
                "Saving the whole response or unused media details");
        for(String body:Arrays.asList(old,compact)){
            List<PlexClient.Film> actual=VelaHomeRows.restore(body,false);
            require(actual.size()==expected.size(),"Home rows changed size while cached");
            for(int i=0;i<actual.size();i++){
                PlexClient.Film f=actual.get(i),e=expected.get(i);
                require(f.key.equals(e.key)&&f.seriesKey.equals(e.seriesKey)&&f.type.equals(e.type)
                        &&f.title.equals(e.title)&&f.detailTitle.equals(e.detailTitle)&&f.episodeLabel.equals(e.episodeLabel)
                        &&f.summary.equals(e.summary)&&f.section.equals(e.section)&&f.meta.equals(e.meta)
                        &&f.homeRating==e.homeRating&&f.videoQuality.equals(e.videoQuality)&&f.audioFormat.equals(e.audioFormat)
                        &&f.art.equals(e.art)&&f.thumb.equals(e.thumb)&&f.logo.equals(e.logo)
                        &&f.continuing==e.continuing&&f.recentlyAdded==e.recentlyAdded&&f.nextEpisode==e.nextEpisode
                        &&f.progress==e.progress&&f.remainingMs()==e.remainingMs()&&f.lastPlayedMs==e.lastPlayedMs
                        &&f.addedAtMs==e.addedAtMs&&f.externalIds.equals(e.externalIds),"Cached card changed at "+i);
            }
        }
        require(VelaHomeRows.restore("invalid",false).isEmpty(),"Malformed cache should yield an empty Home");
        expected.get(0).summary=String.join("",Collections.nCopies(150,unused));
        String bounded=VelaHomeRows.cache(expected);
        require(bounded.length()<=VelaHomeRows.CACHE_CHARS&&VelaHomeRows.restore(bounded,false).size()==23,
                "A single oversized title should not evict the other cards");
        System.out.println("Plex synthetic Home cache (24 cards): "+old.length()+" -> "+compact.length()+" chars");
    }
}
