package tv.vela.launcher;

import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** TV discovery, rather than a settings form: 24 cached records and six visible cards. */
final class VelaDiscoveryView extends FrameLayout implements AutoCloseable {
    interface Host {
        void load(int mode,int genre,int page);
        void open(VelaShows.Airing programme);
        void prepare(VelaShows.Airing programme,java.util.function.Consumer<VelaAutoTune.Plan> done);
        void cancel();
        void exit();void navigation();void focused();boolean header(View from);
    }
    private final int cue;
    private final Host host;private final TextView back,previous,next,count,message;
    private final TextView[] periods=new TextView[3],genres=new TextView[5];
    private final FrameLayout listings,grid,overlay;private final List<Card> cards=new ArrayList<>();
    private final List<List<VelaShows.Airing>> groups=new ArrayList<>();
    private VelaProgrammeArt art;private VelaContentDetails sheet;private List<VelaShows.Airing> selected;
    private int mode,genre,batch,slice,ordinal,focused;private boolean loading,more,lastSlice,focusResults,closed,paused;
    private boolean advancing,refreshing;
    private final Runnable minute=new Runnable(){
        public void run(){
            if(closed||paused)return;
            postDelayed(this,60000-System.currentTimeMillis()%60000);
            if(sheet!=null){if(!choosing)refreshDetail();return;}
            tickCards();
        }
    };
    private void tickCards(){
        for(Card card:cards)card.time();
        if(loading)return;
        long now=System.currentTimeMillis()/1000;
        // A later page of the local batch may have expired while the first six cards are still live.
        boolean stale=mode==0&&groups.isEmpty();
        for(List<VelaShows.Airing> group:groups)if(group.get(0).end<=now){stale=true;break;}
        if(stale){
            // Keep the grid interactive during a guide refresh. Sample focus when the answer arrives.
            refreshing=loading=true;
            host.load(mode,genre,batch);
        }
    }
    VelaDiscoveryView(Context c,Host host,int mode,int genre,int batch){
        super(c);cue=VelaTheme.cue(VelaReading.accent(c));this.host=host;this.mode=mode;this.genre=genre;this.batch=batch;setClipChildren(false);
        if(android.os.Build.VERSION.SDK_INT>=28)setAccessibilityPaneTitle(L10n.text("What to watch"));
        back=button("‹  "+L10n.text("Back to guide"),host::exit);put(this,back,1394,22,332,58);back.setOnKeyListener((v,k,e)->{if(!arrow(k))return false;if(e.getAction()==KeyEvent.ACTION_DOWN){if(k==KeyEvent.KEYCODE_DPAD_DOWN)periods[this.mode].requestFocus();else if(k==KeyEvent.KEYCODE_DPAD_UP){if(!host.header(v))host.navigation();}else if(k==KeyEvent.KEYCODE_DPAD_LEFT)periods[periods.length-1].requestFocus();}return true;});
        listings=new FrameLayout(c);put(this,listings,0,0,1790,940);
        String[] time={"Now","Tonight","Next 48 hours"},types={"All","Movies","Sports","Documentaries","Kids"};
        filters(time,periods,false,22);
        filters(types,genres,true,102);
        grid=new FrameLayout(c);put(listings,grid,80,190,GRID_WIDTH,GRID_HEIGHT);
        message=text("",24,VelaTheme.SECONDARY);message.setMaxLines(3);message.setGravity(Gravity.CENTER);put(listings,message,180,388,1446,144);
        previous=button("‹  "+L10n.text("Previous"),()->page(-1));next=button(L10n.text("Next")+"  ›",()->page(1));put(listings,previous,80,848,230,60);put(listings,next,1496,848,230,60);count=text("",21,VelaTheme.SECONDARY);count.setGravity(Gravity.CENTER);put(listings,count,650,852,500,52);
        for(TextView pager:new TextView[]{previous,next})pager.setOnKeyListener((v,k,e)->{if(!arrow(k))return false;if(e.getAction()==KeyEvent.ACTION_DOWN){if(k==KeyEvent.KEYCODE_DPAD_UP)focusCard(Math.min(focused,cards.size()-1));else if(k==KeyEvent.KEYCODE_DPAD_LEFT){if(v==next&&previous.isEnabled())previous.requestFocus();else host.navigation();}else if(k==KeyEvent.KEYCODE_DPAD_RIGHT&&next.isEnabled())next.requestFocus();}return true;});
        overlay=new FrameLayout(c);overlay.setVisibility(GONE);put(this,overlay,0,0,1790,940);request(false);
    }
    private void filters(String[] labels,TextView[] controls,boolean type,int y){
        int x=80;
        for(int i=0;i<controls.length;i++){
            int index=i;
            TextView control=button(L10n.text(labels[i]),()->{
                if(type)filter(mode,index);else filter(index,genre);
            });
            controls[i]=control;
            if(!type)control.setTypeface(Ui.semibold);
            int content=(int)Math.ceil(control.getPaint().measureText(control.getText().toString()));
            int width=Math.max(type?132:166,content+(type?66:76));
            put(listings,control,x,y,width,type?54:58);
            x+=width+12;
            control.setOnKeyListener((v,k,e)->filterKey(type,index,k,e));
        }
    }
    private TextView text(String label,int size,int color){TextView v=new TextView(getContext());v.setText(label);v.setTextSize(TypedValue.COMPLEX_UNIT_PX,size*VelaReading.scale(getContext()));v.setTypeface(Ui.medium);v.setTextColor(color);v.setIncludeFontPadding(false);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
    private void put(FrameLayout root,View v,int x,int y,int w,int h){LayoutParams p=new LayoutParams(w,h);p.leftMargin=x;p.topMargin=y;root.addView(v,p);}
    private TextView button(String label,Runnable action){TextView v=text(label,21,VelaTheme.WHITE);v.setId(View.generateViewId());v.setGravity(Gravity.CENTER);v.setPadding(12,6,12,6);v.setSingleLine();v.setEllipsize(TextUtils.TruncateAt.END);v.setFocusable(true);v.setFocusableInTouchMode(true);v.setDefaultFocusHighlightEnabled(false);v.setOnFocusChangeListener((w,f)->{if(f)host.focused();VelaPlayerUi.control(v,v.isSelected(),true);});v.setOnClickListener(w->action.run());return v;}
    private boolean arrow(int k){return k>=KeyEvent.KEYCODE_DPAD_UP&&k<=KeyEvent.KEYCODE_DPAD_RIGHT;}
    private boolean filterKey(boolean type,int at,int key,KeyEvent event){if(!arrow(key))return false;if(event.getAction()==KeyEvent.ACTION_DOWN){TextView[] row=type?genres:periods;if(key==KeyEvent.KEYCODE_DPAD_LEFT){if(at==0)host.navigation();else row[at-1].requestFocus();}else if(key==KeyEvent.KEYCODE_DPAD_RIGHT){if(at+1<row.length)row[at+1].requestFocus();else if(!type)back.requestFocus();}else if(key==KeyEvent.KEYCODE_DPAD_UP){if(type)periods[mode].requestFocus();else back.requestFocus();}else if(type){if(!cards.isEmpty())focusCard(0);else if(next.isEnabled())next.requestFocus();else if(previous.isEnabled())previous.requestFocus();}else genres[genre].requestFocus();}return true;}
    private void filter(int mode,int genre){if(this.mode==mode&&this.genre==genre&&(loading||!cards.isEmpty()))return;this.mode=mode;this.genre=genre;batch=slice=ordinal=focused=0;lastSlice=advancing=refreshing=false;request(false);}
    private void skin(){
        for(int row=0;row<2;row++){
            TextView[] all=row==0?periods:genres;
            for(int i=0;i<all.length;i++){
                TextView v=all[i];
                if(v==null)continue;
                boolean selected=i==(row==0?mode:genre);
                v.setSelected(selected);
                VelaPlayerUi.control(v,selected,true);
            }
        }
        for(TextView v:new TextView[]{back,previous,next})if(v!=null)VelaPlayerUi.control(v,false,true);
    }
    void focusFirst(){periods[mode].requestFocus();}
    private void request(boolean focus){if(closed||paused)return;focusResults=focus;loading=true;groups.clear();more=false;if(art!=null)art.clear();grid.removeAllViews();cards.clear();message.setText(L10n.text("Loading programmes…"));message.setVisibility(VISIBLE);pager();skin();host.load(mode,genre,batch);}
    void accept(List<VelaShows.Airing> raw){
        if(closed||paused)return;
        loading=false;
        VelaShows.Airing anchor=null;
        if(refreshing){
            focusResults=grid.hasFocus();
            if(focusResults)anchor=cards.get(focused).programme;
        }
        boolean probing=advancing;
        advancing=refreshing=false;
        // A full batch isn't proof there is another one. Keep the current cards on an empty probe.
        if(probing&&raw.isEmpty()){
            boolean restore=next.hasFocus();
            more=false;pager();if(restore)focusCard(focused);return;
        }
        if(probing){batch++;ordinal++;slice=focused=0;focusResults=next.hasFocus()||grid.hasFocus();}
        more=raw.size()>=24;
        Map<String,List<VelaShows.Airing>> grouped=new LinkedHashMap<>();
        for(int i=0;i<Math.min(24,raw.size());i++){
            VelaShows.Airing p=raw.get(i);
            String key=p.start+"|"+p.end+"|"+(p.eventId.isEmpty()?VelaWorkspace.normal(p.title)+"|"+TvChannelNames.match(p.channel):p.eventId);
            grouped.computeIfAbsent(key,k->new ArrayList<>()).add(p);
        }
        groups.clear();groups.addAll(grouped.values());
        if(lastSlice){slice=Math.max(0,(groups.size()-1)/6);lastSlice=false;}
        int oldSlice=slice;
        slice=Math.max(0,Math.min(slice,Math.max(0,(groups.size()-1)/6)));
        if(anchor!=null){
            for(int i=0;i<groups.size();i++){
                VelaShows.Airing p=groups.get(i).get(0);
                if(p.start==anchor.start&&p.channel.equals(anchor.channel)&&p.title.equals(anchor.title)
                        &&p.channelKey.equals(anchor.channelKey)){
                    slice=i/6;focused=i%6;break;
                }
            }
        }
        ordinal=Math.max(0,ordinal+slice-oldSlice);
        if(sheet==null)render();else pager();
    }
    void error(String text){
        if(closed)return;
        if(sheet!=null){
            boolean interrupted=opening&&switchButton!=null&&resolved==null;
            opening=false;
            sheet.hint(text);
            if(interrupted)prepareSwitch(sheet,switchButton,detail);
            return;
        }
        loading=false;lastSlice=false;
        if(refreshing){refreshing=false;return;}
        if(advancing){
            advancing=false;pager();
            Toast.makeText(getContext(),text,Toast.LENGTH_SHORT).show();return;
        }
        message.setText(text);message.setVisibility(VISIBLE);pager();
        if(focusResults)genres[genre].requestFocus();
        focusResults=false;
    }
    private VelaProgrammeArt art(){if(art==null)art=new VelaProgrammeArt(getContext(),this);return art;}
    private int columns;
    private static final int GRID_WIDTH=1646,GRID_HEIGHT=616,GUTTER=22;
    private int cardWidth,cardHeight;
    private final SimpleDateFormat hour=new SimpleDateFormat("HH:mm",Ui.locale());
    private final SimpleDateFormat day=new SimpleDateFormat("EEE d MMM",Ui.locale());
    private final Date stamp=new Date();
    private String stamp(SimpleDateFormat format,long second){
        stamp.setTime(second*1000);
        return format.format(stamp);
    }
    private void render(){
        if(closed||paused)return;
        columns=VelaReading.scale(getContext())>1.12f?2:3;
        int rows=6/columns;
        cardWidth=(GRID_WIDTH-(columns-1)*GUTTER)/columns;
        cardHeight=(GRID_HEIGHT-(rows-1)*GUTTER)/rows;
        if(art!=null)art.clear();
        grid.removeAllViews();cards.clear();
        message.setVisibility(groups.isEmpty()?VISIBLE:GONE);
        message.setText(L10n.text("No matching broadcasts in the saved guide. Change the filter or refresh Television."));
        int start=slice*6;
        for(int i=start;i<Math.min(start+6,groups.size());i++){
            int index=i-start;
            Card card=new Card(groups.get(i),index);
            put(grid,card,index%columns*(cardWidth+GUTTER),index/columns*(cardHeight+GUTTER),cardWidth,cardHeight);
            cards.add(card);card.bind();
        }
        pager();
        if(focusResults)focusCard(focused);
        focusResults=false;
    }
    private void pager(){boolean before=!loading&&(batch>0||slice>0),after=!loading&&(slice*6+6<groups.size()||more);previous.setEnabled(before);previous.setFocusable(before);previous.setAlpha(before?1:.3f);next.setEnabled(after);next.setFocusable(after);next.setAlpha(after?1:.3f);previous.setVisibility(before?VISIBLE:INVISIBLE);next.setVisibility(after?VISIBLE:INVISIBLE);
        count.setText(before||after?L10n.text("Page")+" "+(ordinal+1):"");
    }
    private void page(int direction){
        if(loading)return;
        if(direction>0&&slice*6+6>=groups.size()){
            if(!more)return;
            advancing=loading=true;
            count.setText(L10n.text("Loading programmes…"));
            host.load(mode,genre,batch+1);
            return;
        }
        if(direction<0&&slice==0&&batch==0)return;
        ordinal=Math.max(0,ordinal+direction);focused=0;
        if(direction<0&&slice==0){batch--;lastSlice=true;request(true);}
        else{slice+=direction;focusResults=true;render();}
    }
    private void focusCard(int index){if(cards.isEmpty()){genres[genre].requestFocus();return;}cards.get(Math.max(0,Math.min(index,cards.size()-1))).requestFocus();}
    /** Simulcasts share the programme, never the channel's identity. */
    private static String picture(List<VelaShows.Airing> variants){
        for(VelaShows.Airing p:variants)if(!p.image.isEmpty()&&!p.image.equals(p.logo))return p.image;
        return "";
    }

    /** Draw both fades on the photo itself. No additional image buffers or blurred copies. */
    private static final class Backdrop extends ImageView {
        private final Matrix transform=new Matrix();
        private final Paint falloff=new Paint();
        private LinearGradient vertical,side;
        private RadialGradient corner;
        private final boolean withLogo,roomy;
        Backdrop(Context c,boolean logo,boolean roomy){
            super(c);withLogo=logo;this.roomy=roomy;setScaleType(ScaleType.MATRIX);
        }
        @Override public void setImageDrawable(android.graphics.drawable.Drawable drawable){
            super.setImageDrawable(drawable);
            if(drawable==null){vertical=side=null;corner=null;falloff.setShader(null);return;}
            frame();
        }
        @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
            super.onSizeChanged(w,h,oldW,oldH);frame();
        }
        private void frame(){
            android.graphics.drawable.Drawable d=getDrawable();
            int w=getWidth(),h=getHeight();
            if(d==null||w<=0||h<=0||d.getIntrinsicWidth()<=0||d.getIntrinsicHeight()<=0)return;
            float sw=d.getIntrinsicWidth(),sh=d.getIntrinsicHeight();
            // Bias framing toward faces. A portrait or a wide large-text tile blends into graphite.
            float scale=Math.max(h/sh,Math.min(w/sw,1.30f*h/sh));
            float left=w-sw*scale;
            transform.setScale(scale,scale);
            transform.postTranslate(left>0?left:left*.5f,(h-sh*scale)*.16f);
            setImageMatrix(transform);
            vertical=new LinearGradient(0,0,0,h,
                    new int[]{0xC9090A0D,0x74090A0D,0x0C090A0D,0xAD090A0D,0xF6090A0D},
                    new float[]{0,.17f,.40f,.69f,1},Shader.TileMode.CLAMP);
            // Let the station mark read against bright artwork without a badge.
            if(withLogo)corner=new RadialGradient(w-(roomy?88:85),roomy?57:h*.5f,roomy?152:174,
                    0xC4050608,0x00050608,Shader.TileMode.CLAMP);
            side=left>1?new LinearGradient(left,0,left+Math.min(sw*scale*.43f,w*.31f),0,
                    0xFF171819,0x00171819,Shader.TileMode.CLAMP)
                    :new LinearGradient(0,0,w,0,0x83090A0D,0x00090A0D,Shader.TileMode.CLAMP);
        }
        @Override protected void onDraw(Canvas c){
            if(getDrawable()==null||vertical==null)return;
            super.onDraw(c);
            falloff.setShader(side);c.drawRect(0,0,getWidth(),getHeight(),falloff);
            falloff.setShader(vertical);c.drawRect(0,0,getWidth(),getHeight(),falloff);
            if(corner!=null){
                falloff.setShader(corner);
                c.drawRect(getWidth()-260,0,getWidth(),Math.min(280,getHeight()),falloff);
            }
        }
    }

