package tv.vela.launcher;

import android.content.Context;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.TimeZone;

/** Shared, passive now/next chrome. No requests, bitmaps, decoder, animation or timer. */
final class UpNextView extends FrameLayout {
    private final TextView label,title;
    private long shownStart,shownEnd;
    private SimpleDateFormat clock;
    UpNextView(Context context){
        super(context);Ui.init(context);setFocusable(false);setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        label=text("",27,VelaTheme.SILVER);
        label.setTypeface(Ui.semibold);label.setFontFeatureSettings("tnum");
        title=text("",35,VelaTheme.WHITE);title.setTypeface(Ui.displaySemibold);
        title.setSingleLine(false);title.setMaxLines(2);title.setHorizontallyScrolling(false);
        title.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_BALANCED);
        title.setHyphenationFrequency(android.text.Layout.HYPHENATION_FREQUENCY_NONE);
        title.setGravity(android.view.Gravity.CENTER_VERTICAL);title.setLetterSpacing(-.015f);
        VelaPlayerUi.legible(title);VelaPlayerUi.legible(label);setVisibility(GONE);
    }
    private TextView text(String value,int size,int color){TextView v=new TextView(getContext());v.setText(value);v.setTextSize(TypedValue.COMPLEX_UNIT_PX,size);v.setTextColor(color);v.setTypeface(Ui.medium);v.setIncludeFontPadding(false);v.setGravity(android.view.Gravity.CENTER_VERTICAL);v.setSingleLine();v.setEllipsize(TextUtils.TruncateAt.END);v.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);addView(v);return v;}
    boolean bind(String value,long start,long end,long now){
        boolean available=value!=null&&!value.trim().isEmpty()&&start>now&&end>start;
        if(!available){
            if(getVisibility()!=GONE){title.setText("");label.setText("");setContentDescription(null);setVisibility(GONE);}
            return false;
        }
        if(getVisibility()==VISIBLE&&start==shownStart&&end==shownEnd&&value.contentEquals(title.getText()))return true;
        shownStart=start;shownEnd=end;
        if(clock==null)clock=new SimpleDateFormat("HH:mm",Ui.locale());
        else clock.setTimeZone(TimeZone.getDefault());
        String begins=clock.format(new Date(start*1000)),ends=clock.format(new Date(end*1000));
        android.text.SpannableStringBuilder heading=new android.text.SpannableStringBuilder(L10n.text("Coming up")).append("   ·   ");
        int clockStart=heading.length();heading.append(begins);
        heading.setSpan(new android.text.style.ForegroundColorSpan(VelaTheme.WHITE),clockStart,heading.length(),
                android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        label.setText(heading);title.setText(value);requestLayout();
        setContentDescription(L10n.text("Next")+" · "+value+" · "+begins+"–"+ends);setVisibility(VISIBLE);return true;
    }
    @Override protected void onMeasure(int w,int h){
        float scale=MeasureSpec.getSize(h)/156f;
        int width=MeasureSpec.getSize(w);
        float heading=label.getPaint().measureText(label.getText(),0,label.length())/label.getTextSize();
        int header=heading>0&&scale>0?Math.max(20,Math.min(27,(int)((width-3)/(heading*scale)))):27;
        place(label,0,0,width,44,header,scale);
        // Long next titles get two readable lines without pushing the progress rail.
        int size=38;
        if(width>0&&title.length()!=0&&title.getTextSize()>0){
            float em=title.getPaint().measureText(title.getText(),0,title.length())/title.getTextSize();
            if(em*size*scale>width*1.82f)size=30;
        }
        place(title,0,48,width,108,size,scale);
        super.onMeasure(w,h);
    }
    private void place(TextView view,int x,int y,int w,int h,int size,float s){
        LayoutParams p=(LayoutParams)view.getLayoutParams();p.width=w;p.height=Math.round(h*s);
        p.leftMargin=Math.round(x*s);p.topMargin=Math.round(y*s);
        if(Math.abs(view.getTextSize()-size*s)>.1f)view.setTextSize(TypedValue.COMPLEX_UNIT_PX,size*s);
    }
}
