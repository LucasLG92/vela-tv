package tv.vela.launcher;

import android.app.*;
import android.content.*;
import android.graphics.*;
import android.os.*;
import android.speech.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.io.*;
import java.lang.reflect.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Native, account-free Home integration: real feed routes, profile choices, focus and motion. */
public final class AndroidHomePersonalizationTest extends Instrumentation {
    private Context context;private HomeActivity activity;private CinemaHomeView home;
    private String previousMode;private String profile,previous,phase="setup";private JSONArray catalog;private final Bundle result=new Bundle();
    private final AtomicInteger delayedArtRequests=new AtomicInteger();private final AtomicInteger rowRequests=new AtomicInteger();private boolean overrun;private final AtomicInteger jellyfinRequests=new AtomicInteger(),resumeRequests=new AtomicInteger();private Bundle args;
    static void check(boolean value,String why){if(!value)throw new AssertionError(why);}
    Object field(Object target,String name)throws Exception{for(Class<?> c=target.getClass();c!=null;c=c.getSuperclass())try{Field f=c.getDeclaredField(name);f.setAccessible(true);return f.get(target);}catch(NoSuchFieldException ignored){}throw new NoSuchFieldException(name);}
    void ui(Runnable r){runOnMainSync(r);waitForIdleSync();}
    interface Ready{boolean get()throws Exception;}
    void await(Ready ready)throws Exception{long end=SystemClock.elapsedRealtime()+22000;while(SystemClock.elapsedRealtime()<end){waitForIdleSync();if(ready.get())return;Thread.sleep(60);}throw new AssertionError("Timeout: "+phase);}
    void shot(String name)throws Exception{Thread.sleep(240);Bitmap b=getUiAutomation().takeScreenshot();check(b!=null&&b.getWidth()==3840,"Owned native 4K required");try(OutputStream out=new FileOutputStream(new File(context.getExternalFilesDir(null),"personal-home-"+name+".png"))){b.compress(Bitmap.CompressFormat.PNG,100,out);}finally{b.recycle();}}
    JSONObject item(int id,String type,boolean resume)throws Exception{
        JSONObject art=catalog.getJSONObject((id-101)%catalog.length());
        JSONObject j=new JSONObject().put("ratingKey",Integer.toString(id)).put("type",type).put("title",art.getString("title")).put("summary",art.optString("summary")).put("year",art.optInt("year",2025)).put("duration",art.optInt("duration",120)*60000L).put("thumb","/library/metadata/"+id+"/thumb").put("art","/library/metadata/"+id+"/art").put("addedAt",1000+id).put("audienceRating",8.5);
        if(resume)j.put("viewOffset",35*60000L).put("lastViewedAt",5000);return j;
    }
    byte[] container(JSONArray values)throws Exception{return RefinementHttp.text(new JSONObject().put("MediaContainer",new JSONObject().put("Metadata",values).put("offset",0).put("totalSize",500)).toString());}
    byte[] reply(URL url)throws Exception{
        String path=url.getPath();String query=url.getQuery()==null?"":URLDecoder.decode(url.getQuery(),"UTF-8");
        check(!query.toLowerCase(Locale.ROOT).contains("token="),"Credentials leaked into a feed query");
        if(path.startsWith("/photo/")){if(query.contains("focus-race")){delayedArtRequests.incrementAndGet();Thread.sleep(350);}java.util.regex.Matcher m=java.util.regex.Pattern.compile("/metadata/([0-9]+)/").matcher(query);int id=m.find()?Integer.parseInt(m.group(1)):101;return RefinementHttp.asset(getContext(),(query.contains("/art")?"backdrop-":"poster-")+((id-101)%catalog.length()+1)+".jpg");}
        if(path.equals("/hubs"))return RefinementHttp.text("{\"MediaContainer\":{\"Hub\":[]}}");
        if(path.equals("/hubs/continueWatching"))return container(new JSONArray().put(item(101,"movie",true)));
        if(path.equals("/library/recentlyAdded")){JSONArray a=new JSONArray();for(int i=102;i<113;i++)a.put(item(i,"movie",false));return container(a);}
        if(path.equals("/library/all")){
            rowRequests.incrementAndGet();check(query.contains("X-Plex-Container-Start=0")&&query.contains("X-Plex-Container-Size=12"),"Home performed an unbounded query");
            String type=query.contains("type=2")?"show":"movie";int start=type.equals("show")?121:query.contains("unwatched=1")?141:query.contains("audienceRating")?161:181;
            JSONArray a=new JSONArray();for(int i=0;i<(overrun?13:12);i++)a.put(item(start+i,type,false));return container(a);
        }
        if(path.startsWith("/Items/")&&path.contains("/Images/")){String id=path.split("/")[2];int number=Integer.parseInt(id.substring(24),16);return RefinementHttp.asset(getContext(),number==0x401?"backdrop-1.jpg":"poster-"+((number-300)%catalog.length()+1)+".jpg");}
        if(path.equals("/UserItems/Resume")){resumeRequests.incrementAndGet();return RefinementHttp.text(new JSONObject().put("Items",new JSONArray().put(new JSONObject().put("Id","00000000000000000000000000000401").put("Type","Movie").put("Name","Jellyfin · Demo").put("RunTimeTicks",72000000000L).put("ImageTags",new JSONObject().put("Primary","fixture")).put("UserData",new JSONObject().put("PlaybackPositionTicks",18000000000L).put("LastPlayedDate","2026-11-01T12:00:00Z")))).toString());}
        if(path.equals("/Shows/NextUp"))return RefinementHttp.text("{\"Items\":[]}");
        if(path.equals("/Items")){
            jellyfinRequests.incrementAndGet();check(query.contains("userId=00000000000000000000000000000001")&&query.contains("startIndex=0")&&query.contains("limit=12")&&query.contains("recursive=true"),"Jellyfin Home was unscoped or unbounded");
            String type=query.contains("includeItemTypes=Series")?"Series":"Movie";JSONArray a=new JSONArray();
            for(int i=0;i<(overrun?13:12);i++)a.put(new JSONObject().put("Id",String.format(Locale.ROOT,"%032x",300+i)).put("Type",type).put("Name",catalog.getJSONObject(i%catalog.length()).getString("title")).put("ImageTags",new JSONObject().put("Primary","fixture")).put("CommunityRating",9-i*.1).put("DateCreated","2026-10-30T12:00:00Z").put("UserData",new JSONObject().put("Played",false)));
            return RefinementHttp.text(new JSONObject().put("Items",a).put("StartIndex",0).put("TotalRecordCount",500).toString());
        }
        return null;
    }
    List<View> cards()throws Exception{return (List<View>)field(home,"cards");}
    List<?> shelves()throws Exception{return (List<?>)field(home,"shelves");}
    void itemHandoffs()throws Exception{
        final Intent[] opened={null};ActivityMonitor monitor=new ActivityMonitor(){public ActivityResult onStartActivity(Intent intent){if("com.plexapp.android".equals(intent.getPackage())){opened[0]=new Intent(intent);return new ActivityResult(Activity.RESULT_OK,null);}return null;}};addMonitor(monitor);
        try{final List<PlexClient.Film> samples=new ArrayList<>();ui(()->{try{List<PlexClient.Film> values=(List<PlexClient.Film>)field(home,"posterFilms");List<View> all=cards();for(Object row:shelves()){List<View> items=(List<View>)field(row,"items");if(!items.isEmpty())for(View card:Arrays.asList(items.get(0),items.get(items.size()-1)))samples.add(values.get(all.indexOf(card)));}}catch(Exception e){throw new RuntimeException(e);}});int checked=0,series=0;
            for(PlexClient.Film expected:samples){opened[0]=null;ui(()->{try{List<PlexClient.Film> current=(List<PlexClient.Film>)field(home,"posterFilms");int at=-1;for(int i=0;i<current.size();i++)if(current.get(i).key.equals(expected.key)&&current.get(i).continuing==expected.continuing){at=i;break;}check(at>=0,"Fixture title disappeared before click");cards().get(at).performClick();}catch(Exception e){throw new RuntimeException(e);}});Intent intent=opened[0];check(intent!=null&&Intent.ACTION_VIEW.equals(intent.getAction()),"A title opened only the Plex launcher");android.net.Uri uri=intent.getData();String server=new PlexClient(context).prefs.getString("serverId","");
                if(expected.continuing){check("preplay".equals(uri.getHost())&&("/library/metadata/"+expected.key).equals(uri.getQueryParameter("metadataKey"))&&server.equals(uri.getQueryParameter("server")),"Resume handoff changed");}
                else{check("libraries".equals(uri.getHost()),"Fresh title used a generic/old preplay link");List<String> parts=uri.getPathSegments();check(parts.get(0).equals(server)&&parts.get(parts.size()-1).equals("/library/metadata/"+expected.key),"Clicked card lost server or item identity");check(parts.contains("tv")==expected.type.equals("show"),"Series and movie routes were confused");check(!intent.getBooleanExtra("android.intent.extra.START_PLAYBACK",true),"A fresh title unexpectedly starts playback");if(expected.type.equals("show"))series++;}
                check(!uri.toString().contains("fixture-session")&&!uri.toString().contains("vela-fixture.invalid"),"Account credentials or server address escaped in a handoff");checked++;
            }check(checked>=12&&series>0,"Not all configured Home rows were checked");
            PlexClient.Film invalid=new PlexClient.Film();invalid.packageName="com.plexapp.android";invalid.type="movie";invalid.key="../bad";check(new LibraryClient(context).open(invalid)==null,"Malformed item should not become a generic Plex launch");
        }finally{removeMonitor(monitor);}
    }
    VelaHomeEditor openEditor()throws Exception{ui(()->activity.toolsLayout());await(()->field(activity,"hub")!=null&&field(field(activity,"hub"),"homeEditor")!=null);return (VelaHomeEditor)field(field(activity,"hub"),"homeEditor");}
    View find(View root,String label){if(root instanceof TextView&&((TextView)root).getText().toString().startsWith(label))return root;if(root instanceof ViewGroup)for(int i=0;i<((ViewGroup)root).getChildCount();i++){View v=find(((ViewGroup)root).getChildAt(i),label);if(v!=null)return v;}return null;}
    void click(View root,String label){View v=find(root,label);check(v!=null,"Missing control "+label);ui(v::performClick);}
    void remote(int key){sendKeyDownUpSync(key);waitForIdleSync();}
    String homeTitle(){return args.getString("language","es").equals("en")?"Fresh picks":"Mis novedades";}
    void studio()throws Exception{
        phase="studio-validation";for(JSONObject bad:Arrays.asList(new JSONObject().put("resumeServices",new JSONArray().put("https://bad.invalid")),new JSONObject().put("titles",new JSONObject().put("resume","https://bad.invalid")),new JSONObject().put("sources",new JSONObject().put("recent","remote")),new JSONObject().put("hero","unknown"))){boolean rejected=false;try{VelaLayout.validate(bad);}catch(Exception expected){rejected=true;}check(rejected,"Invalid Home configuration was accepted");}
        JSONObject original=VelaLayout.read(context);JSONObject choice=new JSONObject(original.toString()).put("resumeServices",new JSONArray(Arrays.asList(VelaLayout.JELLYFIN,"com.google.android.youtube.tv")));VelaLayout.save(context,choice);
        PlexClient.Film pf=new PlexClient.Film(),jf=new PlexClient.Film(),yt=new PlexClient.Film();pf.key="1";jf.key="2";yt.key="3";pf.continuing=jf.continuing=yt.continuing=true;jf.packageName=VelaLayout.JELLYFIN;yt.packageName="com.google.android.youtube.tv";yt.tvSource=true;pf.alternative=jf;List<PlexClient.Film> filtered=ContinueWatching.personalized(context,Arrays.asList(pf),Collections.emptyList(),Arrays.asList(yt));check(filtered.size()==2&&filtered.contains(jf)&&filtered.contains(yt)&&!filtered.contains(pf),"Source filter lost an enabled alternative or kept a disabled provider");VelaLayout.save(context,original);
        phase="studio-compact";VelaLayout.save(context,new JSONObject(original.toString()).put("hero","compact"));launch();check(((ScrollView)field(home,"shelvesScroll")).getLayoutParams().height==650&&((TextView)field(home,"title")).getLayoutParams().height==88&&((TextView)field(home,"summary")).getMaxLines()==1,"Compact presentation did not reclaim its hero space");shot("12-compact");ui(activity::finish);VelaLayout.save(context,original);
        launch();phase="studio-focus";ui(()->{try{cards().get(0).requestFocus();}catch(Exception e){throw new RuntimeException(e);}});Thread.sleep(220);check((Float)field(cards().get(0),"emphasis")>.99f,"Selected poster has no focus treatment");
        View firstPoster=cards().get(0);
        check(firstPoster.getScaleX()>1&&firstPoster.getScaleX()==firstPoster.getScaleY()&&firstPoster.getTranslationZ()==12&&field(firstPoster,"motion")==null,"Selected poster did not settle after focus");
        if(cards().size()>1){
            remote(KeyEvent.KEYCODE_DPAD_RIGHT);Thread.sleep(220);
            check((Float)field(cards().get(0),"emphasis")==0&&(Float)field(cards().get(1),"emphasis")>.99f,
                    "Focus did not move cleanly between cards");
            boolean night=(Boolean)field(home,"nightHome");
            float expectedScale=night?1.035f:1.055f;
            check(Math.abs(cards().get(1).getScaleX()-expectedScale)<.003f&&(Float)field(cards().get(0),"shade")>.99f
                    &&(Float)field(cards().get(1),"shade")==0,"Selected poster is not visually separated from its neighbours");
            Object firstRow=shelves().get(0);
            TextView heading=(TextView)field(firstRow,"headingLabel"),counter=(TextView)field(firstRow,"counter");
            check(heading.getCurrentTextColor()==Appearance.accent(activity)&&heading.getBackground()==null
                    &&counter.getAlpha()>.95f&&counter.getText().toString().startsWith("2 / "),
                    "The active row is missing its title colour or position");
            View second=cards().get(1),play=(View)field(home,"play");
            remote(KeyEvent.KEYCODE_DPAD_UP);Thread.sleep(220);
            check(play.hasFocus()&&(Float)field(firstPoster,"shade")==0&&(Float)field(second,"emphasis")==0
                    &&heading.getBackground()==null&&counter.getAlpha()==0,
                    "Up did not restore the action or clear the previous shelf focus");
            if(shelves().size()>1){
                // Column zero exists even if the second shelf has a single programme.
                ui(firstPoster::requestFocus);
                ScrollView scroll=(ScrollView)field(home,"shelvesScroll");
                // Two key presses before the next vsync must cancel the first destination.
                ui(()->{
                    home.onKey(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_DOWN));
                    check(!firstPoster.hasFocus(),"Down failed to reach the next shelf");
                    home.onKey(new KeyEvent(KeyEvent.ACTION_DOWN,KeyEvent.KEYCODE_DPAD_UP));
                });
                Thread.sleep(240);waitForIdleSync();
                check(firstPoster.hasFocus()&&scroll.getScrollY()==0&&counter.getAlpha()>.95f,
                        "A fast Down/Up left the selected poster outside its row");
            }
            ui(second::requestFocus);
            remote(KeyEvent.KEYCODE_DPAD_RIGHT);remote(KeyEvent.KEYCODE_DPAD_LEFT);Thread.sleep(220);
            check((Float)field(cards().get(1),"shade")==0&&(Float)field(cards().get(1),"emphasis")>.99f,
                    "Quick direction changes left the focused poster dimmed");
            await(()->{PlexClient.Film selected=(PlexClient.Film)field(home,"selected");return field(home,"heroKey").equals(selected.provider+selected.key);});List<PlexClient.Film> displayed=(List<PlexClient.Film>)field(home,"posterFilms");PlexClient.Film delayed=displayed.get(2);String originalArt=delayed.art;delayed.art+=(delayed.art.contains("?")?"&":"?")+"focus-race="+SystemClock.elapsedRealtime();int before=delayedArtRequests.get();remote(KeyEvent.KEYCODE_DPAD_RIGHT);await(()->delayedArtRequests.get()>before);remote(KeyEvent.KEYCODE_DPAD_LEFT);Thread.sleep(500);PlexClient.Film selected=(PlexClient.Film)field(home,"selected");check(field(home,"heroKey").equals(selected.provider+selected.key),"A late backdrop replaced the title restored by a quick direction change");delayed.art=originalArt;}shot("07-focus");if(args.getString("fixture","").equals("home-focus")){try(FileOutputStream marker=new FileOutputStream(new File(context.getExternalFilesDir(null),"home-focus-ready"))){marker.write(1);}Thread.sleep(2200);for(int key:new int[]{22,22,21,20,22,19,21}){remote(key);Thread.sleep(850);}}
        phase="studio-draft";VelaHomeEditor editor=openEditor();EditText name=(EditText)((LinearLayout)field(editor,"detail")).getChildAt(2);final EditText initialName=name;ui(()->initialName.setText(homeTitle()));check(!VelaLayout.read(context).has("titles"),"Typing saved a draft without confirmation");ui(editor.cancel::performClick);check(!VelaLayout.read(context).has("titles"),"Cancel wrote draft changes");editor=openEditor();final VelaHomeEditor draft=editor;
        ui(()->{draft.list.requestFocus();draft.list.setSelection(0);});Thread.sleep(120);JSONArray priorOrder=new JSONArray((List<String>)field(editor,"keys"));ui(()->draft.list.getOnItemLongClickListener().onItemLongClick(draft.list,draft.list.getChildAt(0),0,0));remote(KeyEvent.KEYCODE_DPAD_DOWN);check(!editor.draft.optJSONArray("order").getString(0).equals(priorOrder.getString(0)),"Holding OK did not reorder a section");remote(KeyEvent.KEYCODE_BACK);check(field(field(activity,"hub"),"homeEditor")==editor&&((List<String>)field(editor,"keys")).get(0).equals(priorOrder.getString(0)),"Back did not undo only the move");
        ui(()->((TextView[])unchecked(draft,"tabs"))[1].performClick());ui(()->draft.list.performItemClick(draft.list.getChildAt(0),0,0));ui(()->draft.list.performItemClick(draft.list.getChildAt(1),1,1));check(!VelaLayout.service(editor.draft,VelaLayout.PLEX,true)&&VelaLayout.service(editor.draft,VelaLayout.JELLYFIN,false),"Service choices were not independent");click(editor,L10n.text("Use automatic service selection"));check(!editor.draft.has("resumeServices")&&((List<VelaLayout.Service>)field(editor,"services")).get(0).selected&&!((List<VelaLayout.Service>)field(editor,"services")).get(1).selected,"Automatic selection retained explicit choices");editor.draft.put("librarySource","jellyfin");ui(()->{TextView plexOption=(TextView)draft.list.getAdapter().getView(0,null,draft.list),jfOption=(TextView)draft.list.getAdapter().getView(1,null,draft.list);check(plexOption.getText().toString().endsWith(L10n.text("Off"))&&jfOption.getText().toString().endsWith(L10n.text("On")),"Automatic service labels did not follow the draft Home library");});editor.draft.put("librarySource","plex");ui(()->draft.list.performItemClick(draft.list.getChildAt(0),0,0));ui(()->draft.list.performItemClick(draft.list.getChildAt(1),1,1));ui(()->{draft.list.requestFocus();draft.list.setSelection(1);});await(()->(Integer)field(draft,"index")==1);shot("08-services");
        ui(()->((TextView[])unchecked(draft,"tabs"))[2].performClick());click(editor,L10n.text("Rows only"));check(editor.draft.optString("hero").equals("rows"),"Rows-only presentation cannot be selected");shot("13-appearance");
        ui(()->((TextView[])unchecked(draft,"tabs"))[0].performClick());int row=((List<String>)field(editor,"keys")).indexOf("recent_movies");ui(()->{draft.list.requestFocus();draft.list.setSelection(row);});Thread.sleep(200);check((Integer)field(draft,"index")==row,"Row focus mismatch: target="+row+", detail="+field(draft,"index")+", selected="+draft.list.getSelectedItemPosition()+", focus="+activity.getCurrentFocus()+", keys="+field(draft,"keys"));for(int i=0;i<3;i++)click(editor,L10n.text("Content source"));check(editor.draft.getJSONObject("sources").getString("recent_movies").equals("jellyfin"),"Per-row source is not selectable");
        ui(()->{draft.list.requestFocus();draft.list.setSelection(0);});await(()->(Integer)field(draft,"index")==0);name=(EditText)((LinearLayout)field(editor,"detail")).getChildAt(2);final EditText title=name;ui(()->title.setText(homeTitle()));shot("09-editor");ui(editor.save::performClick);check(VelaLayout.hero(context).equals("rows")&&VelaLayout.title(context,"recent").equals(homeTitle()),"Save did not persist Home choices");ui(()->((VelaHub)unchecked(activity,"hub")).close());home=(CinemaHomeView)field(activity,"home");
        phase="studio-provider-feeds";await(()->!((List<?>)field(home,"extraResume")).isEmpty()&&((Map<?,?>)field(home,"homeRows")).containsKey("recent_movies")&&!cards().isEmpty());check(field(home,"heroBitmap")==null&&((ScrollView)field(home,"shelvesScroll")).getLayoutParams().height==910,"Rows-only Home retained a hero image or wrong viewport");boolean jfResume=false;for(PlexClient.Film f:(List<PlexClient.Film>)field(home,"posterFilms")){check(!f.continuing||!f.packageName.equals(VelaLayout.PLEX),"Disabled Plex resume items remained");jfResume|=f.continuing&&f.packageName.equals(VelaLayout.JELLYFIN);}check(jfResume,"Independent Jellyfin resume was not loaded");for(PlexClient.Film f:((Map<String,List<PlexClient.Film>>)field(home,"homeRows")).get("recent_movies"))check(f.packageName.equals(VelaLayout.JELLYFIN),"A row used the unrelated Home provider");await(()->{List<PlexClient.Film> displayed=(List<PlexClient.Film>)field(home,"posterFilms");List<ImageView> art=(List<ImageView>)field(home,"posterImages");for(int i=0;i<displayed.size();i++)if(displayed.get(i).continuing&&displayed.get(i).packageName.equals(VelaLayout.JELLYFIN))return art.get(i).getDrawable()!=null;return false;});shot("10-rows-only");
        JSONObject portable=VelaWorkspace.snapshot(context);check(portable.toString().contains("resumeServices")&&portable.toString().contains(homeTitle())&&!portable.toString().contains("fixture-session"),"Home portability lost choices or exported credentials");
        phase="studio-reduced-motion";Visuals.prefs(context).edit().putBoolean("reducedMotion",true).commit();ui(()->{try{cards().get(cards().size()-1).requestFocus();}catch(Exception e){throw new RuntimeException(e);}});View focused=activity.getCurrentFocus();check(focused.getScaleX()==1&&focused.getScaleY()==1&&focused.getTranslationY()==0&&focused.getTranslationZ()==12&&(Float)field(focused,"emphasis")==1&&field(focused,"motion")==null,"Reduced motion lost the static focus indication");check((Float)field(focused,"shade")==0,"Reduced motion shaded the selected card");Visuals.prefs(context).edit().putBoolean("reducedMotion",false).commit();
        phase="night-resume-services";
        ui(activity::finish);
        JSONObject previousLayout=VelaLayout.read(context);
        VelaLayout.save(context,new JSONObject().put("hero","night").put("librarySource","plex")
                .put("order",new JSONArray(Arrays.asList("resume","recent","library")))
                .put("resumeServices",new JSONArray(Arrays.asList(VelaLayout.PLEX,VelaLayout.JELLYFIN))));
        launch();
        await(()->((List<?>)field(home,"resumeQueue")).size()==2);
        View action=(View)field(home,"play");
        ui(action::requestFocus);
        PlexClient.Film first=(PlexClient.Film)field(home,"selected");
        remote(KeyEvent.KEYCODE_DPAD_RIGHT);
        PlexClient.Film second=(PlexClient.Film)field(home,"selected");
        check(action.hasFocus()&&((View)field(home,"resumeStrip")).isShown(),"Mixed queue lost its action or preview");
        check(new HashSet<>(Arrays.asList(first.packageName,second.packageName)).equals(new HashSet<>(Arrays.asList(VelaLayout.PLEX,VelaLayout.JELLYFIN))),"Right did not reach both servers");
        remote(KeyEvent.KEYCODE_DPAD_RIGHT);
        check(field(home,"selected")==first,"Two-service queue lost the starting programme");
        phase="studio-empty";ui(activity::finish);JSONObject empty=previousLayout.put("hidden",new JSONArray(VelaLayout.ROWS));VelaLayout.save(context,empty);int requestsBefore=rowRequests.get(),resumesBefore=resumeRequests.get();activity=(HomeActivity)startActivitySync(new Intent(context,HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));home=(CinemaHomeView)field(activity,"home");await(()->field(home,"emptyHome")!=null);Thread.sleep(400);check(((View)field(home,"emptyEdit")).isShown()&&rowRequests.get()==requestsBefore&&resumeRequests.get()==resumesBefore,"Empty Home fetched hidden feeds or lost its editor access");shot("11-empty-home");
    }
    void addSection()throws Exception{
        phase="adding a shelf with the remote";
        JSONObject before=VelaLayout.read(context);
        JSONObject defaults=new JSONObject(before.toString());
        defaults.remove("order");
        VelaLayout.save(context,defaults);
        VelaHomeEditor editor=openEditor();
        ui(editor::focusFirst);
        List<String> keys=(List<String>)field(editor,"keys");
        int available=keys.indexOf("@add-section");
        check(available>0&&keys.get(0).equals("resume")&&keys.get(1).equals("recent")&&!keys.contains("recent_movies"),"Default shelves or available sections are out of order");
        for(int i=0;i<available;i++)remote(KeyEvent.KEYCODE_DPAD_DOWN);
        remote(KeyEvent.KEYCODE_DPAD_RIGHT);
        check(((TextView)activity.getCurrentFocus()).getText().toString().equals(VelaLayout.label("recent_movies")),"Remote cannot reach the available rows");
        shot("add-section");
        remote(KeyEvent.KEYCODE_DPAD_CENTER);
        check(editor.list.hasFocus()&&keys.get(editor.list.getSelectedItemPosition()).equals("recent_movies"),"Focus did not follow the added row");
        check(keys.get(keys.size()-2).equals("recent_movies")&&!VelaLayout.visible(context,"recent_movies"),"New shelf was not appended as a draft");
        remote(KeyEvent.KEYCODE_DPAD_DOWN);
        remote(KeyEvent.KEYCODE_DPAD_DOWN);
        check(editor.save.hasFocus(),"Cannot reach Save after adding a row");
        remote(KeyEvent.KEYCODE_DPAD_CENTER);
        check(VelaLayout.visible(context,"recent_movies")&&!VelaLayout.visible(context,"recent_series"),"Saving enabled the wrong feeds");
        ui(()->((VelaHub)unchecked(activity,"hub")).close());
        await(()->{home=(CinemaHomeView)field(activity,"home");return ((Map<?,?>)field(home,"homeRows")).containsKey("recent_movies");});
        List<?> rows=shelves();Object last=rows.get(rows.size()-1);
        check(((TextView)field(last,"headingLabel")).getText().toString().equals(VelaLayout.label("recent_movies")),"Added shelf did not render after existing rows");
        VelaLayout.save(context,before);
    }
    void launch()throws Exception{activity=(HomeActivity)startActivitySync(new Intent(context,HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));home=(CinemaHomeView)field(activity,"home");await(()->!cards().isEmpty()&&field(home,"heroBitmap")!=null);}
    void titlePresentation()throws Exception{
        phase="exclusive movie title presentation";
        await(()->{PlexClient.Film f=(PlexClient.Film)field(home,"selected");return f!=null&&field(home,"heroBitmap")!=null&&field(home,"heroKey").equals(f.provider+f.key)&&!(Boolean)field(home,"artReleased");});
        ImageView logo=(ImageView)field(home,"titleLogo");TextView title=(TextView)field(home,"title");PlexClient.Film selected=(PlexClient.Film)field(home,"selected");
        Bitmap fake=Bitmap.createBitmap(64,24,Bitmap.Config.ARGB_8888);int previousFilter=(Integer)field(home,"filter");
        try{ui(()->{logo.setImageBitmap(fake);try{for(int kind:new int[]{0,1,2}){java.lang.reflect.Field f=home.getClass().getDeclaredField("filter");f.setAccessible(true);f.setInt(home,kind);Method layout=home.getClass().getDeclaredMethod("layoutHero");layout.setAccessible(true);layout.invoke(home);check(logo.getVisibility()==View.VISIBLE&&title.getVisibility()!=View.VISIBLE,"Artwork logo and text title overlap after relayout");}java.lang.reflect.Field f=home.getClass().getDeclaredField("filter");f.setAccessible(true);f.setInt(home,previousFilter);Method select=home.getClass().getDeclaredMethod("selectFilm",PlexClient.Film.class);select.setAccessible(true);select.invoke(home,selected);check(title.getVisibility()!=View.VISIBLE,"Same-title fast path restored duplicate text");logo.setImageDrawable(null);Method layout=home.getClass().getDeclaredMethod("layoutHero");layout.setAccessible(true);layout.invoke(home);check(title.getVisibility()==View.VISIBLE&&logo.getVisibility()!=View.VISIBLE,"Missing logo did not restore the readable title");}catch(Exception e){throw new RuntimeException(e);}});}finally{ui(()->logo.setImageDrawable(null));fake.recycle();}
    }
    public void onCreate(Bundle b){super.onCreate(b);args=b;start();}
    public void onStart(){context=getTargetContext();try{
        try(ParcelFileDescriptor fd=getUiAutomation().executeShellCommand("getprop ro.kernel.qemu");InputStream in=new ParcelFileDescriptor.AutoCloseInputStream(fd)){check(in.read()=='1',"Owned emulator required");}
        check(!new PlexClient(context).connected()&&!new JellyfinClient(context).connected(),"Personal accounts are not allowed");previousMode=VelaEdition.prefs(context).getString("mode","");VelaEdition.select(context,"full");
        catalog=new JSONArray(new String(RefinementHttp.asset(getContext(),"catalog.json"),java.nio.charset.StandardCharsets.UTF_8));RefinementHttp.install(this::reply);
        previous=VelaWorkspace.active(context);profile=VelaWorkspace.create(context,"Home · Demo");VelaWorkspace.select(context,profile);L10n.choose(context,args.getString("language","es"));Ui.init(context);Personalization.prepare(context);Personalization.complete(context);Updates.prefs(context).edit().putBoolean("automatic",false).commit();AmbientWeather.select(context,new AmbientWeather.Place("Reykjavík · Demo","",64.14,-21.94,""));AmbientWeather.prefs(context).edit().putString("cacheKey","64.14,-21.94").putString("cache","{\"timezone\":\"Atlantic/Reykjavik\",\"current\":{\"temperature_2m\":4,\"weather_code\":3,\"is_day\":1}}").putLong("cacheAt",System.currentTimeMillis()).commit();
        phase="old-layout-migration";VelaLayout.save(context,new JSONObject().put("order",new JSONArray(Arrays.asList("recent","resume","library"))));
        for(String row:VelaLayout.EXTRA_ROWS)check(!VelaLayout.visible(context,row),"An old profile silently enabled a remote feed");check(VelaLayout.order(context).get(0).equals("recent"),"Migration changed an existing order");
        PlexClient plex=new PlexClient(context);plex.prefs.edit().putString("serverUri","https://vela-fixture.invalid").putString("serverId","home-fixture-"+SystemClock.elapsedRealtime()).putString("serverToken","fixture-session").putString("serverName","Plex · Demo").commit();LibraryClient.activate(context,"Plex");
        phase="disabled-row-network";launch();Thread.sleep(400);check(rowRequests.get()==0,"Disabled feeds requested the catalogue");addSection();ui(activity::finish);rowRequests.set(0);
        phase="profile-draft";JSONObject draft=VelaLayout.read(context);draft.put("librarySource","plex").put("appResume",false).put("hidden",new JSONArray());VelaLayout.save(context,draft);
        check(!VelaLayout.appResume(context)&&VelaLayout.source(context).equals("plex"),"Source/Watch Next choices were not saved");
        String other=VelaWorkspace.create(context,"Other Home");VelaWorkspace.select(context,other);check(VelaLayout.appResume(context)&&VelaLayout.source(context).equals("current")&&!VelaLayout.visible(context,"top_rated"),"Home choices crossed profiles");VelaWorkspace.select(context,profile);VelaWorkspace.delete(context,other);
        JSONObject portable=VelaWorkspace.snapshot(context);check(!portable.toString().contains("fixture-session")&&portable.getJSONObject("settings").getJSONObject("vela-layout").toString().contains("librarySource"),"Home choices were not portable or exported account data");
        phase="home-feeds";launch();await(()->((Map<?,?>)field(home,"homeRows")).size()==4);check(rowRequests.get()==4,"A row made redundant feed requests");check(shelves().size()==6,"The configured Home rows are missing");
        List<PlexClient.Film> films=(List<PlexClient.Film>)field(home,"posterFilms");check(films.size()<=72,"Home retained an entire catalogue");
        for(String row:VelaLayout.EXTRA_ROWS){List<?> values=((Map<String,List<?>>)field(home,"homeRows")).get(row);check(values.size()==12,"Home row exceeded twelve titles");}
        phase="home-card-item-handoffs";itemHandoffs();titlePresentation();
        overrun=true;boolean refused=false;try{new LibraryClient(context).homeRow("recent_movies");}catch(IOException expected){refused=true;}overrun=false;check(refused,"The server ignored the Home response limit");
        await(()->{for(ImageView v:(List<ImageView>)field(home,"posterImages"))if(v.getGlobalVisibleRect(new Rect())&&v.getDrawable()==null)return false;return true;});shot("01-home");
        phase="scroll-motion";ScrollView scroll=(ScrollView)field(home,"shelvesScroll");Object next=shelves().get(1);View nextCard=((List<View>)field(next,"items")).get(0);int target=((View)field(next,"root")).getTop();int initial=scroll.getScrollY();
        runOnMainSync(nextCard::requestFocus);Thread.sleep(45);int middle=scroll.getScrollY();await(()->scroll.getScrollY()==target);check(target>initial&&middle>initial&&middle<target,"Moving down still jumps instead of transitioning");shot("02-next-row");
        phase="reduced-motion";ui(()->Visuals.prefs(context).edit().putBoolean("reducedMotion",true).commit());
        Object nextAgain=shelves().get(2);View third=((List<View>)field(nextAgain,"items")).get(0);ui(third::requestFocus);await(()->scroll.getScrollY()==((View)field(nextAgain,"root")).getTop());
        phase="home-editor";VelaHomeEditor editor=openEditor();shot("03-editor");ui(()->{((TextView[])unchecked(editor,"tabs"))[2].performClick();editor.list.setSelection(1);editor.list.requestFocus();});await(()->activity.findViewById(android.R.id.content).findViewWithTag("@source")!=null);shot("03b-home-source");
        phase="voice-in-home";Visuals.prefs(context).edit().putBoolean("reducedMotion",false).commit();ui(()->((VelaHub)unchecked(activity,"hub")).close());getUiAutomation().grantRuntimePermission(context.getPackageName(),"android.permission.RECORD_AUDIO");
        final RecognitionListener[] callback={null};final int[] destroyed={0};VelaVoiceSearch voice=new VelaVoiceSearch(activity,new VelaVoiceSearch.Host(){public void phrase(String s){}public void keyboard(){}},a->new VelaVoiceSearch.Engine(){public void start(Intent i,RecognitionListener l){callback[0]=l;}public void stop(){}public void cancel(){}public void destroy(){destroyed[0]++;}});
        if(args.getString("fixture","").endsWith("-expanded"))ui(()->{try{java.lang.reflect.Method open=home.getClass().getDeclaredMethod("setSidebar",boolean.class);open.setAccessible(true);open.invoke(home,true);}catch(Exception e){throw new RuntimeException(e);}});
        ui(voice::start);runOnMainSync(()->{callback[0].onReadyForSpeech(new Bundle());Bundle partial=new Bundle();partial.putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION,new ArrayList<>(Arrays.asList(args.getString("language","es").equals("en")?"Find science fiction films":"Busca películas de ciencia ficción")));callback[0].onPartialResults(partial);callback[0].onRmsChanged(8);});shot("04-listening");
        // Optional native recording fixture: simulate RMS only, never open a physical microphone.
        String clip=args.getString("fixture","");if(clip.matches("voice-glow-[0-9]+(?:-expanded)?")){
            try(OutputStream marker=new FileOutputStream(new File(context.getExternalFilesDir(null),clip+".ready"))){marker.write(1);}
            for(int i=0;i<130;i++){final float rms=(i/28)%2==0?(float)(3+6*Math.sin(i*.3)): -3;runOnMainSync(()->callback[0].onRmsChanged(rms));if(i==45)shot("05-voice-glow");Thread.sleep(90);}
        }
        ui(voice::cancel);check(destroyed[0]==1&&!voice.active(),"Voice UI retained the recognizer after closing");
        if(clip.matches("voice-glow-[0-9]+(?:-expanded)?")){
            Visuals.prefs(context).edit().putBoolean("reducedMotion",true).commit();ui(voice::start);ui(()->callback[0].onReadyForSpeech(new Bundle()));shot("06-static-glow");ui(voice::cancel);check(destroyed[0]==2&&!voice.active(),"Reduced-motion voice kept its recognizer after closing");
        }
        phase="home-provider-isolation";ui(activity::finish);check(!new LibraryClient(context).home("jellyfin").connected(),"Explicit disconnected Home source silently fell back to Plex");
        JellyfinClient.prefs(context).edit().putString("base","https://vela-fixture.invalid").putString("serverId","jellyfin-home-fixture").putString("serverName","Jellyfin Demo").putString("userId","00000000000000000000000000000001").putString("token","fixture-session").commit();
        LibraryClient current=new LibraryClient(context),jf=current.home("jellyfin");check(jf.isJellyfin()&&jf.connected()&&current.provider().equals("Plex"),"Home source changed catalogue browsing");
        for(String key:VelaLayout.EXTRA_ROWS){List<PlexClient.Film> a=jf.homeRow(key);check(a.size()==12&&a.get(0).packageName.equals(JellyfinClient.PACKAGE)&&a.get(0).type.equals(key.equals("recent_series")?"show":"movie"),"Jellyfin Home row lost its provider, type or bound");}
        check(jellyfinRequests.get()==4,"Jellyfin Home made redundant row requests");check(current.home("both").homeRow("recent_movies").size()==12,"Combined Home retained both entire row responses");
        String artworkPath="vela-jellyfin:/Items/00000000000000000000000000000300/Images/Primary?tag=fixture",priorArt=current.imageIdentity(artworkPath),priorCatalogue=current.identity();JellyfinClient.prefs(context).edit().putString("token","fixture-session-replaced").commit();check(!priorArt.equals(current.imageIdentity(artworkPath))&&priorCatalogue.equals(current.identity()),"Home artwork key followed the catalogue provider instead of its own account");PlexClient.Film stale=new PlexClient.Film();stale.key="00000000000000000000000000000401";stale.packageName=VelaLayout.JELLYFIN;stale.type="movie";stale.continuing=true;boolean staleRefused=false;try{current.markWatched(stale,priorArt);}catch(IOException expected){staleRefused=true;}check(staleRefused,"An independent provider account change allowed a stale watched action");
        overrun=true;refused=false;try{jf.homeRow("recent_movies");}catch(IOException expected){refused=true;}overrun=false;check(refused,"Jellyfin ignored the Home response limit");
        studio();
        result.putString("result","PASS Plex/Jellyfin night queue, studio draft/save/cancel, service filtering, per-row providers, independent Jellyfin resume, static reduced-motion poster focus, rows-only and empty Home; old-layout migration without background feed calls; profile-specific source, external resume switch and portable settings without accounts; four real bounded Plex/Jellyfin feeds, independent Home source, combined limit and oversized-response rejection; real native six-row Home, intermediate scroll motion and cancellation; integrated microphone UI and destruction. Synthetic media/account only.");
    }catch(Throwable e){result.putString("error",phase+"\n"+android.util.Log.getStackTraceString(e));try{if(activity!=null)shot("failure");}catch(Exception ignored){}}finally{try{if(activity!=null)ui(activity::finish);if(profile!=null){VelaWorkspace.select(context,previous);VelaWorkspace.delete(context,profile);}if(previousMode!=null){if(previousMode.isEmpty())VelaEdition.prefs(context).edit().remove("mode").commit();else VelaEdition.select(context,previousMode);}}catch(Exception ignored){}}finish(result.containsKey("error")?1:-1,result);}
    Object unchecked(Object o,String name){try{return field(o,name);}catch(Exception e){throw new RuntimeException(e);}}
}