    private final class Card extends FrameLayout {
        final List<VelaShows.Airing> variants;final VelaShows.Airing programme;final int index;
        final TextView title,channel,timing;
        final ImageView image;
        final Backdrop backdrop;
        final ProgressBar progress;
        final String schedule,photo;
        Card(List<VelaShows.Airing> variants,int index){
            super(VelaDiscoveryView.this.getContext());this.variants=variants;programme=variants.get(0);this.index=index;
            setId(View.generateViewId());setFocusable(true);setFocusableInTouchMode(true);setDefaultFocusHighlightEnabled(false);
            boolean roomy=columns==3,logo=!programme.logo.isEmpty();
            photo=picture(variants);
            int width=cardWidth,height=cardHeight;
            int edge=roomy?30:24;
            int logoWidth=roomy?116:122,logoHeight=roomy?66:76;
            int logoX=width-edge-logoWidth;
            GradientDrawable surface=new GradientDrawable(GradientDrawable.Orientation.TR_BL,
                    new int[]{0xFF373739,0xFF242426,0xFF19191B});
            surface.setCornerRadius(26);setBackground(surface);setClipToOutline(true);
            String range=stamp(hour,programme.start)+"–"+stamp(hour,programme.end);
            schedule=mode==2?stamp(day,programme.start)+"  ·  "+range:range;
            backdrop=photo.isEmpty()?null:new Backdrop(getContext(),logo,roomy);
            if(backdrop!=null)put(this,backdrop,0,0,width,height);
            image=new ImageView(getContext()){
                @Override public void setImageDrawable(android.graphics.drawable.Drawable drawable){
                    super.setImageDrawable(drawable);
                    if(drawable==null){setBackground(null);setPadding(0,0,0,0);}
                }
                @Override public void setImageBitmap(Bitmap bitmap){
                    super.setImageBitmap(bitmap);
                    boolean dark=VelaPlayerUi.needsContrast(bitmap);
                    int pad=dark?7:0;
                    int inset=dark?Math.max(0,logoWidth-2*pad-Math.round(
                            (logoHeight-2*pad)*bitmap.getWidth()/(float)bitmap.getHeight())):0;
                    setPadding(inset+pad,pad,pad,pad);
                    setBackground(dark?new android.graphics.drawable.InsetDrawable(
                            VelaTheme.shape(0xEEF8F8F8,16),inset,0,0,0):null);
                }
            };
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            if(logo)put(this,image,logoX,roomy?24:(height-logoHeight)/2,logoWidth,logoHeight);
            int full=width-2*edge,besideLogo=logo?logoX-edge-22:full;
            int bodyWidth=roomy?full:besideLogo;
            String name=programme.channel+(variants.size()>1?"  +"+(variants.size()-1):"");
            channel=text(name,roomy?23:21,VelaTheme.WHITE);
            channel.setSingleLine();channel.setEllipsize(TextUtils.TruncateAt.END);channel.setTypeface(Ui.semibold);
            put(this,channel,edge,roomy?24:10,besideLogo,36);
            if(roomy){
                TextView hours=text(schedule,20,VelaTheme.SECONDARY);
                hours.setSingleLine();hours.setEllipsize(TextUtils.TruncateAt.END);
                put(this,hours,edge,64,besideLogo,32);
                if(backdrop!=null){hours.setTextColor(0xFFE7E9E8);VelaPlayerUi.legible(hours);}
            }
            title=text(programme.title,roomy?35:25,VelaTheme.WHITE);
            title.setTypeface(Ui.displaySemibold);title.setLineSpacing(0,.96f);title.setMaxLines(2);
            title.setEllipsize(TextUtils.TruncateAt.END);title.setLetterSpacing(-.018f);
            if(roomy)title.setGravity(Gravity.BOTTOM);
            put(this,title,edge,roomy?112:46,bodyWidth,roomy?96:82);
            timing=text("",roomy?21:19,cue);timing.setSingleLine();timing.setEllipsize(TextUtils.TruncateAt.END);
            put(this,timing,edge,roomy?218:129,bodyWidth,34);
            if(backdrop!=null){VelaPlayerUi.legible(channel);VelaPlayerUi.legible(title);VelaPlayerUi.legible(timing);}
            progress=new ProgressBar(getContext(),null,android.R.attr.progressBarStyleHorizontal);progress.setMax(1000);
            progress.setProgressTintList(android.content.res.ColorStateList.valueOf(cue));
            progress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x32FFFFFF));
            put(this,progress,edge,height-(roomy?28:18),full,5);
            time();
            setOnFocusChangeListener((v,f)->{
                if(f){focused=index;host.focused();}
                setForeground(f?VelaTheme.artworkFocus(VelaReading.accent(getContext()),26):null);
            });
            setOnClickListener(v->show(variants));setOnKeyListener((v,k,e)->{if(!arrow(k))return false;if(e.getAction()==KeyEvent.ACTION_DOWN){if(k==KeyEvent.KEYCODE_DPAD_LEFT){if(index%columns==0)host.navigation();else focusCard(index-1);}else if(k==KeyEvent.KEYCODE_DPAD_RIGHT)focusCard(index%columns<columns-1&&index+1<cards.size()?index+1:index);else if(k==KeyEvent.KEYCODE_DPAD_UP){if(index<columns)genres[genre].requestFocus();else focusCard(index-columns);}else if((index/columns+1)*columns<cards.size())focusCard(index+columns);else if(next.isEnabled())next.requestFocus();else if(previous.isEnabled())previous.requestFocus();}return true;});}
        void bind(){
            if(!programme.logo.isEmpty())art().bind(image,programme.logo,192,112);
            if(backdrop!=null)art().bind(backdrop,photo,512,288);
        }
        void time(){
            long now=System.currentTimeMillis()/1000;
            boolean live=programme.start<=now&&programme.end>now;
            if(live){
                timing.setText((columns==3?L10n.text("On now"):schedule)+"  ·  "+remaining((programme.end-now+59)/60));
                progress.setProgress((int)(1000d*(now-programme.start)/(programme.end-programme.start)));
            }else{
                String state=programme.end<=now?L10n.text("Ended"):TvTimelineView.startsIn(programme.start-now);
                timing.setText(columns==3?state:schedule+"  ·  "+state);
            }
            timing.setTextColor(live?cue:VelaTheme.SECONDARY);
            progress.setVisibility(live?VISIBLE:INVISIBLE);
            setContentDescription(programme.title+", "+channel.getText()+", "+(columns==3?schedule+", ":"")+timing.getText());
        }
    }
    void show(VelaShows.Airing p){show(Collections.singletonList(p));}
    private static String remaining(long minutes){return L10n.text("Remaining ")+(minutes>=60?minutes/60+" h"+(minutes%60==0?"":" "+minutes%60+" min"):minutes+" min");}
    private boolean choosing,opening;
    private int station=-1;
    private TextView switchButton;
    private VelaAutoTune.Plan resolved;
    private VelaShows.Airing detail;
    private void show(List<VelaShows.Airing> variants){show(variants,-1);}
    private void beginSheet(){
        if(advancing||refreshing){advancing=refreshing=loading=false;pager();}
        host.cancel();
        if(art!=null)art.clear();
        switchButton=null;resolved=null;opening=false;
        overlay.removeAllViews();overlay.setVisibility(VISIBLE);
    }
    private void show(List<VelaShows.Airing> variants,int choice){
        if(closed)return;
        beginSheet();
        choosing=false;selected=variants;station=choice;
        boolean group=choice<0&&variants.size()>1;
        VelaShows.Airing p=detail=variants.get(Math.max(0,choice));
        String time=stamp(day,p.start)+"  ·  "+stamp(hour,p.start)+"–"+stamp(hour,p.end);
        String photo=picture(variants);
        String image=photo.isEmpty()?p.logo:photo;
        VelaContentDetails card=sheet=new VelaContentDetails(getContext(),p.title,p.channel+"  ·  "+time,p.description,0);
        card.broadcast(!image.isEmpty());
        if(photo.isEmpty())card.image.setPadding(34,24,34,24);
        card.heading.setTypeface(Ui.displaySemibold);
        put(overlay,card,200,120,1390,660);
        if(!image.isEmpty())art().bind(card.image,image);
        TextView open=card.action(L10n.text(group?"Choose a channel":"Watch channel live"),"",()->{
            if(group)channels(variants);else if(!opening){opening=true;host.open(p);}
        });
        long now=System.currentTimeMillis()/1000;
        if(!group&&!p.source.isEmpty()&&!p.channelKey.isEmpty()&&p.start>now&&p.start-now<=VelaAutoTune.HORIZON){
            TextView control=switchButton=card.action(L10n.text("Switch when it starts"),"",()->{});
            control.setEnabled(false);control.setFocusable(false);control.setAlpha(.46f);
            prepareSwitch(card,control,p);
        }
        refreshDetail();
        TextView[] save={null},follow={null};
        save[0]=card.action(saveTitle(p),"",()->{
            try{
                VelaWatchlist.toggle(getContext(),VelaWatchlist.airing(p));
                card.updateAction(save[0],saveTitle(p));
                card.hint(L10n.text("Watch later updated"));
            }catch(Exception unavailable){card.hint(L10n.text("Could not save this item."));}
        });
        follow[0]=card.action(followTitle(p),"",()->{
            VelaShows.toggle(getContext(),p.title);VelaShows.remember(getContext(),variants);
            card.updateAction(follow[0],followTitle(p));
        });
        card.action(L10n.text("Back"),"",this::back);
        open.requestFocus();listings.setVisibility(INVISIBLE);back.setVisibility(INVISIBLE);
    }
    private void prepareSwitch(VelaContentDetails card,TextView control,VelaShows.Airing p){
        host.prepare(p,plan->{
            if(closed||paused||sheet!=card||switchButton!=control)return;
            if(plan==null){card.hint(L10n.text("This channel is no longer available."));return;}
            if(p.start<=System.currentTimeMillis()/1000){refreshDetail();return;}
            resolved=plan;
            control.setEnabled(true);control.setFocusableInTouchMode(true);control.setAlpha(1);
            VelaAutoTune.bind(card,control,plan,()->TvTimelineView.startsIn(p.start-System.currentTimeMillis()/1000));
        });
    }
    private String saveTitle(VelaShows.Airing p){
        return L10n.text(VelaWatchlist.contains(getContext(),VelaWatchlist.airingId(p))?"Remove from Watch later":"Save for later");
    }
    private String followTitle(VelaShows.Airing p){
        return L10n.text(VelaShows.follows(getContext(),p.title)?"Stop following":"Follow programme");
    }
    private void refreshDetail(){
        VelaShows.Airing p=detail;
        long now=System.currentTimeMillis()/1000;
        boolean live=p.start<=now&&now<p.end;
        sheet.broadcastProgress(live?(float)(now-p.start)/(p.end-p.start):-1);
        if(now<p.start){
            if(resolved==null||VelaAutoTune.choice(getContext(),resolved)==null)
                sheet.notice(TvTimelineView.startsIn(p.start-now));
            return;
        }
        if(switchButton!=null){
            if(switchButton.hasFocus())sheet.actions.getChildAt(0).requestFocus();
            sheet.actions.removeView(switchButton);switchButton=null;resolved=null;
            sheet.hint("");
        }
        sheet.notice(live?L10n.text("On now")+"  ·  "+remaining((p.end-now+59)/60):L10n.text("Ended"));
    }
    private void channels(List<VelaShows.Airing> group){
        beginSheet();choosing=true;
        VelaShows.Airing p=group.get(0);
        sheet=new VelaContentDetails(getContext(),p.title,L10n.text("Choose a channel"),p.description,-1);
        sheet.broadcast(false);sheet.listActions();put(overlay,sheet,200,120,1390,660);
        for(int i=0;i<group.size();i++){
            int index=i;
            VelaShows.Airing row=group.get(i);
            sheet.action(row.channel,"",()->{
                if(row.start>System.currentTimeMillis()/1000)show(group,index);
                else host.open(row);
            });
        }
        sheet.actions.getChildAt(Math.max(0,station)).requestFocus();
    }
    private void dismiss(){
        host.cancel();choosing=false;selected=null;detail=null;switchButton=null;resolved=null;sheet=null;station=-1;
        overlay.setVisibility(GONE);overlay.removeAllViews();listings.setVisibility(VISIBLE);back.setVisibility(VISIBLE);
        if(loading){request(true);return;}
        restoreGrid(true);
    }
    private void restoreGrid(boolean focus){
        // Detail owns the only active artwork requests. Reuse the six views once it closes.
        if(art!=null)art.clear();
        for(Card card:cards)card.bind();
        if(focus)focusCard(focused);
        tickCards();
    }
    boolean back(){
        if(sheet==null)return false;
        if(choosing)show(selected);
        else if(station>=0)channels(selected);
        else dismiss();
        return true;
    }
    void pause(){paused=true;removeCallbacks(minute);if(art!=null){art.close();art=null;}}
    void resume(){
        if(closed)return;
        paused=false;
        if(choosing)channels(selected);
        else if(selected!=null)show(selected,station);
        else if(advancing||refreshing){advancing=refreshing=loading=false;pager();restoreGrid(false);}
        else if(loading)request(focusResults);
        else restoreGrid(false);
        removeCallbacks(minute);postDelayed(minute,60000-System.currentTimeMillis()%60000);
    }
    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();removeCallbacks(minute);postDelayed(minute,60000-System.currentTimeMillis()%60000);}
    @Override protected void onDetachedFromWindow(){removeCallbacks(minute);super.onDetachedFromWindow();}
    @Override public void close(){if(closed)return;closed=true;pause();groups.clear();cards.clear();selected=null;overlay.removeAllViews();grid.removeAllViews();}
}
