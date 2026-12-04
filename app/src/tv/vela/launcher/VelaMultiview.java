package tv.vela.launcher;

import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** A foreground television session. Tile focus and Android's audio focus are independent. */
final class VelaMultiview extends FrameLayout implements AutoCloseable {
    interface Host {
        void pickChannel();
        void singleChannel(LiveTvData.Channel channel);
        default void antennaInterrupted(LiveTvData.Channel channel){singleChannel(channel);}
    }

    interface Listener {
        void ready();
        void failed();
    }

    interface Factory {Source open(LiveTvData.Channel channel,boolean primary,Listener listener);}

    abstract static class Source extends FrameLayout implements AutoCloseable {
        Source(Context context){super(context);}
        abstract void audible(boolean enabled);
        abstract boolean ready();
        @Override public abstract void close();
    }

    private static final int MAX_CHANNELS=4;
    private static final int GAP=16;
    private final Host host;
    private final Factory factory;
    private final Function<LiveTvData.Channel,String> channelKey;
    private final int limit;
    private final Handler main=new Handler(Looper.getMainLooper());
    private boolean tunerSettling;
    private final Runnable startNext=()->{tunerSettling=false;openNext();};
    private final List<Tile> tiles=new ArrayList<>(MAX_CHANNELS);
    private final TextView title,hint;
    private final AudioManager audio;
    private final AudioFocusRequest focusRequest;
    private boolean closed,hasAudioFocus,requestedAudio,waitingForAudio;
    private Tile selected;
    private VelaPlaybackPanel menu;
    private int width,height;
    private float scale=1;

    VelaMultiview(Context context,Host host,int capacity,Factory factory,Function<LiveTvData.Channel,String> channelKey){
        super(context);
        this.host=host;this.factory=factory;this.channelKey=channelKey;
        this.limit=Math.max(2,Math.min(capacity,MAX_CHANNELS));
        setBackgroundColor(VelaTheme.CARD);
        setKeepScreenOn(true);
        title=text(34,VelaTheme.WHITE);
        title.setTypeface(Ui.displaySemibold);
        hint=text(20,VelaTheme.SECONDARY);
        hint.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        addView(title,new LayoutParams(0,0));
        addView(hint,new LayoutParams(0,0));
        audio=(AudioManager)context.getSystemService(Context.AUDIO_SERVICE);
        focusRequest=new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
                .setAcceptsDelayedFocusGain(true)
                .setWillPauseWhenDucked(true)
                .setOnAudioFocusChangeListener(change->{
                    if(closed)return;
                    hasAudioFocus=change>0;
                    waitingForAudio=!hasAudioFocus;
                    applyAudio();updateChrome();
                },new Handler(Looper.getMainLooper())).build();
        updateChrome();
    }

    void startAudio(){
        if(closed||requestedAudio)return;
        requestedAudio=true;
        hasAudioFocus=audio!=null&&audio.requestAudioFocus(focusRequest)==AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        waitingForAudio=!hasAudioFocus;
        applyAudio();updateChrome();
    }

    boolean contains(LiveTvData.Channel channel){
        for(Tile tile:tiles)if(channelKey.apply(tile.channel).equals(channelKey.apply(channel)))return true;
        return false;
    }

    boolean full(){return tiles.size()==limit;}

    void add(LiveTvData.Channel channel){
        if(closed||full()||contains(channel))return;
        Tile tile=new Tile(channel,tiles.isEmpty());
        tiles.add(tile);addView(tile,new LayoutParams(0,0));
        if(selected==null)selected=tile;
        arrange();openNext();updateChrome();
    }

    private void openNext(){
        if(closed||tunerSettling)return;
        for(Tile tile:tiles){
            if(tile.stream!=null&&!tile.failed&&(!tile.settled||tile.channel.antenna()&&!tile.stream.ready()))return;
        }
        for(Tile tile:tiles){
            if(tile.stream!=null||tile.failed)continue;
            tile.open();
            return;
        }
    }

    private void settled(Tile tile,boolean failed){
        if(closed||!tiles.contains(tile))return;
        tile.settled=true;tile.failed=failed;
        if(failed&&tile.channel.antenna()&&tile==tiles.get(0)){
            host.antennaInterrupted(tile.channel);
            return;
        }
        applyAudio();updateChrome();
        if(tile.channel.antenna()){
            // Give the existing signal time to report any resource loss before opening another tuner.
            tunerSettling=true;main.removeCallbacks(startNext);main.postDelayed(startNext,1000);
        }else openNext();
    }

    void focusChannel(){
        if(!closed&&selected!=null)selected.requestFocus();
    }

    private void select(Tile tile){
        if(closed||!tiles.contains(tile)||selected==tile)return;
        selected=tile;
        applyAudio();updateChrome();
    }

    private void applyAudio(){
        // Mute peers before enabling the newly selected stream.
        for(Tile tile:tiles)if(tile!=selected&&tile.stream!=null)tile.stream.audible(false);
        if(selected!=null&&selected.stream!=null)selected.stream.audible(hasAudioFocus&&selected.stream.ready());
    }

