package tv.vela.launcher;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;

import tv.vela.launcher.VelaPlaybackPanel.Group;
import tv.vela.launcher.VelaPlaybackPanel.Item;

/** A disposable command strip on the active video surface. */
final class VelaPlaybackTray extends FrameLayout {
    private static final Group[] GROUPS=Group.values();
    private final int choicesPerPage;
    private final FrameLayout canvas;
    private TextView breadcrumb;
    private LinearLayout row;
    private final String programme;
    private final Drawable.ConstantState art;
    private float pixels;
    private final int accent,cue;
    private final String channel;
    private final VelaPlaybackPanel.Model model;
    private final Runnable exit;
    private final List<Item> options=new ArrayList<>();
    private Group page;
    private int groupIndex,choiceIndex;
    private boolean closed;
    private VelaPlaybackPanel advanced;
    private final Runnable redraw=()->{
        if(closed)return;
        if(advanced==null)render(focusedChoice());else advanced.refreshOptions();
    };

    VelaPlaybackTray(Context c,String channel,CharSequence programme,Drawable logo,VelaPlaybackPanel.Model model,Runnable exit){
        super(c);this.channel=channel;this.model=model;this.exit=exit;
        choicesPerPage=VelaReading.scale(c)>=1.25f?3:4;
        this.programme=TextUtils.isEmpty(programme)?channel:programme.toString();
        art=logo==null?null:logo.getConstantState();
        canvas=new FrameLayout(c);addView(canvas,new LayoutParams(-1,-1));setBackground(VelaPlayerUi.shade());
        accent=VelaReading.accent(c);cue=VelaTheme.cue(accent);
        // Usually the window already matches the display. Avoid building a 1080p
        // strip and immediately throwing it away on HD and UHD televisions.
        android.util.DisplayMetrics metrics=c.getResources().getDisplayMetrics();
        resize(metrics.widthPixels,metrics.heightPixels);
    }
    private String focusedChoice(){
        return page!=null&&choiceIndex<options.size()?options.get(choiceIndex).choiceId:"";
    }
    private void resize(int width,int height){
        float fit=Math.min(width/1920f,height/1080f)*(1-2*VelaReading.margin(getContext()));
        if(fit<=0||fit==pixels)return;
        pixels=fit;
        LayoutParams params=(LayoutParams)canvas.getLayoutParams();
        params.width=px(1920);params.height=px(1080);params.gravity=Gravity.CENTER;
        String focused=focusedChoice();
        Context c=getContext();canvas.removeAllViews();
        int titleX=100;
        if(art!=null){
            ImageView image=new ImageView(c);image.setImageDrawable(art.newDrawable(getResources()));
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);put(canvas,image,100,817,54,54);titleX=176;
        }
        TextView title=label(40,VelaTheme.WHITE);
        title.setText(TextUtils.isEmpty(programme)?channel:programme);title.setTypeface(Ui.displaySemibold);put(canvas,title,titleX,806,990,69);
        breadcrumb=label(23,VelaTheme.SECONDARY);breadcrumb.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);put(canvas,breadcrumb,1185,817,635,52);
        View rule=new View(c);rule.setBackgroundColor(0x3DF4F6F5);put(canvas,rule,100,894,1720,1);
        row=new LinearLayout(c);put(canvas,row,100,916,1720,108);
        render(focused);
    }
    @Override protected void onMeasure(int w,int h){
        resize(MeasureSpec.getSize(w),MeasureSpec.getSize(h));
        super.onMeasure(w,h);
    }
    private int px(int value){return Math.round(value*pixels);}
    private void put(FrameLayout parent,View v,int x,int y,int w,int h){
        LayoutParams p=new LayoutParams(px(w),px(h));p.leftMargin=px(x);p.topMargin=px(y);parent.addView(v,p);
    }
    private TextView label(int size,int color){
        TextView t=new TextView(getContext());t.setSingleLine();t.setEllipsize(TextUtils.TruncateAt.END);
        t.setTypeface(Ui.medium);t.setTextColor(color);t.setGravity(Gravity.CENTER_VERTICAL);t.setIncludeFontPadding(false);
        VelaReading.textSize(t,size*pixels);return t;
    }
    private void render(){render("");}
    private void render(String focused){
        int target=page==null?groupIndex:choiceIndex;
        List<Item> all=model.items();
        options.clear();
        int visible=0;
        if(page==null){
            for(int i=0;i<GROUPS.length;i++){
                Group group=GROUPS[i];Item first=null,selected=null;
                for(Item item:all)if(item.group==group){if(first==null)first=item;if(item.selected)selected=item;}
                boolean available=first!=null;
                String value=!available?L10n.text("Unavailable"):group==Group.MORE?L10n.text("Signal and playback"):selected!=null?selected.title:"—";
                choice(visible++,i,L10n.text(group.label),value,false,available,"");
            }
        }else{
            for(Item item:all)if(item.group==page)options.add(item);
            if(options.isEmpty()){page=null;render();return;}
            if(!focused.isEmpty()){
                for(int i=0;i<options.size();i++)if(focused.equals(options.get(i).choiceId)){target=i;break;}
            }
            choiceIndex=Math.min(target,options.size()-1);target=choiceIndex;
            int start=(choiceIndex/choicesPerPage)*choicesPerPage;
            for(int i=start;i<Math.min(start+choicesPerPage,options.size());i++){
                Item item=options.get(i);
                choice(visible++,i,item.title,"",item.selected,true,item.choiceId);
            }
        }
        if(row.getChildCount()>visible)row.removeViews(visible,row.getChildCount()-visible);
        int slot=page==null?target:target%choicesPerPage;
        // A tuner without audio tracks should enter on its first usable control.
        if(!row.getChildAt(slot).isFocusable()){
            int before=slot,after=slot;
            while(++after<visible&&!row.getChildAt(after).isFocusable()){}
            while(--before>=0&&!row.getChildAt(before).isFocusable()){}
            slot=after<visible?after:before;
        }
        if(slot>=0)row.getChildAt(slot).requestFocus();
        updateBreadcrumb();
    }
    private void updateBreadcrumb(){
        String hint=page==null?L10n.text("Back · Return to programme"):L10n.text(page.label)+"   /   "+L10n.text("Back");
        if(page!=null&&options.size()>choicesPerPage)hint+="    "+(choiceIndex+1)+" / "+options.size();
        if(!TextUtils.equals(hint,breadcrumb.getText()))breadcrumb.setText(hint);
    }
    // Slots survive repeated track callbacks and page turns. Keep only the
    // visible page. The current action always comes from the latest options.
    private void choice(int slot,int index,String title,String detail,boolean checked,boolean available,String id){
        Choice tile=(Choice)row.getChildAt(slot);
        if(tile!=null&&tile.group!=(page==null)){
            row.removeAllViews();tile=null;
        }
        if(tile==null){
            tile=new Choice(index);
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(px(tile.width),px(108));
            lp.rightMargin=px(14);row.addView(tile,lp);
        }
        tile.bind(index,title,detail,checked,available,id);
    }
    private final class Choice extends FrameLayout {
        final boolean group=page==null;
        final int width=group?416:1720/choicesPerPage-14;
        final TextView name,value;
        final Symbol symbol;
        private int index=-1;
        private String id;
        Choice(int slot){
            super(VelaPlaybackTray.this.getContext());
            setDefaultFocusHighlightEnabled(false);
            name=label(27,VelaTheme.WHITE);
            name.setTypeface(Ui.displaySemibold);
            if(group){
                symbol=new Symbol(getContext(),GROUPS[slot]);
                put(this,symbol,24,31,46,46);
                put(this,name,88,10,width-104,44);
                value=label(22,VelaTheme.SECONDARY);
                put(this,value,88,53,width-104,40);
            }else{
                symbol=null;
                name.setSingleLine(false);name.setMaxLines(2);
                put(this,name,24,4,width-42,100);
                value=label(27,cue);value.setText("✓");
                put(this,value,width-49,31,38,44);
            }
            setOnFocusChangeListener((v,f)->{
                if(f){
                    if(group)groupIndex=index;
                    else if(choiceIndex!=index){choiceIndex=index;updateBreadcrumb();}
                }
                style(f);
            });
            setOnClickListener(v->{if(!closed&&getParent()==row&&isEnabled())activate(index);});
        }
        void bind(int next,String title,String detail,boolean checked,boolean enabled,String choiceId){
            boolean same=index==next&&TextUtils.equals(id,choiceId);
            if(!same||!enabled){cancelPendingInputEvents();setPressed(false);}
            if(same&&checked==isSelected()&&enabled==isEnabled()&&TextUtils.equals(title,name.getText())
                    &&(!group||TextUtils.equals(detail,value.getText())))return;
            index=next;id=choiceId;
            setEnabled(enabled);setFocusable(enabled);setFocusableInTouchMode(enabled);
            setClickable(enabled);setSelected(checked);
            if(!TextUtils.equals(title,name.getText()))name.setText(title);
            if(group)value.setText(detail);
            else{
                value.setVisibility(checked?VISIBLE:GONE);
                int textWidth=px(width-(checked?82:42));
                if(name.getLayoutParams().width!=textWidth){
                    name.getLayoutParams().width=textWidth;
                    name.requestLayout();
                }
            }
            setContentDescription(detail.isEmpty()?title:title+", "+detail);
            style(hasFocus());
        }
        void style(boolean focused){
            setBackground(focused?VelaTheme.shape(VelaTheme.pearl(accent),px(26)):null);
            if(group)symbol.tint(focused?VelaTheme.INK:isEnabled()?cue:VelaTheme.MUTED);
            name.setTextColor(focused?VelaTheme.INK:isEnabled()?VelaTheme.WHITE:VelaTheme.MUTED);
            value.setTextColor(focused?(group?0xFF393F40:VelaTheme.INK):group?VelaTheme.SECONDARY:cue);
        }
    }
    /** Four small line symbols in the same coordinate space as their focus tile. */
    private static final class Symbol extends View {
        private final Group group;
        private final android.graphics.Paint pen=new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        private final android.graphics.Path path=new android.graphics.Path();
        Symbol(Context c,Group group){super(c);this.group=group;pen.setStrokeWidth(1.7f);pen.setStrokeCap(android.graphics.Paint.Cap.ROUND);pen.setStrokeJoin(android.graphics.Paint.Join.ROUND);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        void tint(int color){pen.setColor(color);invalidate();}
        @Override protected void onDraw(android.graphics.Canvas c){
            int save=c.save();c.scale(getWidth()/28f,getHeight()/28f);pen.setStyle(android.graphics.Paint.Style.STROKE);
            switch(group){
                case AUDIO:
                    path.reset();path.moveTo(3,11);path.lineTo(8,11);path.lineTo(14,6);path.lineTo(14,22);path.lineTo(8,17);path.lineTo(3,17);path.close();c.drawPath(path,pen);
                    c.drawArc(10,8,21,20,-53,106,false,pen);c.drawArc(7,4,26,24,-50,100,false,pen);break;
                case SUBTITLES:
                    c.drawRoundRect(2,5,26,23,4,4,pen);c.drawLine(6,15,12,15,pen);c.drawLine(15,15,22,15,pen);c.drawLine(8,19,20,19,pen);break;
                case PICTURE:
                    c.drawRoundRect(2,5,26,23,4,4,pen);c.drawLine(8,18,12,14,pen);c.drawLine(16,14,20,10,pen);break;
                case MORE:
                    pen.setStyle(android.graphics.Paint.Style.FILL);for(int x=5;x<=23;x+=9)c.drawCircle(x,14,1.9f,pen);break;
            }
            c.restoreToCount(save);
        }
    }
    private void activate(int index){
        if(page==null){
            groupIndex=index;Group group=GROUPS[index];
            if(group==Group.MORE){
                canvas.setVisibility(INVISIBLE);
                advanced=new VelaPlaybackPanel(getContext(),channel,()->{
                    List<Item> extra=new ArrayList<>();for(Item i:model.items())if(i.group==Group.MORE)extra.add(i);return extra;
                },()->{advanced=null;if(!closed){canvas.setVisibility(VISIBLE);render();}},L10n.text("More"),L10n.text("Back"));
                addView(advanced,new LayoutParams(-1,-1));return;
            }
            page=group;choiceIndex=0;
            int i=0;for(Item item:model.items())if(item.group==group){if(item.selected){choiceIndex=i;break;}i++;}
        }else{
            if(index>=options.size())return;
            try{options.get(index).action.run();}catch(RuntimeException unavailable){
                Toast.makeText(getContext(),L10n.text("This option is unavailable for the current signal."),Toast.LENGTH_SHORT).show();
            }
            page=null;
        }
        if(!closed)render();
    }
    void moreOptionsChanged(){if(advanced!=null)advanced.refreshOptions();}
    void tracksChanged(){if(!closed){removeCallbacks(redraw);post(redraw);}}
    boolean remote(KeyEvent e){
        if(advanced!=null)return advanced.remote(e);
        int key=e.getKeyCode();boolean down=e.getAction()==KeyEvent.ACTION_DOWN;
        if(key==KeyEvent.KEYCODE_MENU){if(down&&e.getRepeatCount()==0)close();return true;}
        if(key==KeyEvent.KEYCODE_BACK){
            if(e.getAction()==KeyEvent.ACTION_UP&&!e.isCanceled()){
                if(page!=null){page=null;render();}else close();
            }
            return true;
        }
        if(key==KeyEvent.KEYCODE_DPAD_LEFT||key==KeyEvent.KEYCODE_DPAD_RIGHT){
            if(down){
                int delta=key==KeyEvent.KEYCODE_DPAD_LEFT?-1:1;
                if(page==null){
                    for(int i=groupIndex+delta;i>=0&&i<row.getChildCount();i+=delta){
                        View next=row.getChildAt(i);
                        if(next.isFocusable()&&next.requestFocus())break;
                    }
                }
                else{int next=Math.max(0,Math.min(options.size()-1,choiceIndex+delta));if(next/choicesPerPage==choiceIndex/choicesPerPage)row.getChildAt(next%choicesPerPage).requestFocus();else{choiceIndex=next;render();}}
            }return true;
        }
        if(TvRemotePress.select(key)){
            View focused=row.findFocus();
            if(focused!=null)focused.dispatchKeyEvent(e);
            return true;
        }
        return key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN;
    }
    void close(){if(closed)return;closed=true;removeCallbacks(redraw);if(advanced!=null)advanced.close();
        if(getParent() instanceof ViewGroup)((ViewGroup)getParent()).removeView(this);exit.run();}
}
