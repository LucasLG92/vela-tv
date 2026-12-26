package tv.vela.launcher;

import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

/** One programme summary for the two guide hosts. Coordinates are relative to the time ruler. */
final class VelaGuideHeader {
    private static final int WIDTH=890, MARK=98, INDENT=122;
    private final TextView station,title,state,prompt,next;
    private final View progress;
    private final int left,base;
    private TextView contextTitle,contextBody;

    static void action(TextView button,VelaTheme.Mark icon){
        View.OnFocusChangeListener original=button.getOnFocusChangeListener();
        button.setPadding(22,0,22,0);
        button.setHorizontallyScrolling(false);
        button.setAutoSizeTextTypeUniformWithConfiguration(16,21,1,TypedValue.COMPLEX_UNIT_PX);
        button.setOnFocusChangeListener((v,focus)->{
            if(original!=null)original.onFocusChange(v,focus);
            actionStyle(button,icon,focus);
        });
        actionStyle(button,icon,button.hasFocus());
        // Centre icon and label as a single unit, including translated toolbar actions.
        button.addOnLayoutChangeListener((v,l,t,r,b,ol,ot,or,ob)->{
            if(r-l==or-ol)return;
            android.text.TextPaint ink=new android.text.TextPaint(button.getPaint());
            ink.setTextSize(21);
            int copy=(int)Math.ceil(android.text.Layout.getDesiredWidth(button.getText(),ink));
            int pad=Math.max(15,(r-l-copy-22-button.getCompoundDrawablePadding())/2);
            if(button.getPaddingLeft()!=pad)button.setPadding(pad,0,pad,0);
        });
    }
    private static void actionStyle(TextView button,VelaTheme.Mark icon,boolean focused){
        if(!focused)button.setBackground(VelaTheme.shape(0x18F7F8F5,23));
        VelaTheme.icon(button,icon,22,focused?VelaTheme.INK:VelaTheme.SILVER);
    }

