package tv.vela.launcher;
import android.widget.ListView;import android.app.*;import android.content.*;import android.view.*;import java.util.*;
public class AndroidDiscoveryUiTest extends DiscoveryUiContract {
    private String priorMode;private HomeActivity home;private CinemaHomeView scene;private final List<LiveTvData.Channel> stations=new ArrayList<>();
    private int playbackPort;
    private final android.os.Bundle playbackResults=new android.os.Bundle();
    @Override public void onCreate(android.os.Bundle args){
        playbackPort=Integer.parseInt(args.getString("loopbackPort","0"));
        if(playbackPort!=0 && (playbackPort<1024||playbackPort>65535))throw new IllegalArgumentException("Expected a loopback port");
        super.onCreate(args);
    }
    private String signal(int station){
        return playbackPort==0?"http://127.0.0.1:9/owned-"+station+".ts"
                :"http://127.0.0.1:"+playbackPort+"/channel-"+station+"/alternate.m3u8";
    }
    public void finish(int code,android.os.Bundle results){if("lite".equals(priorMode))VelaEdition.select(context,"lite");results.putAll(playbackResults);super.finish(code,results);}
    protected Activity launch()throws Exception{priorMode=VelaEdition.mode(context);VelaEdition.select(context,"full");Personalization.complete(context);LiveTvData.guideView(context,true);Updates.prefs(context).edit().putBoolean("automatic",false).commit();new M3uClient(context).configure("https://vela-fixture.invalid/discovery.m3u","",false);String source=LiveTvData.source(context);
        // This fixture always starts on its first station, including after running the drawer test.
        String key=LiveTvData.hash(source);
        LiveTvData.prefs(context).edit().remove("tv-group-"+key).remove("tv-page-"+key)
            .remove("last-"+key).remove("last-family-"+key).commit();
        try(TvCatalogCache.Writer w=new TvCatalogCache(context).writer(source)){for(int i=0;i<CHANNELS.length;i++){LiveTvData.Channel c=new LiveTvData.Channel("discovery-"+i,CHANNELS[i],"Generalistas","https://vela-fixture.invalid/logo/"+LOGOS[i],Collections.singletonList(signal(i)));stations.add(c);w.add(c,false);}w.commit(new org.json.JSONObject().put("headersVersion",1).toString());}seedSchedule();home=(HomeActivity)startActivitySync(new Intent(context,HomeActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));scene=(CinemaHomeView)field(home,"home");return home;}
    private void seedSchedule()throws Exception{
        String[][] shows={{"Sintel","Noticias 24h","La tarde en 24h"},{"La ruleta de la suerte","Antena 3 Noticias","Deportes"},{"Callejeros viajeros","Todo es mentira","Noticias Cuatro"},{"Al rojo vivo","laSexta Noticias","Zapeando"},{"Vamos a ver","Informativos Telecinco","El tiempo"},{"Ciudad Real Madrid","Conecta informativo","Historias del Real Madrid"}};
        java.text.SimpleDateFormat clock=new java.text.SimpleDateFormat("yyyyMMddHHmmss Z",java.util.Locale.ROOT);
        long now=System.currentTimeMillis()/1000,start=TvTimelineView.present(now)-1800;
        StringBuilder xml=new StringBuilder("<tv>");
        for(int i=0;i<stations.size();i++){
            LiveTvData.Channel channel=stations.get(i);
            xml.append("<channel id='").append(channel.id).append("'><display-name>").append(channel.name).append("</display-name></channel>");
            long at=start;
            for(int j=0;j<3;j++){
                long end=at+(j==0?4200+i*180:3600+i*120);
                xml.append("<programme channel='").append(channel.id).append("' start='").append(clock.format(new java.util.Date(at*1000))).append("' stop='").append(clock.format(new java.util.Date(end*1000))).append("'><title>").append(shows[i][j]).append("</title>");
                if(i==1&&j==0)xml.append("<desc>Tres concursantes se enfrentan a los paneles de la ruleta. Solo uno llegará a la final para intentar llevarse el gran premio.</desc>");
                if(i==2&&j==0)xml.append("<desc>Un viaje por los barrios y mercados de la ciudad de la mano de sus habitantes.</desc><icon src='https://vela-fixture.invalid/art/missing-guide.jpg'/>");
                if(i==0&&j==0)xml.append("<icon src='https://vela-fixture.invalid/art/sintel.jpg'/>");
                xml.append("</programme>");
                at=end;
            }
        }
        XmlTvGuide guide=new XmlTvGuide(context);guide.configure("https://vela-fixture.invalid/guia.xml");
        try(java.io.InputStream data=new java.io.ByteArrayInputStream(xml.append("</tv>").toString().getBytes("UTF-8"))){guide.importGuide(data,LiveTvData.hash(guide.url()),now);}
        check(guide.window(stations,TvTimelineView.present(now)).size()==stations.size(),"Preview guide import lost a channel");
    }
    @Override protected void captureGuideViews(View entry)throws Exception{
        View guide=timeline();
        VelaWidgets.State ambient=new VelaWidgets.State();
        ambient.items.add("clock");ambient.format=1;
        ui(()->VelaWidgets.save(context,ambient));
        await(()->!((Map<?,?>)field(guide,"programmes")).isEmpty());
        ui(guide::requestFocus);
        android.widget.ImageView art=(android.widget.ImageView)field(field(scene,"liveTv"),"guideBackdrop");
        await(()->art.getDrawable()!=null);
        View tv=(View)field(scene,"liveTv");
        check(art.getLeft()==0&&art.getTop()==0&&art.getWidth()==tv.getWidth(),"Guide artwork does not cover the header");
        int firstChannelY=rect(guide).top+Math.round(TvTimelineView.HEADER*(float)rect(guide).height()/guide.getHeight());
        check(Math.abs(rect(art).bottom-firstChannelY)<=1&&((android.view.ViewGroup)tv).indexOfChild(art)==0,"Artwork covers the schedule or toolbar");
        shot("guia");
        phase="programme guide source choices";
        View origin=(View)field(tv,"origin");
        ui(origin::requestFocus);
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        android.view.ViewGroup sourceSheet=(android.view.ViewGroup)field(tv,"sheet");
        await(()->sourceSheet.hasFocus()&&sourceSheet.findFocus().isSelected());
        key(KeyEvent.KEYCODE_DPAD_UP);
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        check(sourceSheet.hasFocus()&&sourceSheet.findFocus().isSelected(),"Source menu lost focus to the guide behind it");
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        check(sourceSheet.hasFocus()&&!sourceSheet.findFocus().isSelected(),"Source focus overwrote saved selection");
        shot("fuentes");
        key(KeyEvent.KEYCODE_BACK);
        await(()->origin.hasFocus()&&!sourceSheet.isShown());
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        await(()->sourceSheet.hasFocus()&&sourceSheet.findFocus().isSelected());
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        await(()->origin.hasFocus()&&!sourceSheet.isShown());
        check(art.getDrawable()!=null,"Choosing the active source discarded guide artwork");
        ui(guide::requestFocus);
        phase="programme synopsis fallback";
        int guideWidth=guide.getWidth();
        android.graphics.Rect guideBounds=rect(guide);
        check(guideWidth==1658,"Current broadcasts do not use the full programme area");
        View drawer=(View)field(tv,"categoryDrawer");
        check(drawer.getAlpha()==0f,"Category controls cover the programme grid");
        android.widget.TextView keyHint=(android.widget.TextView)field(field(tv,"guideHeader"),"command");
        check(keyHint.isShown()&&keyHint.getText().toString().equals(L10n.text("Watch")),"Wrong key legend for a live channel");
        android.widget.TextView coming=(android.widget.TextView)field(tv,"guideNextWhen");
        check(coming.getText().toString().equals(L10n.text("Coming up")),"The next programme repeated the current end time");
        int hintY=keyHint.getTop();
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        await(()->((TvTimelineView)guide).programme()!=null&&((TvTimelineView)guide).programme().title.equals("La ruleta de la suerte"));
        Object banner=field(tv,"guideHeader");
        android.widget.TextView synopsis=(android.widget.TextView)field(banner,"contextBody");
        check(synopsis.isShown()&&synopsis.getText().toString().contains("concursantes"),"Missing art did not reveal the listing summary");
        shot("sinopsis");
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        await(()->synopsis.isShown()&&synopsis.getText().toString().contains("viaje"));
        check(art.getDrawable()==null,"Unavailable still revealed a previous channel image");
        shot("sin-foto");
        key(KeyEvent.KEYCODE_DPAD_UP);
        await(()->synopsis.isShown()&&synopsis.getText().toString().contains("concursantes"));
        key(KeyEvent.KEYCODE_DPAD_UP);
        await(()->((TvTimelineView)guide).programme()!=null&&((TvTimelineView)guide).programme().title.equals("Sintel"));
        TvTimelineView grid=(TvTimelineView)guide;LiveTvData.Programme current=grid.programme();
        check(current!=null,"Missing live selection");
        sendKeyDownUpSync(KeyEvent.KEYCODE_DPAD_RIGHT);
        await(()->grid.programme()!=null&&grid.programme().start>=current.end);await(()->art.getDrawable()==null);shot("guia-despues");
        check(guideBounds.equals(rect(guide)),"Browsing a later programme shifted the time scale");
        android.widget.TextView action=(android.widget.TextView)field(tv,"guideNext");
        check(keyHint.isShown()&&keyHint.getTop()==hintY&&keyHint.getText().toString().equals(L10n.text("View details")),
                "Future programme should offer details in the same legend");
        check(keyHint.getLineCount()==1&&keyHint.getLayout().getEllipsisCount(0)==0&&keyHint.getLayout().getHeight()<=keyHint.getHeight(),"Future programme prompt clipped");
        check(action.getTop()==hintY&&action.getLeft()>keyHint.getRight()&&action.getLineCount()==1&&action.getLayout().getEllipsisCount(0)==0,
                "Future programme controls do not fit together on one line");
        check(L10n.text("Back · Return to live TV").contentEquals(action.getContentDescription())&&action.getCompoundDrawables()[0]!=null,
                "No labelled route back to live from a future programme");
        check(synopsis.isShown()&&synopsis.getText().toString().equals(current.title),"Future slot without artwork lost the live programme");
        key(KeyEvent.KEYCODE_DPAD_LEFT);
        await(()->grid.followsNow()&&grid.getWidth()==guideWidth&&grid.programme()==current);
        check(!synopsis.isShown(),"The next slot's text leaked into live artwork");
        check(action.getCompoundDrawables()[0]==null&&action.getBottom()<hintY&&coming.getText().toString().equals(L10n.text("Coming up")),
                "Live programme retained the Back key legend");
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        await(()->!grid.followsNow()&&grid.getWidth()==guideWidth);
        key(KeyEvent.KEYCODE_BACK);
        await(()->grid.hasFocus()&&grid.programme()!=null&&grid.programme().start==current.start&&grid.followsNow());
        await(()->guide.getWidth()==guideWidth);
        android.view.ViewGroup pane=(android.view.ViewGroup)field(tv,"guidePane");
        for(View control:pane.getFocusables(View.FOCUS_FORWARD))
            check(!(control instanceof android.widget.TextView),"Unexpected focusable guide footer");
        ui(()->grid.cursor(TvTimelineView.present(System.currentTimeMillis()/1000)+TvTimelineView.SECONDS-1));
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        await(()->(Long)field(tv,"guideStart")>TvTimelineView.present(System.currentTimeMillis()/1000));
        key(KeyEvent.KEYCODE_BACK);
        await(()->grid.hasFocus()&&grid.followsNow()&&grid.programme()!=null&&grid.programme().start==current.start);
        checkDrawerSwitch((HomeLiveTvView)tv,grid);
        ui(()->galleryTvMode(false));await(()->!guide.isShown());
        check(L10n.text("Live TV").contentEquals(((android.widget.TextView)field(scene,"pageTitle")).getText()),"Channel layout kept the guide heading");
        check(!((View)field(tv,"pages")).isShown(),"Single channel page still displays pagination");
        shot("canales");
        ui(()->galleryTvMode(true));await(guide::isShown);ui(entry::requestFocus);
    }
    private void checkDrawerSwitch(HomeLiveTvView tv,TvTimelineView grid)throws Exception{
        phase="programme information after a channel switch";
        await(()->!((Boolean)field(tv,"guideLoading"))&&grid.programme()!=null);
        ui(grid::requestFocus);
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        await(()->field(tv,"player")!=null);
        LiveTvPlayer player=(LiveTvPlayer)field(tv,"player");
        VelaPlayerUi.Information info=(VelaPlayerUi.Information)field(player,"panel");
        await(()->"Sintel".contentEquals(info.title.getText()));
        if(playbackPort!=0){
            phase="render the local live fixture";
            check(field(player,"quickList")==null,"Unused player drawer was allocated at tune time");
            await(()->player.rendered);
            check((player.player==null)!=(player.dvr==null),"Expected exactly one decoder");
            Thread.sleep(480);
            check(info.isShown()&&info.next.isShown(),"Missing now or next programme");
            shot("reproductor");
            await(()->!info.isShown());
            check(!((View)field(player,"intro")).isShown(),"Live badge stayed on screen");
            System.gc();System.runFinalization();Thread.sleep(350);
            playbackResults.putLong("playing_pss_kib",android.os.Debug.getPss());
            key(KeyEvent.KEYCODE_DPAD_CENTER);
            await(info::isShown);
            Thread.sleep(450);
            shot("informacion");
            android.widget.TextView keys=(android.widget.TextView)field(info,"shortcuts");
            android.widget.TextView nextHeading=(android.widget.TextView)field(info.next,"label");
            check(!info.hasFocusable()&&keys.isShown()&&keys.getLayout().getEllipsisCount(0)==0,
                    "The manual hints took focus or lost a remote action");
            check(rect(info.remaining).right<rect(keys).left&&rect(info.next).bottom<rect(keys).top
                    &&rect(info.rail).top==rect(info.remaining).top,"The footer crossed a title or a time label");
            check(Math.abs(rect(info.channel).top-rect(nextHeading).top)<=1
                    &&nextHeading.getLayout().getEllipsisCount(0)==0,"Next programme clock is misaligned or clipped");
            // Compare the same panel over another frame of the local test stream.
            Thread.sleep(600);
            check(player.rendered&&info.isShown(),"Manual programme information vanished early");
            shot("informacion-otra-escena");
            key(KeyEvent.KEYCODE_DPAD_LEFT);
            await(()->field(player,"controls")!=null);
            shot("controles");
            key(KeyEvent.KEYCODE_BACK);
            await(()->field(player,"controls")==null);
        }
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        ListView drawer=(ListView)field(player,"quickList");
        await(()->drawer.hasFocus()&&drawer.getSelectedItemPosition()==0&&drawer.getSelectedView()!=null);
        phase="remote round trip through the active channel filter";
        key(KeyEvent.KEYCODE_DPAD_UP);
        await(()->((View)field(player,"quickAll")).hasFocus());
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        await(()->drawer.hasFocus()&&drawer.getSelectedItemPosition()==0);
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        if(playbackPort!=0){
            await(()->!player.pickerGuide.isEmpty()&&drawer.getSelectedItemPosition()==1);
            await(()->((android.widget.TextView)field(player,"quickStatus")).getText().toString().contains("Antena 3 Noticias"));
            check(!((View)field(player,"quickPrevious")).isShown()&&!((View)field(player,"quickNext")).isShown(),"Paging controls on a single page");
            shot("selector");
            check(player.rendered&&info.getVisibility()!=View.VISIBLE,"Channel picker overlapped programme info or interrupted video");
            // Reuse the six fixtures as the last page of a longer provider list.
            List<LiveTvData.Channel> batch=player.pickerChannels;
            Map<String,LiveTvData.Guide> guidePage=player.pickerGuide;
            String group=(String)field(player,"pickerGroup");
            android.widget.TextView footer=(android.widget.TextView)field(player,"quickStatus");
            View prev=(View)field(player,"quickPrevious");
            phase="same station refresh while browsing over video";
            View highlighted=drawer.getSelectedView();
            int generation=(Integer)field(player,"pickerGeneration");
            check((Boolean)field(drawer.getChildAt(0),"playing")&&!(Boolean)field(highlighted,"playing"),
                    "Browsing changed the playback marker");
            ui(()->player.channels(new ArrayList<>(batch),guidePage,group,0,6));
            check(drawer.getSelectedView()==highlighted&&drawer.hasFocus()&&generation==(Integer)field(player,"pickerGeneration"),
                    "A same-page refresh replaced rows or restarted logo reads");
            phase="last page of the live channel picker";
            // Let ListView commit the page boundary before moving the remote.
            // Two selections in one layout can leave the original ID unchanged.
            ui(()->player.channels(batch,guidePage,group,2,30));
            await(()->prev.isShown()&&drawer.hasFocus()&&drawer.getSelectedItemPosition()==0&&drawer.getSelectedView()!=null);
            key(KeyEvent.KEYCODE_DPAD_DOWN);
            await(()->prev.isShown()&&footer.getText().toString().contains("25–30 / 30")&&
                    footer.getText().toString().contains("Antena 3 Noticias")&&footer.getLineCount()==2);
            check(footer.getLayout().getEllipsisCount(1)==0,"Next title clipped between page controls");
            shot("selector-paginas");
            ui(prev::requestFocus);
            await(()->"25–30 / 30".contentEquals(footer.getText()));
            phase="return to the single page of live channels";
            ui(()->{player.channels(batch,guidePage,group,0,6);drawer.requestFocus();});
            await(()->drawer.hasFocus()&&drawer.getSelectedItemPosition()==0&&drawer.getSelectedView()!=null);
            key(KeyEvent.KEYCODE_DPAD_DOWN);
            await(()->!prev.isShown()&&drawer.hasFocus()&&drawer.getSelectedItemPosition()==1&&
                    footer.getText().toString().contains("Antena 3 Noticias")&&!footer.getText().toString().contains("/ 30"));
        }
        // The channel and its programme are already present on the same live page.
        Object beforeGuideRead=field(tv,"guideJob");
        LiveTvData.Channel chosen=player.pickerChannels.get(1);
        check(!TvPlayerCatalog.canKeepGuide(player,chosen,player.pickerChannels,player.pickerGuide,
                player.pickerPage,player.pickerTotal,android.os.SystemClock.elapsedRealtime()-61_000,false),
                "A stale guide was reused after its refresh window");
        check(!TvPlayerCatalog.canKeepGuide(player,chosen,player.pickerChannels,player.pickerGuide,
                player.pickerPage+1,player.pickerTotal,android.os.SystemClock.elapsedRealtime(),false),
                "A page change reused a previous guide");
        check(!TvPlayerCatalog.canKeepGuide(player,chosen,player.pickerChannels,java.util.Collections.emptyMap(),
                player.pickerPage,player.pickerTotal,android.os.SystemClock.elapsedRealtime(),false),
                "Missing programme information did not request a new guide");
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        await(()->player.selected!=null&&"Antena 3".equals(player.selected.name)&&!(Boolean)field(tv,"guideLoading"));
        check(beforeGuideRead==field(tv,"guideJob"),"Same-page channel switch reloaded a fresh guide");
        ui(()->call(tv,"updateProgrammes",new Class<?>[0]));
        check("La ruleta de la suerte".contentEquals(info.title.getText()),
            "Channel drawer tuned Antena 3 but the player shows "+info.title.getText()+" (channel="+player.selected.id+", cached="+((Map<?,?>)field(tv,"guide")).keySet()+", drawer="+player.pickerGuide.keySet()+")");
        if(playbackPort!=0){
            await(()->player.rendered);
            shot("cambio");
            phase="long broadcast titles";
            long stamp=System.currentTimeMillis()/1000;
            final LiveTvData.Programme feature=new LiveTvData.Programme(stamp-750,stamp+1500,
                    "Grandes viajes por el mundo: el último invierno en los bosques del norte de Escandinavia");
            final LiveTvData.Programme following=new LiveTvData.Programme(feature.end,feature.end+2700,
                    "Historias del Mediterráneo: viajeros de la costa");
            Object originalList=field(tv,"guide"),originalStars=field(tv,"favorites");
            LiveTvData.Guide special=new LiveTvData.Guide();special.add(feature,stamp);special.add(following,stamp);
            ui(()->{
                set(tv,"guide",Collections.singletonMap(player.selected.id,special));
                set(tv,"favorites",new java.util.HashSet<>(Collections.singleton(player.selected.id)));
                call(tv,"updateProgrammes",new Class<?>[0]);
                info.present();
                check(feature.title.contentEquals(info.title.getText()),"Did not bind the long EPG title");
            });
            shot("titulos");
            check(info.title.getLineCount()==2&&info.next.isShown(),
                    "Long headline has "+info.title.getLineCount()+" lines, maximum "+info.title.getMaxLines()
                    +", "+info.title.getTextSize()+" px in "+info.title.getWidth()+", current="+feature.title.contentEquals(info.title.getText()));
            check(info.channel.getText().toString().startsWith("★"),"Logo hid the favourite indicator");
            check(info.title.getLayout().getEllipsisCount(1)==0&&info.title.getLayout().getHeight()<=info.title.getHeight(),
                    "Long headline clipped at "+info.title.getTextSize()+" px: "+info.title.getLayout().getHeight()+"/"+info.title.getHeight());
            android.widget.TextView nextName=(android.widget.TextView)field(info.next,"title");
            check(nextName.getHeight()>=nextName.getLayout().getHeight()&&nextName.getLayout().getEllipsisCount(nextName.getLineCount()-1)==0,
                    "Following programme title clipped");
            check(rect(info.title).bottom<=rect(info.rail).top&&rect(info.title).right<=rect(info.next).left,"Headline touches rail or next");
            ui(()->{set(tv,"guide",originalList);set(tv,"favorites",originalStars);call(tv,"updateProgrammes",new Class<?>[0]);});
            await(()->info.title.getLineCount()==1&&"La ruleta de la suerte".contentEquals(info.title.getText()));
            playbackResults.putString("player","PASS video, overlays, tray, remote drawer and live channel retune");
        }
        check(text(info.next,"Antena 3 Noticias")!=null,"Up next belongs to the previous channel");
        Object loaded=field(tv,"guide");
        ui(()->{
            set(tv,"guide",Collections.emptyMap());
            call(tv,"updateProgrammes",new Class<?>[0]);
            check(L10n.text("Programme information unavailable").contentEquals(info.title.getText())&&info.next.getVisibility()==View.GONE,"Missing EPG retained old programme information");
            set(tv,"guide",loaded);
            call(tv,"updateProgrammes",new Class<?>[0]);
        });
        check("La ruleta de la suerte".contentEquals(info.title.getText()),"Late listings did not restore the tuned channel");
        key(KeyEvent.KEYCODE_DPAD_RIGHT);
        await(drawer::hasFocus);
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        key(KeyEvent.KEYCODE_DPAD_CENTER);
        await(()->"Cuatro".equals(player.selected.name)&&"Callejeros viajeros".contentEquals(info.title.getText()));
        check(text(info.next,"Todo es mentira")!=null,"Second channel switch retained the wrong next programme");
        key(KeyEvent.KEYCODE_BACK);
        if(field(tv,"player")!=null)key(KeyEvent.KEYCODE_BACK);
        await(()->field(tv,"player")==null&&grid.programme()!=null&&"Callejeros viajeros".equals(grid.programme().title));
    }
    private void galleryTvMode(boolean guide){LiveTvData.guideView(context,guide);try{((HomeLiveTvView)field(scene,"liveTv")).resume();}catch(Exception error){throw new RuntimeException(error);}}
    protected void television(){scene.navigateSection(6);}
    protected void verifyGuideEntry()throws Exception{
        ListView categories=(ListView)field(field(scene,"liveTv"),"categoryList");
        TvTimelineView grid=(TvTimelineView)timeline();
        // Compare physical bounds only after the foreground has settled.
        View pane=(View)grid.getParent();
        await(()->grid.hasFocus()&&grid.programme()!=null&&pane.getTranslationX()==0f&&pane.getTranslationY()==0f);
        android.graphics.Rect bounds=rect(grid);
        key(KeyEvent.KEYCODE_DPAD_LEFT);
        View drawer=(View)field(field(scene,"liveTv"),"categoryDrawer");
        check(categories.hasFocus()&&drawer.getAlpha()==1f&&bounds.equals(rect(grid)),"Left did not reveal the categories over the fixed grid");
        check(categories.getSelectedItemPosition()==0,"Left skipped the active category");
        key(KeyEvent.KEYCODE_DPAD_DOWN);
        check(categories.hasFocus()&&categories.getSelectedItemPosition()==1,"Cannot browse categories");
        key(KeyEvent.KEYCODE_DPAD_UP);
        key(KeyEvent.KEYCODE_BACK);
        check(grid.hasFocus(),"Back from categories focused "+home.getCurrentFocus()+" instead of the guide");
        check(drawer.getAlpha()==0f,"Category controls stayed visible after Back");
        check(bounds.equals(rect(grid)),"Back from categories moved the grid from "+bounds+" to "+rect(grid));
    }
    protected View discoverButton()throws Exception{Object tv=field(scene,"liveTv");return tv==null?null:(View)field(tv,"discoverAction");}
    protected View timeline()throws Exception{return (View)field(field(scene,"liveTv"),"timeline");}
    protected VelaWidgets.Strip widgets()throws Exception{return (VelaWidgets.Strip)field(scene,"headerStatus");}
    protected VelaHub currentHub()throws Exception{return (VelaHub)field(home,"hub");}
    protected void installFixture(VelaHub hub){scene.pause();set(home,"hub",hub);scene.mountTools(hub);}
    protected void removeFixture(){set(home,"hub",null);scene.unmountTools();scene.resume();}
    protected List<VelaHub.Hit> channels(String query){List<VelaHub.Hit> out=new ArrayList<>();for(LiveTvData.Channel c:stations)if(c.name.equals(query))out.add(new VelaHub.Hit("Channel",c.name,"Demo",c));return out;}
}