    private void updateChrome(){
        updateText(title,L10n.text("Multiview")+"  ·  "+tiles.size()+" / "+limit);
        updateText(hint,L10n.text(waitingForAudio?"Waiting for audio · OK for options":"Arrows · Switch audio     OK · Options     Back · Single channel"));
        for(Tile tile:tiles)tile.decorate();
    }

    private static void updateText(TextView view,String text){
        if(!TextUtils.equals(view.getText(),text))view.setText(text);
    }

    private TextView text(int size,int color){
        TextView view=new TextView(getContext());
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX,size);
        view.setTextColor(color);view.setTypeface(Ui.medium);
        view.setGravity(Gravity.CENTER_VERTICAL);view.setIncludeFontPadding(false);
        return view;
    }

    private int px(float n){return Math.round(n*scale);}

    private void place(View child,int x,int y,int w,int h){
        LayoutParams p=(LayoutParams)child.getLayoutParams();
        p.width=Math.max(0,w);p.height=Math.max(0,h);p.leftMargin=x;p.topMargin=y;
        child.setLayoutParams(p);
    }

    @Override protected void onMeasure(int widthSpec,int heightSpec){
        int w=MeasureSpec.getSize(widthSpec),h=MeasureSpec.getSize(heightSpec);
        if(w!=width||h!=height){width=w;height=h;scale=Math.min(w/1920f,h/1080f);arrange();updateChrome();}
        super.onMeasure(widthSpec,heightSpec);
    }

    private void arrange(){
        if(width<=0||height<=0)return;
        int inset=px(48),gap=px(GAP),top=px(112),bottom=height-px(90);
        int availableWidth=width-2*inset,availableHeight=bottom-top;
        place(title,inset,px(23),availableWidth,px(64));
        place(hint,inset,bottom+px(14),availableWidth,px(48));
        title.setTextSize(TypedValue.COMPLEX_UNIT_PX,px(34*VelaReading.scale(getContext())));
        hint.setTextSize(TypedValue.COMPLEX_UNIT_PX,px(20*VelaReading.scale(getContext())));
        int count=tiles.size(),halfW=(availableWidth-gap)/2,halfH=(availableHeight-gap)/2;
        for(int i=0;i<count;i++){
            int x=inset,y=top,w=availableWidth,h=availableHeight;
            if(count==2){
                x+=i*(halfW+gap);w=halfW;
                h=Math.min(availableHeight,halfW*9/16+px(52*VelaReading.scale(getContext())));
                y+=(availableHeight-h)/2;
            }
            if(count==3){
                int large=(availableWidth-gap)*2/3;
                if(i==0){w=large;}
                else{x+=large+gap;y+=(i-1)*(halfH+gap);w=availableWidth-large-gap;h=halfH;}
            }
            if(count==4){x+=(i%2)*(halfW+gap);y+=(i/2)*(halfH+gap);w=halfW;h=halfH;}
            Tile tile=tiles.get(i);
            place(tile,x,y,w,h);tile.scale();
        }
    }

    private void move(int direction){
        if(selected==null)return;
        View next=focusSearch(selected,direction);
        if(next instanceof Tile)next.requestFocus();
    }

    boolean key(KeyEvent event){
        int key=event.getKeyCode();
        if(menu!=null)return menu.remote(event);
        boolean down=event.getAction()==KeyEvent.ACTION_DOWN;
        if(key==KeyEvent.KEYCODE_BACK){
            if(!down&&!event.isCanceled()&&selected!=null)host.singleChannel(selected.channel);
            return true;
        }
        if(TvRemotePress.select(key)||key==KeyEvent.KEYCODE_MENU){
            if(!down&&!event.isCanceled())openMenu();
            return true;
        }
        if(key>=KeyEvent.KEYCODE_DPAD_UP&&key<=KeyEvent.KEYCODE_DPAD_RIGHT){
            if(down)move(key==KeyEvent.KEYCODE_DPAD_UP?FOCUS_UP:key==KeyEvent.KEYCODE_DPAD_DOWN?FOCUS_DOWN:
                    key==KeyEvent.KEYCODE_DPAD_LEFT?FOCUS_LEFT:FOCUS_RIGHT);
            return true;
        }
        return key==KeyEvent.KEYCODE_CHANNEL_UP||key==KeyEvent.KEYCODE_CHANNEL_DOWN||key==KeyEvent.KEYCODE_LAST_CHANNEL;
    }

    private void openMenu(){
        if(menu!=null||selected==null)return;
        Tile tile=selected;
        menu=new VelaPlaybackPanel(getContext(),LiveTvActivity.displayName(tile.channel.name),()->{
            List<VelaPlaybackPanel.Item> items=new ArrayList<>(4);
            if(tile.failed&&!tile.channel.antenna())items.add(new VelaPlaybackPanel.Item(L10n.text("Try again"),"",()->{
                menu.close();tile.retry();
            }));
            if(!full())items.add(new VelaPlaybackPanel.Item(L10n.text("Add channel"),"",()->{
                menu.close();host.pickChannel();
            }));
            items.add(new VelaPlaybackPanel.Item(L10n.text("Full screen"),"",()->host.singleChannel(tile.channel)));
            items.add(new VelaPlaybackPanel.Item(L10n.text("Remove channel"),"",()->{
                menu.close();remove(tile);
            }));
            return items;
        },()->{menu=null;focusChannel();},L10n.text("Multiview"),L10n.text("Back"));
        addView(menu,new LayoutParams(-1,-1));
    }

    private void remove(Tile tile){
        int index=tiles.indexOf(tile);
        if(index<0)return;
        tiles.remove(index);
        if(tile.stream!=null)tile.stream.close();
        if(tile==selected)selected=tiles.get(Math.min(index,tiles.size()-1));
        focusChannel();
        removeView(tile);
        if(tiles.size()==1){host.singleChannel(tiles.get(0).channel);return;}
        arrange();applyAudio();openNext();updateChrome();focusChannel();
    }

    @Override public void close(){
        if(closed)return;
        closed=true;
        if(menu!=null)menu.close();
        main.removeCallbacks(startNext);
        for(Tile tile:tiles)if(tile.stream!=null)tile.stream.close();
        tiles.clear();selected=null;
        if(audio!=null&&requestedAudio)audio.abandonAudioFocusRequest(focusRequest);
        removeAllViews();setKeepScreenOn(false);
    }

    private final class Tile extends FrameLayout {
        final LiveTvData.Channel channel;
        final boolean primary;
        Source stream;
        final TextView label,state;
        final View border;
        private final GradientDrawable outline=new GradientDrawable();
        private boolean failed,settled;
        private int strokeWidth,strokeColor;

        Tile(LiveTvData.Channel channel,boolean primary){
            super(VelaMultiview.this.getContext());
            this.channel=channel;this.primary=primary;
            setFocusable(true);setFocusableInTouchMode(true);setDefaultFocusHighlightEnabled(false);
            setBackgroundColor(Color.BLACK);
            state=text(23,VelaTheme.WHITE);state.setGravity(Gravity.CENTER);
            state.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(state,new LayoutParams(-1,-1));
            label=text(22,VelaTheme.WHITE);label.setSingleLine(true);label.setEllipsize(TextUtils.TruncateAt.END);
            label.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            addView(label,new LayoutParams(-1,0,Gravity.BOTTOM));
            border=new View(getContext());border.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            outline.setColor(Color.TRANSPARENT);border.setBackground(outline);
            addView(border,new LayoutParams(-1,-1));
            setOnFocusChangeListener((view,focused)->{if(focused)select(this);});
            setOnClickListener(view->{select(this);openMenu();});
        }

        void open(){
            stream=factory.open(channel,primary,new Listener(){
                public void ready(){settled(Tile.this,false);}
                public void failed(){settled(Tile.this,true);}
            });
            addView(stream,0,new LayoutParams(-1,-1));
        }

        void retry(){
            stream.close();
            removeView(stream);
            stream=null;
            failed=false;
            settled=false;
            openNext();
            updateChrome();
        }

        void scale(){
            LayoutParams p=(LayoutParams)label.getLayoutParams();
            p.height=px(52*VelaReading.scale(getContext()));label.setLayoutParams(p);
            label.setPadding(px(16),0,px(16),0);
            label.setTextSize(TypedValue.COMPLEX_UNIT_PX,px(22*VelaReading.scale(getContext())));
            state.setTextSize(TypedValue.COMPLEX_UNIT_PX,px(23*VelaReading.scale(getContext())));
        }

        void decorate(){
            boolean current=this==selected;
            String name=LiveTvActivity.displayName(channel.name);
            boolean ready=stream!=null&&stream.ready()&&!failed;
            String message=failed?L10n.text("This channel could not be opened"):ready?"":L10n.text("Connecting…");
            String audible=current&&ready&&hasAudioFocus?L10n.text("Audio"):"";
            updateText(label,audible.isEmpty()?name:name+"  ·  "+audible);
            label.setBackgroundColor(current?VelaReading.accent(getContext()):0xE612141A);
            label.setTextColor(current?VelaTheme.INK:VelaTheme.WHITE);
            updateText(state,message);state.setVisibility(ready?INVISIBLE:VISIBLE);
            int stroke=Math.max(1,px(4)),color=current?VelaReading.accent(getContext()):VelaTheme.LINE;
            if(strokeWidth!=stroke||strokeColor!=color){
                strokeWidth=stroke;strokeColor=color;outline.setStroke(stroke,color);
            }
            setSelected(current);
            setContentDescription(name+(audible.isEmpty()?"":", "+audible)+(message.isEmpty()?"":", "+message));
        }
    }
}
