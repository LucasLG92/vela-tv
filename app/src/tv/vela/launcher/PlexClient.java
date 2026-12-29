package tv.vela.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Plex library and explicit per-item watched actions. Credentials stay in private app storage, never in the APK or logs. */
class PlexClient {
    static final String PRODUCT = "Vela";
    final SharedPreferences prefs;
    PlexClient(Context context) {
        prefs = VelaAccountScope.prefs(context,"plex");
        if (!prefs.contains("client")) prefs.edit().putString("client", UUID.randomUUID().toString()).commit();
    }
    String name() { return prefs.getString("serverName", "Plex"); }
    boolean connected() { return !prefs.getString("serverToken", "").isEmpty(); }
    String identity(){return prefs.getString("serverId","")+":"+profileKey(prefs.getString("serverToken",""));}
    String clientId() { return prefs.getString("client", ""); }
    static String profileKey(String token) {
        if(token.isEmpty())return "";
        try{return Base64.getUrlEncoder().withoutPadding().encodeToString(java.security.MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));}
        catch(java.security.NoSuchAlgorithmException impossible){throw new IllegalStateException(impossible);}
    }
    byte[] avatarImage(String accountToken) throws Exception {
        if(accountToken.isEmpty())throw new IOException("Perfil no disponible.");
        JSONObject user=new JSONObject(new String(bytes("https://plex.tv/api/v2/user",accountToken,null,10000,256*1024),StandardCharsets.UTF_8));
        URL address=new URL(user.optString("thumb"));
        // The avatar and each redirect are public image requests; never forward Plex credentials.
        for(int redirects=0;redirects<4;redirects++){
            if(!avatarAllowed(address.toString()))throw new IOException("Origen de avatar no admitido.");
            HttpURLConnection connection=(HttpURLConnection)address.openConnection();
            connection.setInstanceFollowRedirects(false);connection.setConnectTimeout(8000);connection.setReadTimeout(8000);
            connection.setRequestProperty("Accept","image/*");
            try{
                int status=connection.getResponseCode();
                if(status==301||status==302||status==303||status==307||status==308){String next=connection.getHeaderField("Location");if(next==null)throw new IOException("Avatar no disponible.");address=new URL(address,next);continue;}
                String type=connection.getContentType();
                if(status!=200||type==null||!type.toLowerCase(Locale.ROOT).startsWith("image/"))throw new IOException("Avatar no disponible.");
                try(InputStream in=connection.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
                    byte[] buffer=new byte[4096];int count;
                    while((count=in.read(buffer))!=-1){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();if(out.size()+count>1024*1024)throw new IOException("Avatar demasiado grande.");out.write(buffer,0,count);}
                    return out.toByteArray();
                }
            }finally{connection.disconnect();}
        }
        throw new IOException("Demasiadas redirecciones de avatar.");
    }
    static boolean avatarAllowed(String value) {
        try{URL url=new URL(value);String host=url.getHost().toLowerCase(Locale.ROOT);
            return url.getProtocol().equals("https")&&url.getUserInfo()==null&&(url.getPort()==-1||url.getPort()==443)
                    &&(host.equals("plex.tv")||host.endsWith(".plex.tv")||host.equals("plexusercontent.com")||host.endsWith(".plexusercontent.com")||host.equals("gravatar.com")||host.endsWith(".gravatar.com"));
        }catch(MalformedURLException e){return false;}
    }
    void disconnect() {
        String client = clientId();
        prefs.edit().clear().putString("client", client).commit();
    }
    JSONObject createPin() throws Exception {
        return new JSONObject(request("https://plex.tv/api/v2/pins", "", "strong=false", 15000));
    }
    boolean checkPin(long id, String code) throws Exception {
        JSONObject pin = new JSONObject(request("https://plex.tv/api/v2/pins/" + id + "?code=" + encode(code), "", null, 10000));
        String token = pin.optString("authToken", "");
        if (token.isEmpty() || token.equals("null")) return false;
        return prefs.edit().putString("accountToken", token).commit();
    }
    static final class Server {
        String name, id, token;
        final List<String> urls = new ArrayList<>();
    }
    List<Server> servers() throws Exception {
        JSONArray resources = new JSONArray(request("https://plex.tv/api/v2/resources?includeHttps=1&includeRelay=1",
                prefs.getString("accountToken", ""), null, 15000));
        List<Server> servers = new ArrayList<>();
        for (int i = 0; i < resources.length(); i++) {
            JSONObject item = resources.getJSONObject(i);
            if (!item.optString("provides").contains("server")) continue;
            Server server = new Server();
            server.name = item.optString("name", "Plex");
            server.id = item.optString("clientIdentifier");
            server.token = item.optString("accessToken");
            JSONArray connections = item.optJSONArray("connections");
            if (connections != null) for (int pass = 0; pass < 2; pass++) {
                for (int j = 0; j < connections.length(); j++) {
                    JSONObject connection = connections.getJSONObject(j);
                    String uri = connection.optString("uri");
                    if (uri.startsWith("https://") && connection.optBoolean("local") == (pass == 0)) server.urls.add(uri);
                }
            }
            if (!server.token.isEmpty() && !server.urls.isEmpty()) servers.add(server);
        }
        return servers;
    }
    void select(Server server) throws Exception {
        for (String url : server.urls) {
            try {
                request(url + "/identity", server.token, null, 4000);
                if (!prefs.edit().putString("serverUri", trimSlash(url)).putString("serverToken", server.token)
                        .putString("serverId", server.id).putString("serverName", server.name)
                        .remove("libraryCache").remove("libraryAt").commit()) {
                    throw new IOException(Ui.problem("Could not save the connection.","No se ha podido guardar la conexión."));
                }
                return;
            } catch (IOException ignored) {}
        }
        throw new IOException(Ui.problem("Could not connect securely. Check that the server is on.","No se ha podido conectar de forma segura. Comprueba que el servidor esté encendido."));
    }
    static final class Film implements Cloneable {
        String detailTitle="";
        String key, title, summary, thumb, art, meta, type;
        String logo = "";
        String provider = "Plex", intent;
        String packageName = "com.plexapp.android", episodeLabel = "";
        String section = "Tu biblioteca";
        float progress = -1,thumbAspect;
        long durationMs,positionMs=-1,lastPlayedMs,addedAtMs;double homeRating;
        boolean continuing,tvSource,landscape,recentlyAdded,nextEpisode;
        String seriesKey="",videoQuality="",audioFormat="",genres="";
        void genres(JSONArray values){
            if(values==null)return;
            for(int i=0;i<Math.min(3,values.length());i++){
                JSONObject entry=values.optJSONObject(i);
                String genre=entry!=null?entry.optString("tag"):values.optString(i,"");
                if(!genre.isEmpty()&&genre.length()<=48)genres+= (genres.isEmpty()?"":" · ")+genre;
            }
        }
        void formats(int height,String resolution,String codec,int channels){
            if(height>=2000||"4k".equalsIgnoreCase(resolution)||"2160".equals(resolution))videoQuality="4K";
            else if(height>=1000||"1080".equals(resolution))videoQuality="1080p";
            else if(height>=700||"720".equals(resolution))videoQuality="720p";
            String audio;
            switch(codec.toLowerCase(java.util.Locale.ROOT)){
                case "eac3":audio="Dolby Digital+";break;
                case "ac3":audio="Dolby Digital";break;
                case "truehd":audio="TrueHD";break;
                case "dca":case "dts":audio="DTS";break;
                case "aac":case "flac":case "opus":case "mp3":audio=codec.toUpperCase(java.util.Locale.ROOT);break;
                default:audio="";
            }
            audioFormat=audio+(channels==6?" 5.1":channels==8?" 7.1":"");
            audioFormat=audioFormat.trim();
        }
        Film alternative;
        final Map<String,String> externalIds=new LinkedHashMap<>();
        // Provider IDs are populated while parsing. Row cards share that metadata.
        Film withAlternative(Film other){
            try{
                Film card=(Film)super.clone();
                card.alternative=other;
                return card;
            }catch(CloneNotSupportedException impossible){
                throw new AssertionError(impossible);
            }
        }
        void addExternalId(String uri) {
            int end=uri.indexOf("://");
            if(end<0)return;
            addExternalId(uri.substring(0,end),uri.substring(end+3));
        }
        static boolean validIdPart(String value,int limit){
            if(value==null||value.isEmpty()||value.length()>limit)return false;
            for(int i=0;i<value.length();i++){
                char ch=value.charAt(i);
                if(!((ch>='0'&&ch<='9')||(ch>='a'&&ch<='z')||(ch>='A'&&ch<='Z')||ch=='_'||ch=='-'))return false;
            }
            return true;
        }
        void addExternalId(String source,String value){
            if(!("tmdb".equals(source)||"imdb".equals(source)||"tvdb".equals(source))||!validIdPart(value,40))return;
            String previous=externalIds.get(source);
            // A contradictory pair from one source cannot identify this item reliably.
            externalIds.put(source,previous==null||previous.equals(value)?value:"");
        }
        long remainingMs(){return durationMs>0&&positionMs>=0&&positionMs<durationMs?durationMs-positionMs:-1;}
    }
    static final int PAGE_SIZE = 24;
    static final class Section {
        final String key, title, type;
        Section(String key,String title,String type){this.key=key;this.title=title;this.type=type;}
    }
    static final class LibraryPage {
        final List<Film> films;
        final int offset,total,received;
        LibraryPage(List<Film> films,int offset,int total,int received){this.films=films;this.offset=offset;this.total=total;this.received=received;}
        boolean hasNext(){return received>0&&(total<0?received==PAGE_SIZE:(long)offset+received<total);}
        int nextOffset(){return offset+received;}
    }
    List<Section> sections() throws Exception {
        return parseSections(new JSONObject(request(prefs.getString("serverUri","")+"/library/sections",
                prefs.getString("serverToken",""),null,15000)));
    }
    static List<Section> parseSections(JSONObject root) {
        List<Section> result=new ArrayList<>();Set<String> seen=new HashSet<>();
        JSONObject container=root.optJSONObject("MediaContainer");
        JSONArray sections=container==null?null:container.optJSONArray("Directory");
        for(int i=0;sections!=null&&i<sections.length();i++){
            JSONObject item=sections.optJSONObject(i);if(item==null)continue;
            String key=item.optString("key"),type=item.optString("type");
            if(key.matches("[0-9]+")&&(type.equals("movie")||type.equals("show"))&&seen.add(key))
                result.add(new Section(key,item.optString("title",type),type));
        }
        return result;
    }
    LibraryPage page(Section section,int offset)throws Exception{return page(section,offset,new CatalogFilters.Query());}
    LibraryPage page(Section section,int offset,CatalogFilters.Query query)throws Exception{return parsePage(catalogJson(CatalogFilters.plexPath(section,offset,query),4*1024*1024),offset);}
    LibraryPage search(String query,String type,int offset)throws Exception{
        if(query.isEmpty()||query.length()>80||offset<0||offset>24000||!(type.equals("movie")||type.equals("show")))throw new IOException("Invalid search");
        String path="/library/all?type="+(type.equals("show")?2:1)+"&title="+CatalogFilters.encode(query)+"&sort=titleSort:asc&includeExternalMetadata=0&X-Plex-Container-Start="+offset+"&X-Plex-Container-Size="+PAGE_SIZE;
        return parsePage(catalogJson(path,2*1024*1024),offset);
    }
    List<Film> homeRow(String row)throws Exception{
        String path=CatalogFilters.plexPath(new Section("0","",VelaHomeRows.type(row)),0,VelaHomeRows.query(row,false));
        path="/library/all"+path.substring(path.indexOf('?'))+"&includeGuids=1";
        path=path.replace("X-Plex-Container-Size="+PAGE_SIZE,"X-Plex-Container-Size="+VelaHomeRows.LIMIT);
        return VelaHomeRows.merge(row,parseChildren(catalogJson(path,1024*1024),0,VelaHomeRows.LIMIT).films,Collections.emptyList());
    }
    private JSONObject catalogJson(String path,int limit)throws Exception{return catalogJson(prefs.getAll(),path,limit);}
    private JSONObject catalogJson(Map<String,?> values,String path,int limit)throws Exception{String base=(String)values.get("serverUri"),token=(String)values.get("serverToken");if(base==null||token==null||token.isEmpty())throw new IOException("Plex not linked");return new JSONObject(new String(bytes(base+path,token,null,12000,limit),StandardCharsets.UTF_8));}
    CatalogFilters.Options filters(Section section)throws Exception{if(!section.key.matches("[0-9]+"))throw new IOException("Invalid section");return CatalogFilters.plexOptions(catalogJson("/library/sections/"+section.key+"/all?includeMeta=1&includeAdvanced=1&X-Plex-Container-Start=0&X-Plex-Container-Size=0",1024*1024),section);}
    CatalogFilters.Choices choices(Section section,CatalogFilters.Facet facet,int offset,String search)throws Exception{
        if(!facet.fixed.isEmpty()||facet.path.isEmpty())return CatalogFilters.slice(facet.fixed,offset,search);String route=CatalogFilters.safePlexFacet(facet.path,section);if(route.isEmpty()||!CatalogFilters.field(facet.id)||offset<0||search.length()>80)throw new IOException("Invalid filter options");
        String path=route+(route.contains("?")?"&":"?")+"X-Plex-Container-Start="+offset+"&X-Plex-Container-Size="+CatalogFilters.CHOICES;if(!search.isEmpty())path+="&"+CatalogFilters.encode(facet.id+".query")+"="+CatalogFilters.encode(search);return CatalogFilters.plexChoices(catalogJson(path,512*1024),offset,search);
    }
    static LibraryPage parsePage(JSONObject root,int offset) throws Exception {
        JSONObject container=root.optJSONObject("MediaContainer");
        if(container==null||container.optInt("offset",offset)!=offset)throw new IOException(Ui.problem("Page unavailable.","Página no disponible."));
        JSONArray metadata=container.optJSONArray("Metadata");int received=metadata==null?0:metadata.length();
        if(received>PAGE_SIZE)throw new IOException(Ui.problem("The server exceeded the page limit.","El servidor no ha respetado el límite de página."));
        int total=container.has("totalSize")?Math.max(0,container.optInt("totalSize")):-1;
        List<Film> result=new ArrayList<>();Set<String> seen=new HashSet<>();
        for(int i=0;i<received;i++){
            JSONObject item=metadata.optJSONObject(i);if(item==null)continue;
            Film film=parseFilm(item,false);
            if(film!=null&&(film.type.equals("movie")||film.type.equals("show"))&&seen.add(film.key))result.add(film);
        }
        return new LibraryPage(result,offset,total,received);
    }
    LibraryCollection.Page collectionPage(Section section,int offset)throws Exception{
        if(!section.key.matches("[0-9]{1,20}")||offset<0)throw new IOException("Invalid collection page");
        Map<String,?> session=prefs.getAll();
        String path="/library/sections/"+section.key+"/collections?X-Plex-Container-Start="+offset+"&X-Plex-Container-Size="+LibraryCollection.PAGE;
        JSONObject container=catalogJson(session,path,1024*1024).getJSONObject("MediaContainer");
        if(container.optInt("offset",offset)!=offset)throw new IOException("Invalid collection offset");
        String identity=Objects.toString(session.get("serverId"),"")+":"+profileKey((String)session.get("serverToken"));
        if(!identity.equals(identity()))throw new IOException("Library account changed");
        String account=profileKey(identity);
        JSONArray rows=container.optJSONArray("Metadata");
        int received=rows==null?0:rows.length();
        LibraryCollection.Page result=new LibraryCollection.Page(offset,received,container.optInt("totalSize",-1));
        for(int i=0;i<received;i++){
            JSONObject item=rows.optJSONObject(i);
            if(item!=null&&"collection".equals(item.optString("type"))&&item.optString("ratingKey").matches("[0-9]{1,20}")){
                result.items.add(new LibraryCollection("Plex",item.getString("ratingKey"),item.optString("title"),account));
            }
        }
        return result;
    }
    LibraryPage collectionItems(String key,int offset,int limit)throws Exception{if(!key.matches("[0-9]{1,20}")||offset<0||limit<1||limit>PAGE_SIZE)throw new IOException("Invalid collection");return parseChildren(catalogJson("/library/metadata/"+key+"/children?includeGuids=1&X-Plex-Container-Start="+offset+"&X-Plex-Container-Size="+limit,2*1024*1024),offset,limit);}
    LibraryPage children(Film parent,int offset)throws Exception{return collectionItems(parent.key,offset,PAGE_SIZE);}
    static LibraryPage parseChildren(JSONObject root,int offset,int limit)throws Exception{JSONObject c=root.getJSONObject("MediaContainer");JSONArray a=c.optJSONArray("Metadata");int received=a==null?0:a.length();if(received>limit||c.optInt("offset",offset)!=offset)throw new IOException("Child page limit");List<Film> out=new ArrayList<>();for(int i=0;i<received;i++){Film f=parseFilm(a.getJSONObject(i),false);if(f!=null)out.add(f);}return new LibraryPage(out,offset,c.has("totalSize")?Math.max(0,c.optInt("totalSize")):-1,received);}
    List<Film> library() throws Exception {
        if (!connected()) return Collections.emptyList();
        String server=identity();
        String uri=prefs.getString("serverUri",""),token=prefs.getString("serverToken","");
        JSONObject root=new JSONObject(request(uri+"/hubs?count=8&includeExternalMetadata=0&includeGuids=1",token,null,15000));
        try{mergeContinue(root,new JSONObject(request(uri+"/hubs/continueWatching?count=12&includeGuids=1",token,null,6000)));}
        catch(Exception ignored){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();}
        try{mergeRecent(root,new JSONObject(request(uri+"/library/recentlyAdded?includeExternalMetadata=0&includeGuids=1&X-Plex-Container-Start=0&X-Plex-Container-Size=24",token,null,6000)));}
        catch(Exception ignored){if(Thread.currentThread().isInterrupted())throw new InterruptedIOException();}
        List<Film> films=parseHubs(root);
        String body=VelaHomeRows.cache(films);
        if(server.equals(identity()))prefs.edit().putString("libraryCache",body).putLong("libraryAt", System.currentTimeMillis()).apply();
        return films;
    }
    List<Film> resume()throws Exception{JSONObject root=new JSONObject().put("MediaContainer",new JSONObject());mergeContinue(root,catalogJson("/hubs/continueWatching?count=12&includeGuids=1",2*1024*1024));return parseHubs(root);}
    static void mergeContinue(JSONObject root,JSONObject response) throws Exception {
        JSONObject container=response.optJSONObject("MediaContainer"),home=root.optJSONObject("MediaContainer");
        if(container==null||home==null)return;
        JSONArray metadata=container.optJSONArray("Metadata"),hubs=container.optJSONArray("Hub");
        List<JSONObject> row=new ArrayList<>();
        if(metadata!=null)addContinueItems(row,metadata);
        else if(hubs!=null){
            boolean recognized=collectContinueHubs(hubs,row);
            if(!recognized&&hubs.length()>0){
                // Older endpoints can return a single unnamed hub.
                JSONObject only=hubs.length()==1?hubs.optJSONObject(0):null;
                if(only==null||!only.optString("hubIdentifier").isEmpty()||only.optJSONArray("Metadata")==null)return;
                addContinueItems(row,only.optJSONArray("Metadata"));
            }
        }else if(container.optInt("size",-1)!=0)return;

        JSONArray merged=new JSONArray().put(new JSONObject().put("hubIdentifier","vela.continue")
                .put("Metadata",new JSONArray(row)));
        JSONArray existing=home.optJSONArray("Hub");
        for(int i=0;existing!=null&&i<existing.length();i++){
            JSONObject hub=existing.optJSONObject(i);
            if(hub!=null&&!continueHub(hub))merged.put(hub);
        }
        home.put("Hub",merged);
    }
    private static boolean continueHub(JSONObject hub){
        String id=hub.optString("hubIdentifier").toLowerCase(Locale.ROOT);
        return id.contains("continue")||id.contains("ondeck");
    }
    private static boolean collectContinueHubs(JSONArray hubs,List<JSONObject> row){
        boolean recognized=false;
        for(int i=0;i<hubs.length();i++){
            JSONObject hub=hubs.optJSONObject(i);
            if(hub==null||!continueHub(hub))continue;
            JSONArray items=hub.optJSONArray("Metadata");
            if(items!=null){
                addContinueItems(row,items);
                recognized=true;
            }else if(hub.optInt("size",-1)==0)recognized=true;
        }
        return recognized;
    }
    private static void addContinueItems(List<JSONObject> row,JSONArray items){
        for(int i=0;i<Math.min(PAGE_SIZE,items.length());i++){
            JSONObject item=items.optJSONObject(i);
            if(item==null)continue;
            String type=item.optString("type"),key=item.optString("ratingKey");
            if(key.isEmpty()||!(type.equals("movie")||type.equals("episode")||type.equals("show")))continue;
            long offset=item.optLong("viewOffset"),duration=item.optLong("duration");
            if((duration>0&&offset>=duration)||(item.optInt("viewCount")>0&&offset<=0))continue;
            String series=seriesKey(item);
            int slot=0;
            for(;slot<row.size();slot++){
                JSONObject previous=row.get(slot);
                if(key.equals(previous.optString("ratingKey"))||(!series.isEmpty()&&series.equals(seriesKey(previous))))break;
            }
            if(slot==row.size()){
                if(slot<12)row.add(item);
            }else{
                JSONObject previous=row.get(slot);
                int priority=resumePriority(item),previousPriority=resumePriority(previous);
                boolean moreRecentPlayback=priority==2&&previousPriority==2
                        &&item.optLong("lastViewedAt")>previous.optLong("lastViewedAt");
                if(priority>previousPriority||moreRecentPlayback)row.set(slot,item);
            }
        }
    }
    private static int resumePriority(JSONObject item){
        if(item.optString("type").equals("show"))return 0;
        return item.optLong("viewOffset")>0?2:1;
    }
    private static String seriesKey(JSONObject item){
        switch(item.optString("type")){
            case "episode":return item.optString("grandparentRatingKey");
            case "show":return item.optString("ratingKey");
            default:return "";
        }
    }
    static void mergeRecent(JSONObject root,JSONObject response) throws Exception {
        JSONObject container=response.optJSONObject("MediaContainer"),home=root.optJSONObject("MediaContainer");if(container==null||home==null)return;
        JSONArray metadata=container.optJSONArray("Metadata");
        if(metadata==null){
            if(container.has("Metadata")||!"0".equals(container.optString("size")))return;
            metadata=new JSONArray();
        }
        if(metadata.length()>PAGE_SIZE)throw new IOException(Ui.problem("The server exceeded the recent additions limit.","El servidor no ha respetado el límite de novedades."));
        JSONArray existing=home.optJSONArray("Hub"),merged=new JSONArray().put(new JSONObject().put("hubIdentifier","vela.recent").put("Metadata",metadata));
        // The dedicated feed replaces recent hubs, avoiding stale fallback titles after removals.
        for(int i=0;existing!=null&&i<existing.length();i++){JSONObject hub=existing.optJSONObject(i);if(hub!=null&&!recentHub(hub.optString("hubIdentifier").toLowerCase(Locale.ROOT)))merged.put(hub);}
        home.put("Hub",merged);
    }
    List<Film> cached() {
        return VelaHomeRows.restore(prefs.getString("libraryCache","[]"),false);
    }
    static List<Film> parseHubs(JSONObject root) throws Exception {
        List<Film> films = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Set<String> seriesSeen = new HashSet<>();
        boolean hasRecent=false;
        JSONObject container = root.optJSONObject("MediaContainer");
        JSONArray hubs = container == null ? null : container.optJSONArray("Hub");
        if (hubs == null) return films;
        for(int i=0;i<hubs.length();i++){JSONObject hub=hubs.optJSONObject(i);if(hub!=null&&recentHub(hub.optString("hubIdentifier").toLowerCase(Locale.ROOT)))hasRecent=true;}
        List<JSONObject> resume=new ArrayList<>();
        collectContinueHubs(hubs,resume);
        for(JSONObject item:resume)films.add(parseFilm(item,true));
        List<JSONObject> candidates=new ArrayList<>();
        for(int i=0;i<hubs.length();i++){
            JSONObject hub=hubs.optJSONObject(i);
            if(hub==null||continueHub(hub))continue;
            if(hasRecent&&!recentHub(hub.optString("hubIdentifier").toLowerCase(Locale.ROOT)))continue;
            JSONArray metadata=hub.optJSONArray("Metadata");
            for(int j=0;metadata!=null&&j<Math.min(metadata.length(),PAGE_SIZE);j++){
                JSONObject item=metadata.optJSONObject(j);
                if(item!=null)candidates.add(item);
            }
        }
        // Rank across sections before choosing one entry per series and filling the home row.
        if(hasRecent)candidates.sort((a,b)->Long.compare(b.optLong("addedAt"),a.optLong("addedAt")));
        for(JSONObject item:candidates){
            String type=item.optString("type");
            // Project a new season onto its parent series without serializing the
            // season's entire Media/Part/Stream tree, even for duplicate entries.
            boolean parentShow=hasRecent&&type.equals("season");
            String key=item.optString(parentShow?"parentRatingKey":"ratingKey");
            if(!(parentShow||type.equals("movie")||type.equals("episode")||type.equals("show"))||key.isEmpty()||!seen.add(key))continue;
            String series=parentShow?key:seriesKey(item);
            if(!series.isEmpty()&&!seriesSeen.add(series))continue;
            Film film=parseFilm(item,false,parentShow);
            film.recentlyAdded=hasRecent;
            films.add(film);
            if(films.size()==resume.size()+12)break;
        }
        return films;
    }
    private static boolean recentHub(String id){return id.equals("vela.recent")||id.endsWith(".recent")||id.contains("recentlyadded");}
    Film item(String key)throws Exception{if(!key.matches("[0-9]{1,20}"))throw new IOException("Invalid item");JSONObject root=catalogJson("/library/metadata/"+key+"?includeGuids=1",2*1024*1024);JSONObject container=root.optJSONObject("MediaContainer");JSONArray items=container==null?null:container.optJSONArray("Metadata");return items==null||items.length()!=1?null:parseFilm(items.getJSONObject(0),false);}
    private static Film parseFilm(JSONObject item,boolean resume) {
        return parseFilm(item,resume,false);
    }
    private static Film parseFilm(JSONObject item,boolean resume,boolean parentShow){
        String type=parentShow?"show":item.optString("type"),key=item.optString(parentShow?"parentRatingKey":"ratingKey");
        if(resume&&type.equals("season"))return null;
        if(key.isEmpty()||(!type.equals("movie")&&!type.equals("show")&&!type.equals("episode")&&!type.equals("season")))return null;
        Film film=new Film();film.key=key;film.type=type;film.continuing=resume;
        JSONArray variants=item.optJSONArray("Media");
        JSONObject media=variants==null?null:variants.optJSONObject(0);
        if(media!=null)film.formats(media.optInt("height"),media.optString("videoResolution"),media.optString("audioCodec"),media.optInt("audioChannels"));
        JSONArray guids=parentShow?null:item.optJSONArray("Guid"); // Season IDs do not identify their parent.
        for(int i=0;guids!=null&&i<guids.length();i++){
            JSONObject guid=guids.optJSONObject(i);
            if(guid!=null)film.addExternalId(guid.optString("id"));
        }
        film.detailTitle=item.optString(parentShow?"parentTitle":"title");
        film.title=type.equals("episode")?item.optString("grandparentTitle",film.detailTitle):film.detailTitle;
        film.genres(item.optJSONArray("Genre"));film.summary=item.optString("summary");
        film.thumb=item.optString("thumb");
        if(parentShow)film.thumb=item.optString("parentThumb",film.thumb);
        else if(type.equals("episode"))film.thumb=item.optString("grandparentThumb",film.thumb);
        film.art=item.optString("art",item.optString("grandparentArt",film.thumb));
        JSONArray artwork=item.optJSONArray("Image");
        for(int a=0;artwork!=null&&a<artwork.length();a++){
            JSONObject image=artwork.optJSONObject(a);if(image==null)continue;
            String path=image.optString("url");
            if(image.optString("type").equalsIgnoreCase("clearLogo")&&path.startsWith("/")&&!path.startsWith("//"))film.logo=path;
        }
        int year=item.optInt("year"),minutes=item.optInt("duration")/60000;
        film.meta="Plex"+(year>0?"  ·  "+year:"")+(minutes>0?"  ·  "+minutes+" min":"");
        if(type.equals("episode"))film.meta+="  ·  T"+item.optInt("parentIndex")+" E"+item.optInt("index");
        long duration=item.optLong("duration"),offset=item.optLong("viewOffset");
        film.durationMs=Math.max(0,duration);film.positionMs=item.has("viewOffset")&&!item.isNull("viewOffset")?Math.max(-1,offset):-1;
        film.seriesKey=type.equals("episode")?item.optString("grandparentRatingKey"):type.equals("season")?item.optString("parentRatingKey"):"";film.nextEpisode=resume&&type.equals("episode")&&offset<=0&&item.optInt("viewCount")==0;if(film.nextEpisode){film.positionMs=0;if(duration>0)film.progress=0;}
        long last=item.optLong("lastViewedAt");if(last>0&&last<=Long.MAX_VALUE/1000)film.lastPlayedMs=last*1000;
        long added=item.optLong("addedAt");if(added>0&&added<=Long.MAX_VALUE/1000)film.addedAtMs=added*1000;film.homeRating=VelaHomeRows.rating(item.optDouble("audienceRating",item.optDouble("rating",0)));
        if(type.equals("episode"))film.episodeLabel="T"+item.optInt("parentIndex")+" · E"+item.optInt("index");
        if(duration>0&&offset>0)film.progress=Math.min(1f,(float)offset/duration);
        film.section=resume?Ui.problem("Continue watching","Seguir viendo"):L10n.text("In your library");
        return film;
    }
    static String watchedPath(String key)throws IOException {if(key==null||!key.matches("[0-9]{1,20}"))throw new IOException("Invalid Plex item");return "/:/scrobble?identifier=com.plexapp.plugins.library&key="+key;}
    void markWatched(String key,String expectedIdentity)throws IOException {
        String path=watchedPath(key);Map<String,?> snapshot=prefs.getAll();String base=(String)snapshot.get("serverUri"),token=(String)snapshot.get("serverToken"),id=(String)snapshot.get("serverId");
        if(base==null||token==null||token.isEmpty()||id==null||!expectedIdentity.equals(id+":"+profileKey(token)))throw new IOException("Plex account changed");
        bytes(base+path,token,null,8000,64*1024,"PUT");if(expectedIdentity.equals(identity()))prefs.edit().remove("libraryCache").remove("libraryAt").commit();
    }
    String openUri(Film film){return openUri(film,true);}
    String openUri(Film film,boolean modern){
        String server=prefs.getString("serverId","");
        if(!validLink(server,film))return null;
        // Preserve the existing resume handoff. Fresh catalogue items need a library-detail route.
        return film.continuing?"plex://preplay/?metadataKey=%2Flibrary%2Fmetadata%2F"+film.key+"&server="+server:detailUri(server,film,modern);
    }
    private static boolean validLink(String server,Film film){return server!=null&&server.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,127}")&&film!=null&&film.key!=null&&film.key.matches("[0-9]{1,20}")&&Arrays.asList("movie","show","season","episode").contains(film.type);}
    /** Local metadata only: never place account tokens, addresses or titles in an app handoff. */
    static String detailUri(String server,Film film,boolean modern){
        if(!validLink(server,film))return null;
        if(!modern)return "plex://server://"+server+"/com.plexapp.plugins.library/library/metadata/"+film.key+"?autoPlay=0";
        boolean series=film.type.equals("show")||film.type.equals("season");String key=film.key;
        if(film.type.equals("season")&&film.seriesKey!=null&&film.seriesKey.matches("[0-9]{1,20}"))key=film.seriesKey;
        // Plex expects the complete metadata path encoded once as a single route segment.
        return "plex://libraries/"+server+"/unmatched/"+(series?"tv/":"")+"%2Flibrary%2Fmetadata%2F"+key;
    }
    static boolean modernLinks(String version){
        if(version==null)return true;java.util.regex.Matcher year=java.util.regex.Pattern.compile("^([0-9]{4})\\.").matcher(version);
        return year.find()?Integer.parseInt(year.group(1))>=2025:!version.matches("^[0-9]{1,2}\\..*");
    }
    void writeImage(String path,int width,int height,boolean transparent,OutputStream output)throws IOException {
        if (!connected() || path == null || !path.startsWith("/") || path.startsWith("//")) throw new IOException("Imagen no disponible.");
        String url = prefs.getString("serverUri", "") + "/photo/:/transcode?width=" + width + "&height=" + height
                + "&minSize="+(transparent?"0":"1")+"&upscale=0"+(transparent?"&format=png":"")+"&url=" + encode(path);
        transfer(url,prefs.getString("serverToken",""),null,12000,4*1024*1024,"GET",output);
    }
    private String request(String url, String token, String body, int timeout) throws IOException {
        return new String(bytes(url, token, body, timeout, 4 * 1024 * 1024), StandardCharsets.UTF_8);
    }
    private byte[] bytes(String url,String token,String body,int timeout,int limit)throws IOException{return bytes(url,token,body,timeout,limit,body==null?"GET":"POST");}
    private byte[] bytes(String url, String token, String body, int timeout, int limit,String method) throws IOException {
        ByteArrayOutputStream result=new ByteArrayOutputStream();
        transfer(url,token,body,timeout,limit,method,result);
        return result.toByteArray();
    }
    private void transfer(String url,String token,String body,int timeout,int limit,String method,OutputStream output)throws IOException {
        URL address = new URL(url);
        if (!address.getProtocol().equals("https")) throw new IOException(Ui.problem("The connection must use HTTPS.","La conexión debe usar HTTPS."));
        HttpURLConnection connection = (HttpURLConnection) address.openConnection();
        connection.setInstanceFollowRedirects(false);
        connection.setConnectTimeout(timeout); connection.setReadTimeout(timeout);
        connection.setRequestProperty("Accept", "application/json");
        connection.setRequestProperty("X-Plex-Client-Identifier", clientId());
        connection.setRequestProperty("X-Plex-Product", PRODUCT);
        connection.setRequestProperty("X-Plex-Version", "1.0.0");
        connection.setRequestProperty("X-Plex-Platform", "Android");
        connection.setRequestProperty("Accept-Language",Ui.apiLanguage());connection.setRequestProperty("X-Plex-Language",Ui.apiLanguage());
        if (!token.isEmpty()) connection.setRequestProperty("X-Plex-Token", token);
        try {
            connection.setRequestMethod(method);
            if (body != null) {
                connection.setRequestMethod("POST"); connection.setDoOutput(true);
                connection.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
                try (OutputStream out = connection.getOutputStream()) { out.write(body.getBytes(StandardCharsets.UTF_8)); }
            }
            int status = connection.getResponseCode();
            if (status == 401) throw new IOException(Ui.problem("Your Plex session has expired. Connect again.","La sesión de Plex ha caducado. Vuelve a vincularla."));
            if (status != 200 && status != 201 && status != 204) throw new IOException(Ui.problem("Plex is unavailable (","Plex no está disponible (") + status + ").");
            if(status==204)return;
            try(InputStream in=connection.getInputStream()){
                BoundedResponse.copy(in,output,limit,0,"La respuesta de Plex es demasiado grande.");
            }
        } finally { connection.disconnect(); }
    }
    private static String trimSlash(String value) { return value.endsWith("/") ? value.substring(0, value.length() - 1) : value; }
    static String encode(String value) { return Uri.encode(value); }
}