    VelaGuideHeader(int left,int ruler,TextView station,TextView title,TextView state,View progress,TextView prompt,TextView next){
        this.left=left;this.base=ruler-213;
        this.station=station;this.title=title;this.state=state;
        this.progress=progress;this.prompt=prompt;this.next=next;
        line(station,23,Ui.semibold,VelaTheme.SILVER);
        line(state,22,Ui.medium,VelaTheme.WHITE);
        line(prompt,22,Ui.medium,VelaTheme.SECONDARY);
        // alignNext measures the prompt. Always measure at its final size, never the prior slot's.
        prompt.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE);
        prompt.setTextSize(TypedValue.COMPLEX_UNIT_PX,22);
        line(next,24,Ui.semibold,VelaTheme.WHITE);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setLineSpacing(0,.97f);
        title.setAutoSizeTextTypeUniformWithConfiguration(26,60,2,TypedValue.COMPLEX_UNIT_PX);
        place(station,left+INDENT,base,WIDTH-INDENT,33);
        place(progress,left,base+127,292,6);
        if(progress instanceof ProgressBar){
            progress.setScaleY(1.7f);
            ((ProgressBar)progress).setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(0x49FFFFFF));
        }
        place(prompt,left,base+159,252,36);
        place(next,left+272,base+157,WIDTH-272,40);
        position(false,false);
    }
    void logo(View mark){place(mark,left,base+2,MARK,MARK);}
    private static void line(TextView view,int size,android.graphics.Typeface font,int color){
        view.setSingleLine(true);view.setHorizontallyScrolling(false);
        view.setEllipsize(TextUtils.TruncateAt.END);view.setIncludeFontPadding(false);
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setTextColor(color);view.setTypeface(font);
        view.setAutoSizeTextTypeUniformWithConfiguration(18,size,1,TypedValue.COMPLEX_UNIT_PX);
    }
    private static void place(View v,int x,int y,int w,int h){
        FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)v.getLayoutParams();
        if(lp.leftMargin==x&&lp.topMargin==y&&lp.width==w&&lp.height==h)return;
        lp.leftMargin=x;lp.topMargin=y;lp.width=w;lp.height=h;
        v.setLayoutParams(lp);
    }
    private void position(boolean hasStation,boolean live){
        int inset=hasStation?INDENT:0,bar=live?316:0;
        place(title,left+inset,base+31,WIDTH-inset,76);
        place(state,left+bar,base+111,WIDTH-bar,38);
        progress.setVisibility(live?View.VISIBLE:View.INVISIBLE);
    }
    void empty(String headline,String help){
        position(false,false);
        hideContext();
        station.setText("");title.setText(headline);state.setText(help);
        prompt.setText("");next.setText("");
    }
    void show(TvTimelineView grid,String channel,LiveTvData.Programme p,long now,boolean scheduled){
        boolean live=p!=null&&p.current(now),future=p!=null&&p.start>now;
        position(true,live);
        station.setText(grid.stationLine(channel,p));
        title.setText(p==null?grid.gapLabel():p.title);
        String status="";
        if(live)status=L10n.text("Live now")+"  ·  "+LiveTvActivity.remainingText(p.remainingMinutes(now));
        else if(future)status=TvTimelineView.startsIn(p.start-now)+(scheduled?"  ·  "+L10n.text("Switch scheduled"):"");
        else if(p!=null)status=L10n.text("Programme ended");
        state.setText(status);
        ProgrammeSchedule.Slot upcoming=grid.following(p);
        updateContext(grid,p,now);
        String first="",second="";
        if(future){
            first="OK  ·  "+L10n.text(scheduled?"Cancel switch":"Switch when it starts");
        }else if(p==null&&!grid.waiting()){
            first="OK  ·  "+L10n.text("Watch live");
        }else if(live&&upcoming!=null){
            first=L10n.text("Coming up")+"  ·  "+grid.time(upcoming.start);
            second=upcoming.programme.title;
        }
        if(!grid.followsNow()&&!live)second=L10n.text("Back to live guide");
        prompt.setText(first);
        next.setText(second);
        if(first.isEmpty())place(next,left,base+157,WIDTH,40);
        else TvTimelineView.alignNext(prompt,next,left+WIDTH);
    }
    private void hideContext(){
        if(contextTitle==null)return;
        contextTitle.setVisibility(View.GONE);contextBody.setVisibility(View.GONE);
        contextTitle.setText("");contextBody.setText("");
    }
    // With no still in the listing, use only metadata already on the visible page.
    private void updateContext(TvTimelineView grid,LiveTvData.Programme p,long now){
        if(p==null||!TextUtils.isEmpty(p.image)){hideContext();return;}
        String caption,body;
        boolean synopsis=!TextUtils.isEmpty(p.description)&&!p.title.equals(p.description);
        if(synopsis){
            caption=L10n.text("Synopsis");
            body=p.description.length()<=480?p.description:p.description.substring(0,480);
        }else{
            LiveTvData.Programme air=grid.onAir(now);
            if(air==null||p.current(now)){hideContext();return;}
            caption=L10n.text("Live now")+"  ·  "+grid.time(air.start)+"–"+grid.time(air.end);
            body=air.title;
        }
        if(contextTitle==null){
            FrameLayout panel=(FrameLayout)station.getParent();
            contextTitle=new TextView(station.getContext());contextBody=new TextView(station.getContext());
            panel.addView(contextTitle);panel.addView(contextBody);
            line(contextTitle,22,Ui.semibold,VelaTheme.SECONDARY);
            contextBody.setTextColor(VelaTheme.WHITE);contextBody.setIncludeFontPadding(false);
            contextBody.setEllipsize(TextUtils.TruncateAt.END);
            place(contextTitle,left+986,base+4,644,34);
            place(contextBody,left+986,base+49,644,138);
        }
        contextTitle.setText(caption);
        contextBody.setMaxLines(synopsis?4:3);
        contextBody.setTypeface(synopsis?Ui.regular:Ui.displaySemibold);
        contextBody.setTextSize(TypedValue.COMPLEX_UNIT_PX,synopsis?24:36);
        contextBody.setLineSpacing(4,1);contextBody.setText(body);
        contextTitle.setVisibility(View.VISIBLE);contextBody.setVisibility(View.VISIBLE);
    }
}
