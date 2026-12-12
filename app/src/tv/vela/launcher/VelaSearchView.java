package tv.vela.launcher;

import android.app.Activity;
import android.content.Intent;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.text.*;
import android.util.TypedValue;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import java.util.*;

/** Six native results at a time. Library art shares Home's loader; TV art is page-scoped. */
final class VelaSearchView extends FrameLayout {
    interface Host {
        void search(String query);void voice();void settings();void close();void navigation();boolean header(View from);
        void open(VelaHub.Hit hit);void save(VelaHub.Hit hit);void next(int direction);void focused();
        default Runnable artwork(VelaHub.Hit hit,ImageView target,int width,int height){return null;}
    }
    private final Activity activity;private final Host host;
    private final int pearl,cue;
    final EditText input;private final TextView count,empty,previous,next,back;
    private final FrameLayout cards;private final View[] filters=new View[5];
    private final View activeLine;
    private final ArrayList<VelaHub.Hit> all=new ArrayList<>(),visible=new ArrayList<>();
    private final ArrayList<View> tiles=new ArrayList<>();
    private final ArrayList<Runnable> imageRequests=new ArrayList<>();
    private VelaProgrammeArt programmeArt;
    private final int pageSize;private String lastQuery="";private int filter,localPage,backendPage;private boolean more,loading,closed,partial;
    private final String[] kinds={"All results","Library","Television","Apps","HDMI"};
    VelaSearchView(Activity a,Host host,String query){
        super(a);activity=a;this.host=host;pageSize=VelaReading.scale(a)>1.12f?4:6;
        int accent=VelaReading.accent(a);
        pearl=VelaTheme.pearl(accent);cue=VelaTheme.cue(accent);
        View field=new View(a);field.setBackground(VelaTheme.shape(VelaTheme.CARD,26));
        put(this,field,78,20,1650,88);
        for(int x:new int[]{1246,1480}){
            View separator=new View(a);separator.setBackgroundColor(VelaTheme.tint(VelaTheme.WHITE,44));
            put(this,separator,x,44,2,40);
        }
        input=new EditText(a);input.setText(query);input.setSingleLine();input.setDefaultFocusHighlightEnabled(false);
        input.setTextSize(TypedValue.COMPLEX_UNIT_PX,31*VelaReading.scale(a));input.setTypeface(Ui.medium);
        input.setHint(L10n.text("What do you want to find?"));input.setPadding(22,0,22,0);
        input.setBackground(VelaTheme.category(accent));
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(80)});
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        input.setOnEditorActionListener((v,action,e)->{host.search(input.getText().toString().trim());return true;});
        TypeIcon lens=new TypeIcon(TypeIcon.SEARCH);lens.setBounds(0,0,38,38);
        input.setCompoundDrawables(lens,null,null,null);input.setCompoundDrawablePadding(20);
        styleInput(lens,false);
        input.setOnFocusChangeListener((v,f)->{if(f)host.focused();styleInput(lens,f);});
        put(this,input,84,26,1154,76);
        TextView search=button(L10n.text("Search"),()->host.search(input.getText().toString().trim()));
        search.setTypeface(Ui.semibold);put(this,search,1256,26,216,76);
        TextView voice=button(L10n.text("Speak"),host::voice);
        TypeIcon mic=new TypeIcon(TypeIcon.MIC);mic.color(cue);mic.setBounds(0,0,32,32);
        voice.setCompoundDrawables(mic,null,null,null);voice.setCompoundDrawablePadding(12);
        centerAction(voice,232);put(this,voice,1490,26,232,76);
        activeLine=new View(a);activeLine.setBackground(VelaTheme.shape(cue,2));
        put(this,activeLine,0,194,44,4);
        int x=78;
        int[] widths=new int[filters.length];int total=0;
        Paint chip=new Paint(Paint.ANTI_ALIAS_FLAG);
        chip.setTypeface(Ui.semibold);chip.setTextSize(23*VelaReading.scale(a));
        for(int i=0;i<filters.length;i++){
            widths[i]=Math.max(138,(int)Math.ceil(chip.measureText(L10n.text(kinds[i])))+62);
            total+=widths[i];
        }
        for(int i=0;i<filters.length;i++){
            final int at=i;
            TextView v=button(L10n.text(kinds[i]),()->chooseFilter(at));
            v.setTextSize(TypedValue.COMPLEX_UNIT_PX,23*VelaReading.scale(a));
            v.setOnFocusChangeListener((w,f)->{if(f)host.focused();paintFilters();});
            int width=widths[i]*Math.min(1140,total)/total;
            put(this,v,x,128,width,64);x+=width+12;filters[i]=v;
            v.setOnKeyListener((view,key,event)->{
                if(event.getAction()!=KeyEvent.ACTION_DOWN)return false;
                if(key==KeyEvent.KEYCODE_DPAD_DOWN){if(tiles.isEmpty())focusFooter();else focusFirst();return true;}
                if(key==KeyEvent.KEYCODE_DPAD_UP){input.requestFocus();return true;}
                if(key==KeyEvent.KEYCODE_DPAD_LEFT&&at==0){host.navigation();return true;}
                return false;
            });
        }
        TextView prefs=button(L10n.text("Voice and search"),host::settings);
        prefs.setTextSize(TypedValue.COMPLEX_UNIT_PX,22*VelaReading.scale(a));
        actionIcon(prefs,VelaTheme.Mark.TUNE);
        int prefsWidth=Math.min(416,Math.round(prefs.getPaint().measureText(prefs.getText().toString()))+90);
        centerAction(prefs,prefsWidth);put(this,prefs,1728-prefsWidth,128,prefsWidth,64);
        cards=new FrameLayout(a);put(this,cards,78,222,1650,604);
        empty=label(L10n.text("Search your library, channels, apps and inputs."),29,VelaTheme.SECONDARY);
        empty.setMaxLines(3);empty.setGravity(Gravity.CENTER);empty.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        TypeIcon hint=new TypeIcon(TypeIcon.SEARCH);hint.color(cue);hint.setBounds(0,0,84,84);
        empty.setCompoundDrawables(null,hint,null,null);empty.setCompoundDrawablePadding(16);
        put(cards,empty,135,174,1380,214);
        count=label("",22,VelaTheme.SECONDARY);count.setMaxLines(2);count.setEllipsize(TextUtils.TruncateAt.END);
        count.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);put(this,count,78,846,940,78);
        previous=button("‹  "+L10n.text("Previous"),()->move(-1));next=button(L10n.text("Next")+"  ›",()->move(1));
        back=button(L10n.text("Back"),host::close);actionIcon(back,VelaTheme.Mark.BACK);
        centerAction(back,186);put(this,back,1046,852,186,66);
        put(this,previous,1252,852,226,66);put(this,next,1498,852,230,66);
        for(View action:new View[]{back,previous,next})action.setOnKeyListener((v,key,event)->{
            if(key!=KeyEvent.KEYCODE_DPAD_UP||!tiles.isEmpty())return false;
            if(event.getAction()==KeyEvent.ACTION_DOWN)filters[filter].requestFocus();
            return true;
        });
        input.setOnKeyListener((v,k,e)->{if(e.getAction()!=KeyEvent.ACTION_DOWN)return false;if(k==KeyEvent.KEYCODE_DPAD_DOWN){filters[filter].requestFocus();return true;}if(k==KeyEvent.KEYCODE_DPAD_UP)return host.header(v);if(k==KeyEvent.KEYCODE_DPAD_LEFT&&input.getSelectionStart()==0&&input.getSelectionEnd()==0){host.navigation();return true;}return false;});
        paintFilters();pager();
    }
    private TextView label(String s,int size,int color){TextView v=new TextView(activity);v.setText(s);v.setTextSize(TypedValue.COMPLEX_UNIT_PX,size*VelaReading.scale(activity));v.setTextColor(secondary(color));v.setTypeface(Ui.medium);v.setIncludeFontPadding(false);v.setGravity(Gravity.CENTER_VERTICAL);return v;}
    private int secondary(int color){return VelaReading.prefs(activity).getBoolean("contrast",false)&&(color==VelaTheme.SECONDARY||color==VelaTheme.MUTED)?0xFFE0E1E8:color;}
    private void styleInput(TypeIcon lens,boolean focus){
        input.setTextColor(focus?VelaTheme.INK:VelaTheme.WHITE);
        input.setHintTextColor(focus?0xFF414847:secondary(VelaTheme.SECONDARY));
        lens.color(focus?VelaTheme.INK:cue);
    }
    private void actionIcon(TextView v,VelaTheme.Mark mark){
        VelaTheme.icon(v,mark,28,cue);
        v.setOnFocusChangeListener((w,f)->{
            if(f)host.focused();
            v.setTextColor(f?VelaTheme.INK:VelaTheme.WHITE);
            VelaTheme.icon(v,mark,28,f?VelaTheme.INK:cue);
        });
    }
    private void centerAction(TextView v,int width){
        int iconWidth=v.getCompoundDrawables()[0].getBounds().width()+v.getCompoundDrawablePadding();
        int pad=Math.max(10,(width-iconWidth-(int)Math.ceil(v.getPaint().measureText(v.getText().toString()))-2)/2);
        v.setPadding(pad,0,pad,0);
    }
    private TextView button(String s,Runnable action){
        TextView v=label(s,24,VelaTheme.WHITE);v.setGravity(Gravity.CENTER);
        v.setSingleLine();v.setEllipsize(TextUtils.TruncateAt.END);
        v.setFocusable(true);v.setFocusableInTouchMode(true);v.setDefaultFocusHighlightEnabled(false);
        v.setBackground(VelaTheme.category(pearl));v.setOnClickListener(w->action.run());
        v.setOnFocusChangeListener((w,f)->{
            if(f)host.focused();
            v.setTextColor(f?VelaTheme.INK:VelaTheme.WHITE);
            Drawable icon=v.getCompoundDrawables()[0];
            if(icon instanceof TypeIcon)((TypeIcon)icon).color(f?VelaTheme.INK:cue);
        });
        return v;
    }
    private void put(FrameLayout parent,View v,int x,int y,int w,int h){LayoutParams p=new LayoutParams(w,h);p.leftMargin=x;p.topMargin=y;parent.addView(v,p);}
    static int kind(VelaHub.Hit h){return h.value instanceof Intent?3:h.value instanceof TvInputs.Entry?4:h.value instanceof LiveTvData.Channel||h.value instanceof VelaShows.Airing?2:1;}
    private void paintFilters(){
        for(int i=0;i<filters.length;i++){
            TextView v=(TextView)filters[i];if(v==null)continue;
            boolean focus=v.hasFocus(),selected=i==filter;
            v.setSelected(selected);
            if(selected){
                LayoutParams bounds=(LayoutParams)v.getLayoutParams();
                activeLine.setTranslationX(bounds.leftMargin+(bounds.width-44)/2f);
                activeLine.setVisibility(focus?INVISIBLE:VISIBLE);
            }
            v.setTextColor(focus?VelaTheme.INK:selected?VelaTheme.WHITE:secondary(VelaTheme.SECONDARY));
            v.setTypeface(selected?Ui.displaySemibold:Ui.medium);
        }
    }
    void loading(String query){if(!lastQuery.isEmpty()&&!query.equals(lastQuery)){filter=0;paintFilters();}lastQuery=query;loading=true;all.clear();visible.clear();releaseCards();empty.setText(L10n.text("Searching…"));empty.setVisibility(VISIBLE);count.setText("");pager();}
    void idle(){lastQuery="";loading=false;more=false;localPage=backendPage=0;releaseCards();all.clear();visible.clear();empty.setText(L10n.text("Search your library, channels, apps and inputs."));empty.setVisibility(VISIBLE);count.setText("");pager();}
    void error(int page){loading=false;more=false;localPage=0;backendPage=page;empty.setText(L10n.text("Could not search. Try again."));empty.setVisibility(VISIBLE);pager();}
    void results(java.util.List<VelaHub.Hit> values,int page,boolean hasMore,boolean returningToPreviousPage){
        if(closed)return;
        loading=false;
        partial=false;
        all.clear();
        all.addAll(values.subList(0,Math.min(96,values.size())));
        backendPage=page;
        more=hasMore||values.size()>96;
        filterResults();
        localPage=returningToPreviousPage?Math.max(0,visible.size()-1)/pageSize:0;
        boolean editingDraft=input.hasFocus()&&!lastQuery.equals(input.getText().toString().trim());
        render(hasFocus()&&!editingDraft);
    }
    private void filterResults(){
        visible.clear();
        for(VelaHub.Hit hit:all)if(filter==0||kind(hit)==filter)visible.add(hit);
    }
    private void chooseFilter(int at){filter=at;localPage=0;paintFilters();if(!all.isEmpty()){filterResults();render(false);}}
    void pause(){for(Runnable cancel:imageRequests)cancel.run();imageRequests.clear();if(programmeArt!=null){programmeArt.close();programmeArt=null;}for(View v:tiles)if(v instanceof ViewGroup){View icon=((ViewGroup)v).getChildAt(0);if(icon instanceof ImageView)((ImageView)icon).setImageDrawable(null);}}
    private void releaseCards(){pause();for(View v:tiles)cards.removeView(v);tiles.clear();}
    private void render(boolean focus){
        releaseCards();int start=localPage*pageSize;
        for(int i=start;i<Math.min(start+pageSize,visible.size());i++)addCard(visible.get(i),i-start);
        empty.setVisibility(tiles.isEmpty()?VISIBLE:GONE);empty.setText(all.isEmpty()?L10n.text("No matches. Try another name."):L10n.text("No matches in this category."));
        updateCount();
        pager();
        if(focus&&!tiles.isEmpty()&&isShown())tiles.get(0).requestFocus();
    }
    private void updateCount(){
        int start=localPage*pageSize;
        String text=visible.isEmpty()?L10n.text("No results"):L10n.text("Results")+" "+(start+1)+"–"+Math.min(start+pageSize,visible.size())+" / "+visible.size();
        if(backendPage>0||more)text+="  ·  "+L10n.text("Page ")+(backendPage+1);
        if(partial)text+="  ·  "+L10n.text("Some sources are unavailable. Try again.");
        count.setText(text);
    }
    private void addCard(VelaHub.Hit hit,int i){
        FrameLayout tile=new FrameLayout(activity);tile.setFocusable(true);tile.setFocusableInTouchMode(true);
        tile.setDefaultFocusHighlightEnabled(false);tile.setBackground(VelaTheme.option(pearl));
        int typeId=kind(hit),tileHeight=pageSize==4?280:184;boolean library=typeId==1;
        ResultArt icon=new ResultArt(activity,typeId);icon.setScaleType(ImageView.ScaleType.FIT_CENTER);icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);Drawable image=null;
        if(hit.value instanceof Intent)try{Intent intent=(Intent)hit.value;if(intent.getComponent()!=null)image=activity.getPackageManager().getActivityIcon(intent.getComponent());}catch(Exception unavailable){}
        icon.setImageDrawable(image);
        // Keep titles on one axis while posters, logos and stills retain their proportions.
        boolean large=pageSize==4;
        int slot=large?200:156;
        int artWidth=slot,artHeight=slot;
        if(library){
            artHeight=tileHeight-28;artWidth=artHeight*2/3;
        }else if(hit.value instanceof VelaShows.Airing&&!((VelaShows.Airing)hit.value).image.isEmpty()){
            artHeight=artWidth*3/4;icon.setScaleType(ImageView.ScaleType.CENTER_CROP);
        }else{
            artHeight=artWidth=large?160:132;
            icon.setPadding(14,14,14,14);
        }
        icon.placeholder.color(cue);icon.setBackground(VelaTheme.shape(VelaTheme.CARD,13));
        icon.setClipToOutline(true);put(tile,icon,16+(slot-artWidth)/2,(tileHeight-artHeight)/2,artWidth,artHeight);
        if(hit.value instanceof LiveTvData.Channel){if(programmeArt==null)programmeArt=new VelaProgrammeArt(activity,this);programmeArt.bind(icon,((LiveTvData.Channel)hit.value).logo,artWidth,artHeight);}
        else if(hit.value instanceof VelaShows.Airing){VelaShows.Airing airing=(VelaShows.Airing)hit.value;if(programmeArt==null)programmeArt=new VelaProgrammeArt(activity,this);programmeArt.bind(icon,airing.image.isEmpty()?airing.logo:airing.image,artWidth,artHeight);}
        else if(library){Runnable cancel=host.artwork(hit,icon,artWidth,artHeight);if(cancel!=null)imageRequests.add(cancel);}
        int textLeft=slot+40;
        LinearLayout copy=new LinearLayout(activity);
        copy.setOrientation(LinearLayout.VERTICAL);copy.setGravity(Gravity.CENTER_VERTICAL);
        put(tile,copy,textLeft,0,780-textLeft,tileHeight);
        TextView name=label(hit.title,34,VelaTheme.WHITE);name.setMaxLines(2);name.setEllipsize(TextUtils.TruncateAt.END);
        name.setTypeface(Ui.displaySemibold);copy.addView(name,new LinearLayout.LayoutParams(-1,-2));
        String metadata=TextUtils.isEmpty(hit.detail)?hit.kind:TextUtils.isEmpty(hit.kind)?hit.detail:hit.kind+"  ·  "+hit.detail;
        TextView detail=label(metadata,23,VelaTheme.SECONDARY);detail.setMaxLines(2);
        detail.setEllipsize(TextUtils.TruncateAt.END);detail.setPadding(0,10,0,0);
        if(!TextUtils.isEmpty(metadata))copy.addView(detail,new LinearLayout.LayoutParams(-1,-2));
        tile.setContentDescription(hit.title+", "+hit.kind+", "+hit.detail);tile.setOnClickListener(v->host.open(hit));tile.setOnLongClickListener(v->{host.save(hit);return true;});
        tile.setOnFocusChangeListener((v,f)->{
            if(f)host.focused();
            name.setTextColor(f?VelaTheme.INK:VelaTheme.WHITE);
            detail.setTextColor(f?0xFF424242:secondary(VelaTheme.SECONDARY));
        });
        final int index=i;tile.setOnKeyListener((v,key,event)->{if(key<KeyEvent.KEYCODE_DPAD_UP||key>KeyEvent.KEYCODE_DPAD_RIGHT)return false;if(event.getAction()!=KeyEvent.ACTION_DOWN)return true;
            if(key==KeyEvent.KEYCODE_DPAD_DOWN){
                int nextRow=(index/2+1)*2;
                if(nextRow<tiles.size())tiles.get(Math.min(index+2,tiles.size()-1)).requestFocus();
                else focusFooter();
                return true;
            }
            if(key==KeyEvent.KEYCODE_DPAD_UP){if(index>=2)tiles.get(index-2).requestFocus();else filters[filter].requestFocus();return true;}
            if(key==KeyEvent.KEYCODE_DPAD_RIGHT){if(index%2==0&&index+1<tiles.size()){tiles.get(index+1).requestFocus();return true;}return true;}
            if(index%2==1){tiles.get(index-1).requestFocus();return true;}host.navigation();return true;
        });put(cards,tile,(i%2)*842,(i/2)*(pageSize==4?312:204),808,pageSize==4?280:184);tiles.add(tile);
    }
    private void pager(){previous.setEnabled(!loading&&(localPage>0||backendPage>0));next.setEnabled(!loading&&((localPage+1)*pageSize<visible.size()||more));previous.setAlpha(previous.isEnabled()?1:.35f);next.setAlpha(next.isEnabled()?1:.35f);
        boolean paging=previous.isEnabled()||next.isEnabled();
        previous.setVisibility(paging?VISIBLE:GONE);next.setVisibility(paging?VISIBLE:GONE);
        LayoutParams p=(LayoutParams)back.getLayoutParams();
        int left=paging?1046:1542;
        if(p.leftMargin!=left){p.leftMargin=left;back.setLayoutParams(p);}
    }
    private void move(int direction){if(loading)return;if(direction<0&&localPage>0||direction>0&&(localPage+1)*pageSize<visible.size()){localPage+=direction;render(true);}else if(direction<0&&backendPage>0||direction>0&&more)host.next(direction);}
    private void focusFooter(){
        if(next.isEnabled())next.requestFocus();
        else if(previous.isEnabled())previous.requestFocus();
        else back.requestFocus();
    }
    void focusFirst(){if(!tiles.isEmpty())tiles.get(0).requestFocus();else input.requestFocus();}
    void partial(boolean value){if(partial!=value){partial=value;updateCount();}}
    void message(String text){count.setText(text);}
    void close(){closed=true;releaseCards();all.clear();visible.clear();}
    private static final class ResultArt extends ImageView {
        final TypeIcon placeholder;
        ResultArt(android.content.Context context,int kind){super(context);placeholder=new TypeIcon(kind);placeholder.setCallback(this);}
        @Override protected void onDraw(Canvas canvas){super.onDraw(canvas);if(getDrawable()==null){int side=Math.min(76,Math.min(getWidth(),getHeight()));placeholder.setBounds((getWidth()-side)/2,(getHeight()-side)/2,(getWidth()+side)/2,(getHeight()+side)/2);placeholder.draw(canvas);}}
        @Override protected boolean verifyDrawable(Drawable drawable){return drawable==placeholder||super.verifyDrawable(drawable);}
    }
    private static final class TypeIcon extends Drawable {
        static final int SEARCH=5,MIC=6;
        final int type;final Paint p=new Paint(3);final Path play=new Path();int color=VelaTheme.WHITE;TypeIcon(int type){this.type=type;play.moveTo(34,28);play.lineTo(51,40);play.lineTo(34,52);play.close();}
        void color(int value){color=value;invalidateSelf();}
        public void draw(Canvas c){c.save();Rect b=getBounds();c.translate(b.left,b.top);c.scale(b.width()/80f,b.height()/80f);p.setColor(color);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(3);p.setStrokeCap(Paint.Cap.ROUND);
            if(type==SEARCH){
                p.setStrokeWidth(5);c.drawCircle(34,34,24,p);c.drawLine(52,52,70,70,p);
            }else if(type==MIC){
                p.setStrokeWidth(5);c.drawRoundRect(28,6,52,47,12,12,p);
                c.drawArc(17,14,63,60,0,180,false,p);c.drawLine(40,60,40,73,p);
            }else if(type==3){
                for(int x=10;x<70;x+=34)for(int y=10;y<70;y+=34)c.drawRoundRect(x,y,x+26,y+26,6,6,p);
            }else if(type==2||type==4){c.drawRoundRect(9,17,71,59,8,8,p);c.drawLine(27,69,53,69,p);c.drawLine(40,59,40,69,p);if(type==2){c.drawLine(29,8,40,17,p);c.drawLine(51,8,40,17,p);}}
            else{c.drawRoundRect(13,9,67,71,10,10,p);c.drawPath(play,p);}c.restore();}
        public void setAlpha(int a){}public void setColorFilter(ColorFilter f){}public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
}
