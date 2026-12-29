package tv.vela.launcher;

import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.net.*;
import javax.net.ssl.*;
import java.security.cert.Certificate;
import java.lang.reflect.*;
import java.util.*;
import org.json.*;

/** Clean emulator only, with an isolated Plex HTTP transport and native remote interaction. */
public final class AndroidCatalogFiltersTest extends Instrumentation {
    private HomeActivity activity;private CinemaHomeView home;private volatile String lastSort="";private volatile int metaReads;
    private volatile boolean shortPages;
    private volatile int failCatalog=-1,failChoice=-1,childOffset=-1,failChildren=-1;
    private void check(boolean b,String why){if(!b)throw new AssertionError(why);}
    private Object field(Object o,String n)throws Exception{if(o instanceof ScreenActivity)o=((ScreenActivity)o).screen;for(Class<?> type=o.getClass();type!=null;type=type.getSuperclass())try{Field f=type.getDeclaredField(n);f.setAccessible(true);return f.get(o);}catch(NoSuchFieldException next){}throw new NoSuchFieldException(n);}
    private void ui(Runnable r){runOnMainSync(r);waitForIdleSync();}
    private interface Ready{boolean ready()throws Exception;}
    private void await(Ready r,String why)throws Exception{long end=SystemClock.uptimeMillis()+20000;while(SystemClock.uptimeMillis()<end){boolean[] ok={false};ui(()->{try{ok[0]=r.ready();}catch(Exception e){throw new RuntimeException(e);}});if(ok[0])return;Thread.sleep(60);}throw new AssertionError(why);}
    private void key(int code){sendKeyDownUpSync(code);waitForIdleSync();}
    private void press(View view){ui(()->view.requestFocus());key(KeyEvent.KEYCODE_DPAD_CENTER);}
    private PlexClient.LibraryPage page()throws Exception{return (PlexClient.LibraryPage)field(home,"catalogPage");}
    private void loaded()throws Exception{await(()->!(Boolean)field(home,"catalogLoading")&&page()!=null,"Catalog did not load");}
    private CatalogFilterSheet sheet()throws Exception{return (CatalogFilterSheet)field(home,"filterSheet");}
    private void open(boolean sort)throws Exception{press((View)field(home,sort?"catalogSort":"catalogFilter"));await(()->sheet()!=null&&field(sheet(),"options")!=null&&!((Boolean)field(sheet(),"loading")),"Filter metadata missing");}
    private void pick(int index)throws Exception{ListView list=(ListView)field(sheet(),"list");ui(()->{list.requestFocus();list.setSelection(index);});key(KeyEvent.KEYCODE_DPAD_CENTER);}
    private void facet(String id)throws Exception{CatalogFilters.Options o=(CatalogFilters.Options)field(sheet(),"options");int index=-1;for(int i=0;i<o.facets.size();i++)if(o.facets.get(i).id.equals(id))index=i;check(index>=0,"Native server facet missing: "+id);pick(index);await(()->field(sheet(),"choices")!=null&&!((Boolean)field(sheet(),"loading")),"Facet values missing");}
    private void chooseValue(String value)throws Exception{CatalogFilters.Choices values=(CatalogFilters.Choices)field(sheet(),"choices");int index=-1;for(int i=0;i<values.items.size();i++)if(values.items.get(i).value.equals(value))index=i;check(index>=0,"Choice missing");pick(index);}
    private void apply()throws Exception{press((View)field(sheet(),"apply"));await(()->sheet()==null,"Apply did not close");loaded();}
    private void browse(int category)throws Exception{ui(()->{try{Method m=home.getClass().getDeclaredMethod("changeFilter",int.class);m.setAccessible(true);m.invoke(home,category);}catch(Exception e){throw new RuntimeException(e);}});loaded();}
    private void choicePage(String button)throws Exception{
        press((View)field(sheet(),button));
        await(()->!(Boolean)field(sheet(),"loading"),"Filter page did not finish");
    }
    private int choiceOffset()throws Exception{return ((CatalogFilters.Choices)field(sheet(),"choices")).offset;}
    private void catalogPage(String button)throws Exception{press((View)field(home,button));loaded();}
    private View detailAction(String title)throws Exception{
        VelaContentDetails details=(VelaContentDetails)field(home,"detailSheet");
        if(details!=null)for(int i=0;i<details.actions.getChildCount();i++){
            View row=details.actions.getChildAt(i);
            if(title.contentEquals(Objects.toString(row.getContentDescription(),"")))return row;
        }
        return null;
    }
    private void childAction(String english)throws Exception{
        String title=L10n.text(english);
        await(()->detailAction(title)!=null,"Missing detail action "+english);press(detailAction(title));
    }
    private void shortChildPages()throws Exception{
        browse(2);press((View)field(home,"detailsButton"));childAction("Seasons");
        childAction("Next ›");childAction("Next ›");childAction("‹ Previous");
        await(()->detailAction(L10n.text("Next ›"))!=null,"Previous season page did not finish");
        check(childOffset==7,"Previous on short season pages returned "+childOffset+" instead of 7");
        childAction("Next ›");failChildren=7;childAction("‹ Previous");childAction("Retry");
        await(()->detailAction(L10n.text("Next ›"))!=null,"Season retry did not finish");
        check(childOffset==7,"Retry skipped a short season page");
        childAction("‹ Previous");
        await(()->detailAction(L10n.text("Next ›"))!=null,"First season page did not finish");
        check(childOffset==0&&detailAction(L10n.text("‹ Previous"))==null,"Season history continued past first page");
        childAction("Next ›");
        await(()->detailAction("Season 8")!=null,"Missing season on the second page");press(detailAction("Season 8"));
        await(()->detailAction(L10n.text("Next ›"))!=null,"Episodes did not load");
        check(childOffset==0&&detailAction(L10n.text("‹ Previous"))==null,"Episodes inherited season page history");
        childAction("Next ›");childAction("Next ›");childAction("‹ Previous");
        await(()->detailAction(L10n.text("Next ›"))!=null,"Previous episode page did not finish");
        check(childOffset==10,"Previous on short episode pages did not return to the second page");
        key(KeyEvent.KEYCODE_BACK);
    }
    private void capture(String name)throws Exception{
        waitForIdleSync();Thread.sleep(320);
        android.graphics.Bitmap image=getUiAutomation().takeScreenshot();
        check(image!=null,"Missing native catalog capture");
        try(OutputStream out=new FileOutputStream(new File(getTargetContext().getExternalFilesDir(null),"catalog-preview-"+name+".png"))){
            image.compress(android.graphics.Bitmap.CompressFormat.PNG,100,out);
        }finally{image.recycle();}
    }
    private void shortPageNavigation()throws Exception{
        shortPages=true;
        browse(2);browse(1);
        View poster=(View)((List<?>)field(home,"cards")).get(1);
        ui(poster::requestFocus);
        key(KeyEvent.KEYCODE_CHANNEL_UP);loaded();
        check(page().offset==10,"CH+ failed on a partial movie page");
        key(KeyEvent.KEYCODE_PAGE_DOWN);loaded();
        check(page().offset==20,"Page Down did not advance");
        key(KeyEvent.KEYCODE_CHANNEL_DOWN);loaded();
        check(page().offset==10,"CH- did not use page history");
        key(KeyEvent.KEYCODE_PAGE_UP);loaded();
        check(page().offset==0,"Page Up did not return to first page");
        catalogPage("pageNext");catalogPage("pageNext");
        check(page().offset==20,"Short media pages did not advance by their actual size");
        catalogPage("pagePrevious");
        int mediaBack=page().offset;
        open(false);facet("country");
        key(KeyEvent.KEYCODE_CHANNEL_UP);
        await(()->!(Boolean)field(sheet(),"loading"),"Filter shortcut did not finish");
        check(choiceOffset()==7&&page().offset==mediaBack,"CH+ paged the underlying catalog");
        key(KeyEvent.KEYCODE_PAGE_UP);
        await(()->!(Boolean)field(sheet(),"loading"),"Filter shortcut did not return");
        check(choiceOffset()==0&&page().offset==mediaBack,"Page Up changed the media page");
        choicePage("next");choicePage("next");
        check(choiceOffset()==14,"Short filter pages did not advance by their actual size");
        choicePage("previous");
        int choicesBack=choiceOffset();
        check(mediaBack==10&&choicesBack==7,"Previous on short pages returned media offset "+mediaBack+
                " and filter offset "+choicesBack+"; expected 10 and 7");
        choicePage("next");
        failChoice=7;choicePage("previous");
        check(choiceOffset()==14&&((View)field(sheet(),"previous")).isEnabled(),"Failed filter request lost the displayed page");
        choicePage("previous");check(choiceOffset()==7,"Retry skipped the previous filter page");
        choicePage("previous");
        check(choiceOffset()==0&&!((View)field(sheet(),"previous")).isEnabled(),"Filter history continued past the first page");
        choicePage("next");
        EditText input=(EditText)field(sheet(),"search");ui(()->input.setText("Choice 6"));
        choicePage("find");
        check(choiceOffset()==0&&!((View)field(sheet(),"previous")).isEnabled()
                &&((CatalogFilters.Choices)field(sheet(),"choices")).total==11,"New search retained earlier filter pages");
        choicePage("next");
        CatalogFilterSheet owner=sheet();View previous=(View)field(owner,"previous");
        ui(()->{previous.performClick();owner.back();});
        facet("genre");
        check(choiceOffset()==0&&!((View)field(sheet(),"previous")).isEnabled(),"New facet retained earlier page history");
        key(KeyEvent.KEYCODE_BACK);key(KeyEvent.KEYCODE_BACK);
        catalogPage("pageNext");failCatalog=10;catalogPage("pagePrevious");
        check(page().offset==20&&(Boolean)field(home,"catalogError"),"Failed media request lost the displayed page");
        catalogPage("pageNext");check(page().offset==10,"Retry skipped the previous media page");
        catalogPage("pagePrevious");
        check(page().offset==0&&!((View)field(home,"pagePrevious")).isEnabled(),"Catalogue history continued past the first page");
        catalogPage("pageNext");browse(2);
        check(page().offset==0&&!((View)field(home,"pagePrevious")).isEnabled(),"Series inherited movie page history");
        browse(1);catalogPage("pageNext");
    }
    private void restore(SharedPreferences p,Map<String,?> values){SharedPreferences.Editor e=p.edit().clear();for(Map.Entry<String,?> v:values.entrySet()){Object x=v.getValue();if(x instanceof String)e.putString(v.getKey(),(String)x);else if(x instanceof Boolean)e.putBoolean(v.getKey(),(Boolean)x);else if(x instanceof Long)e.putLong(v.getKey(),(Long)x);else if(x instanceof Integer)e.putInt(v.getKey(),(Integer)x);else if(x instanceof Float)e.putFloat(v.getKey(),(Float)x);else if(x instanceof Set)e.putStringSet(v.getKey(),new HashSet<>((Set<String>)x));}e.commit();}
    private String data(URL url)throws Exception{
        check(url.getHost().equals("vela-fixture.invalid"),"Unexpected external network request");Uri u=Uri.parse(url.toString());String path=u.getPath();if(path.equals("/library/sections"))return "{\"MediaContainer\":{\"Directory\":[{\"key\":\"1\",\"title\":\"Películas\",\"type\":\"movie\"},{\"key\":\"2\",\"title\":\"Series\",\"type\":\"show\"}]}}";
        if(path.equals("/hubs"))return "{\"MediaContainer\":{\"Hub\":[]}}";if(path.equals("/hubs/continueWatching")||path.equals("/library/recentlyAdded"))return "{\"MediaContainer\":{\"Metadata\":[]}}";
        if(path.startsWith("/library/metadata/")&&path.endsWith("/children")){
            int start=Integer.parseInt(u.getQueryParameter("X-Plex-Container-Start"));
            if(failChildren==start){failChildren=-1;throw new IOException("Synthetic unavailable page");}
            childOffset=start;JSONArray rows=new JSONArray();boolean episodes=path.equals("/library/metadata/407/children");
            for(int i=start;i<Math.min(27,start+(episodes?10:7));i++)
                rows.put(new JSONObject().put("ratingKey",String.valueOf((episodes?500:400)+i))
                        .put("type",episodes?"episode":"season").put("title",(episodes?"Episode ":"Season ")+(i+1)));
            return new JSONObject().put("MediaContainer",new JSONObject().put("Metadata",rows).put("offset",start).put("totalSize",27)).toString();
        }
        boolean series=path.startsWith("/library/sections/2/");String base="/library/sections/"+(series?2:1)+"/",type=series?"show":"movie";int kind=series?2:1;
        if(path.equals(base+"all")&&"1".equals(u.getQueryParameter("includeMeta"))){metaReads++;check("0".equals(u.getQueryParameter("X-Plex-Container-Size")),"Filter discovery downloaded media");return "{\"MediaContainer\":{\"Metadata\":[],\"Meta\":{\"Type\":[{\"type\":\""+type+"\",\"Sort\":[{\"key\":\"addedAt\"},{\"key\":\"titleSort\"},{\"key\":\"year\"}],\"Filter\":[{\"filter\":\"genre\",\"title\":\"Genre\",\"key\":\""+base+"genre?type="+kind+"\"},{\"filter\":\"year\",\"key\":\""+base+"year?type="+kind+"\"},{\"filter\":\"country\",\"key\":\""+base+"country?type="+kind+"\"}]}]}}}";}
        if(path.equals(base+"genre")||path.equals(base+"year")||path.equals(base+"country")){
            boolean country=path.endsWith("country"),year=path.endsWith("year");
            int count=country?70:year?2:3;
            String search=u.getQueryParameter("country.query");
            List<JSONObject> matches=new ArrayList<>();
            for(int i=0;i<count;i++){
                String value=String.valueOf(year?(i==0?2020:2025):i+1),title=year?value:country?"Choice "+(i+1):new String[]{"Drama","Aventura","Comedia"}[i];
                if(search==null||title.startsWith(search))matches.add(new JSONObject().put("key",value).put("title",title));
            }
            int start=0,end=matches.size();
            JSONObject response=new JSONObject();
            if(shortPages&&country){
                start=Integer.parseInt(u.getQueryParameter("X-Plex-Container-Start"));end=Math.min(end,start+7);
                if(failChoice==start){failChoice=-1;throw new IOException("Synthetic unavailable page");}
                response.put("offset",start).put("totalSize",matches.size());
            }
            return new JSONObject().put("MediaContainer",response.put("Directory",new JSONArray(matches.subList(start,end)))).toString();
        }
        if(path.equals(base+"all")){check(String.valueOf(kind).equals(u.getQueryParameter("type")),"Catalog type mixed movies/series");check("24".equals(u.getQueryParameter("X-Plex-Container-Size")),"Unbounded catalog request");int offset=Integer.parseInt(u.getQueryParameter("X-Plex-Container-Start"));if(failCatalog==offset){failCatalog=-1;throw new IOException("Synthetic unavailable page");}lastSort=u.getQueryParameter("sort");List<JSONObject> items=new ArrayList<>();for(int i=0;i<(series?8:30);i++){String genre=u.getQueryParameter("genre"),year=u.getQueryParameter("year");if("empty-preview".equals(u.getQueryParameter("title")))continue;if(genre!=null&&!Arrays.asList(genre.split(",")).contains(String.valueOf(i%3+1)))continue;if(year!=null&&!year.equals(String.valueOf(i<15?2020:2025)))continue;items.add(new JSONObject().put("ratingKey",String.valueOf((series?200:100)+i)).put("type",type).put("title",(series?"Serie ":"Película ")+(char)('A'+(29-i)%26)+String.format(Locale.ROOT,"%02d",i)).put("duration",600000).put("addedAt",100000-i).put("year",i<15?2020:2025));}if(lastSort.startsWith("titleSort"))items.sort((a,b)->a.optString("title").compareTo(b.optString("title")));if(lastSort.startsWith("titleSort:desc"))Collections.reverse(items);JSONArray page=new JSONArray();for(int i=offset;i<Math.min(items.size(),offset+(shortPages?10:24));i++)page.put(items.get(i));return new JSONObject().put("MediaContainer",new JSONObject().put("offset",offset).put("totalSize",items.size()).put("Metadata",page)).toString();}
        return "{}";
    }
    private final class FakeHttps extends HttpsURLConnection {
        String body;FakeHttps(URL url){super(url);}public void connect(){}public void disconnect(){}public boolean usingProxy(){return false;}public String getCipherSuite(){return "fixture";}public Certificate[] getLocalCertificates(){return null;}public Certificate[] getServerCertificates(){return null;}
        public int getResponseCode()throws IOException{if(body==null){check(getRequestMethod().equals("GET"),"Filtering wrote to the server");check("fixture-session".equals(getRequestProperty("X-Plex-Token")),"Filter token header missing");check(!url.toString().contains("fixture-session"),"Filter token leaked into URL");try{body=data(url);}catch(Exception e){throw new IOException(e);}}return 200;}public InputStream getInputStream()throws IOException{getResponseCode();return new ByteArrayInputStream(body.getBytes(java.nio.charset.StandardCharsets.UTF_8));}
    }
    public void onCreate(Bundle b){super.onCreate(b);start();}
    public void onStart(){Context c=getTargetContext();String language=null;Bundle result=new Bundle();Map<SharedPreferences,Map<String,?>> saved=new LinkedHashMap<>();try{
        try(ParcelFileDescriptor fd=getUiAutomation().executeShellCommand("getprop ro.kernel.qemu"); InputStream input=new ParcelFileDescriptor.AutoCloseInputStream(fd)){check(input.read()=='1',"Clean emulator required");}Locale.setDefault(new Locale("es","ES"));PlexClient plex=new PlexClient(c);check(!plex.connected()&&!new JellyfinClient(c).connected(),"Refusing personal account");for(SharedPreferences p:new SharedPreferences[]{plex.prefs,JellyfinClient.prefs(c),c.getSharedPreferences("library",0),Updates.prefs(c),Personalization.prefs(c),Visuals.prefs(c),SidebarApps.prefs(c),AmbientWeather.prefs(c)})saved.put(p,new HashMap<>(p.getAll()));
        language=L10n.choice();L10n.choose(c,"es");Ui.init(c);
        URL.setURLStreamHandlerFactory(protocol->protocol.equals("https")?new URLStreamHandler(){protected URLConnection openConnection(URL url){return new FakeHttps(url);}}:null);plex.prefs.edit().putString("serverUri","https://vela-fixture.invalid").putString("serverId","fixture").putString("serverToken","fixture-session").putString("serverName","Plex Demo").commit();Updates.prefs(c).edit().putBoolean("automatic",false).commit();LibraryClient.activate(c,"Plex");Personalization.prepare(c);Personalization.complete(c);int budget=Visuals.cacheKb(c);
        activity=(HomeActivity)startActivitySync(new Intent(c,HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));home=(CinemaHomeView)field(activity,"home");
        check(field(home,"catalogControls")==null&&((android.view.ViewGroup)field(home,"pager")).getChildCount()==0,
                "Home built catalogue actions before opening a library");
        browse(1);
        check(field(home,"catalogControls")!=null,"Missing catalogue actions on first use");
        check(lastSort.startsWith("addedAt:desc")&&page().total==30,"Movies did not default to latest additions");press((View)field(home,"pageNext"));loaded();check(page().offset==24,"Next page did not advance");
        open(false);
        String longTitle=String.join("",Collections.nCopies(105,"a"));
        EditText titleInput=(EditText)field(sheet(),"search");
        ui(()->titleInput.setText(longTitle));facet("genre");key(KeyEvent.KEYCODE_BACK);
        check(titleInput.getText().toString().equals(longTitle),"Browsing a filter truncated the title query to the facet search limit");
        CatalogFilterSheet current=sheet();
        ListView facets=(ListView)field(current,"list");
        ui(()->{facets.performItemClick(null,0,0);current.back();});
        check(((View)field(current,"apply")).isEnabled(),"Returning while choices load disabled Apply");
        ui(()->titleInput.setText(""));key(KeyEvent.KEYCODE_BACK);
        open(false);facet("genre");chooseValue("1");apply();check(page().offset==0&&page().total==10,"Filter applied only to current page or failed to reset offset");boolean oldPageItem=false;for(PlexClient.Film f:page().films){int i=Integer.parseInt(f.key)-100;check(i%3==0,"Genre filter ignored by query");if(i>=24)oldPageItem=true;}check(oldPageItem,"Filter did not reach titles outside previous page");
        open(false);facet("genre");chooseValue("2");apply();check(page().total==20,"Multiple values did not combine within a field");open(false);facet("year");chooseValue("2025");apply();check(page().total==10,"Year and genre did not combine across fields");int count=((CatalogFilters.Query)field(home,"catalogQuery")).count();
        open(false);facet("country");CatalogFilters.Choices choices=(CatalogFilters.Choices)field(sheet(),"choices");check(choices.items.size()==24&&choices.total==70&&((ListView)field(sheet(),"list")).getChildCount()<12,"Choice list did not bound/recycle text rows");press((View)field(sheet(),"next"));await(()->!((Boolean)field(sheet(),"loading"))&&((CatalogFilters.Choices)field(sheet(),"choices")).offset==24,"Choice paging failed");chooseValue("25");key(KeyEvent.KEYCODE_BACK);check(sheet()!=null,"Back from choices closed the whole sheet");key(KeyEvent.KEYCODE_BACK);check(sheet()==null&&((CatalogFilters.Query)field(home,"catalogQuery")).count()==count,"Cancel saved draft filters");
        browse(2);check(page().total==8&&((CatalogFilters.Query)field(home,"catalogQuery")).count()==0&&lastSort.startsWith("addedAt:desc"),"Series inherited movie filters or wrong default order");browse(1);check(page().total==10&&((CatalogFilters.Query)field(home,"catalogQuery")).count()==count,"Movie query was lost after browsing series");
        open(true);pick(3);loaded();check(lastSort.startsWith("titleSort:asc")&&page().offset==0,"Native sort selection did not reach server");
        open(false);
        ListView filters=(ListView)field(sheet(),"list");ui(()->{filters.requestFocus();filters.setSelection(1);});
        key(KeyEvent.KEYCODE_DPAD_RIGHT);check(((View)field(sheet(),"apply")).hasFocus(),"Right cannot reach Apply");
        key(KeyEvent.KEYCODE_DPAD_LEFT);check(filters.hasFocus()&&filters.getSelectedItemPosition()==1,"Left lost the selected filter");
        capture("filters");
        EditText empty=(EditText)field(sheet(),"search");
        ui(()->empty.setText("empty-preview"));apply();
        check(page().films.isEmpty(),"Empty title query did not clear the page");
        TextView clear=(TextView)field(home,"play");capture("empty");
        check(clear.getText().toString().equals(L10n.text("Clear filters")),"No recovery action on empty result");
        check(clear.hasFocus(),"Empty page did not focus the recovery action");
        key(KeyEvent.KEYCODE_DPAD_CENTER);loaded();
        check(page().total==30&&lastSort.startsWith("titleSort:asc"),"Clearing filters lost sort or retained filter");
        open(false);press((View)field(sheet(),"reset"));loaded();check(page().total==30&&page().offset==0&&lastSort.startsWith("addedAt:desc"),"Reset did not restore latest unfiltered movies");int reads=metaReads;press((View)field(home,"pageNext"));loaded();check(metaReads==reads&&Visuals.cacheKb(c)==budget,"Paging reloaded filter metadata or expanded image cache");
        shortChildPages();shortPageNavigation();
        open(false);SettingsActivity settings=(SettingsActivity)startActivitySync(new Intent(c,SettingsActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));await(()->field(home,"filterSheet")==null,"Background home retained filter rows or work");plex.prefs.edit().putString("serverId","second-fixture").commit();
        ui(()->settings.finish());await(()->(Boolean)field(home,"active"),"Home did not resume after filter release");
        loaded();check(page().offset==0&&!((View)field(home,"pagePrevious")).isEnabled(),"New server inherited the old server's page history");
        result.putString("result","PASS native remote Plex server-advertised filters, default latest movie/series order, global AND/OR queries, page reset and persistence, independent movie/series state, cancel drafts, native sorting, bounded/recycled choice pages, short media, filter, season and episode pages with backward navigation and retries, fresh history after changing search, facet, section or server, metadata loaded only on demand and unchanged image budget. Simulated HTTPS; no personal account contacted.");
    }catch(Throwable e){result.putString("error",android.util.Log.getStackTraceString(e));}finally{if(activity!=null)ui(()->activity.finish());for(Map.Entry<SharedPreferences,Map<String,?>> e:saved.entrySet())restore(e.getKey(),e.getValue());if(language!=null)L10n.choose(c,language);}finish(result.containsKey("error")?1:-1,result);}
}
