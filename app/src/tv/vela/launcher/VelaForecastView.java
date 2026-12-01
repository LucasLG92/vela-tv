package tv.vela.launcher;

import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.IOException;
import java.io.InputStream;
import java.util.Collections;
import java.util.List;

/** Weather detail opened from the Home bar in both editions. */
final class VelaForecastView extends ScrollView {
    private final LinearLayout body;
    private final Button retry;
    private final TextView notice;
    private final LinearLayout recovery;
    private TextView conditionText;
    private String previous="";
    private static final int WRAP=LayoutParams.WRAP_CONTENT, MATCH=LayoutParams.MATCH_PARENT;

    VelaForecastView(Context context,Runnable onRetry){
        super(context);
        setFillViewport(false);
        body=column();
        LinearLayout layout=column();
        layout.setPadding(dp(24),dp(10),dp(24),dp(12));
        layout.addView(body);
        recovery=new LinearLayout(context);
        recovery.setGravity(Gravity.CENTER_VERTICAL);
        recovery.setPadding(0,dp(8),0,0);
        notice=text("",16,VelaTheme.SECONDARY,Ui.regular);
        notice.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        recovery.addView(notice,new LinearLayout.LayoutParams(0,WRAP,1));
        retry=new Button(context,null,0,R.style.VelaDialogAction);
        retry.setText(L10n.text("Try again"));
        retry.setOnClickListener(v->onRetry.run());
        recovery.addView(retry,new LinearLayout.LayoutParams(WRAP,WRAP));
        layout.addView(recovery);
        addView(layout,new ScrollView.LayoutParams(MATCH,WRAP));
    }

    boolean retryFocused(){return retry.hasFocus();}
    boolean focusRetry(){return retry.isShown() && retry.isEnabled() && retry.requestFocus();}

    private int dp(float value){
        return Math.round(value*getResources().getDisplayMetrics().density);
    }

    private LinearLayout column(){
        LinearLayout layout=new LinearLayout(getContext());
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private TextView text(String value,int size,int color,Typeface font){
        TextView view=new TextView(getContext());
        view.setText(value);
        view.setTypeface(font);
        view.setTextSize(TypedValue.COMPLEX_UNIT_DIP,size*VelaReading.scale(getContext()));
        view.setTextColor(color);
        return view;
    }

    private void symbol(LinearLayout parent,String name,int size,int margin){
        if(name.isEmpty())return;
        try(InputStream in=getContext().getAssets().open("symbols/"+name+".png")){
            ImageView image=new ImageView(getContext());
            image.setImageDrawable(Drawable.createFromStream(in,null));
            image.setColorFilter(VelaTheme.WHITE);
            image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(dp(size),dp(size));
            params.setMarginEnd(dp(margin));
            parent.addView(image,params);
        }catch(IOException missing){/* The condition is also displayed as text. */}
    }

    void showWeather(String city,AmbientWeather.Snapshot snapshot,String message,long now,boolean fahrenheit,boolean failed,boolean recovering){
        boolean usable=snapshot!=null && snapshot.usable(now);
        recovery.setVisibility(failed||recovering?VISIBLE:GONE);
        String status="";
        if(usable && recovering)status=L10n.text("Refreshing…");
        else if(usable && failed)status=L10n.text("Could not update the forecast.");
        notice.setVisibility(status.isEmpty()?GONE:VISIBLE);
        if(!status.contentEquals(notice.getText()))notice.setText(status);
        retry.setEnabled(failed);
        String condition=usable?AmbientWeather.condition(snapshot.code):message;
        String degrees=usable?snapshot.degrees(fahrenheit):"";
        String currentIcon=usable?AmbientWeather.icon(snapshot.code,snapshot.day):"";
        List<AmbientWeather.ForecastDay> days=usable?snapshot.forecast(now):Collections.emptyList();
        StringBuilder key=new StringBuilder(city).append('|').append(condition).append(degrees).append(currentIcon);
        for(AmbientWeather.ForecastDay day:days)
            key.append(day.label).append(day.condition()).append(day.low(fahrenheit)).append(day.high(fahrenheit)).append(day.precipitation());
        if(usable && !snapshot.fresh(now))condition+=" · "+snapshot.savedAge(now);
        if(previous.contentEquals(key)){
            if(!condition.contentEquals(conditionText.getText()))conditionText.setText(condition);
            return;
        }
        previous=key.toString();
        body.removeAllViews();

        LinearLayout current=new LinearLayout(getContext());
        current.setGravity(Gravity.CENTER_VERTICAL);
        symbol(current,currentIcon,46,16);
        if(usable){
            TextView temperature=text(degrees,34,VelaTheme.WHITE,Ui.semibold);
            temperature.setFontFeatureSettings("tnum");
            LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(WRAP,WRAP);
            params.setMarginEnd(dp(18));
            current.addView(temperature,params);
        }
        LinearLayout place=column();
        place.addView(text(city,22,VelaTheme.WHITE,Ui.medium));
        conditionText=text(condition,17,VelaTheme.SECONDARY,Ui.regular);
        place.addView(conditionText);
        current.addView(place,new LinearLayout.LayoutParams(0,WRAP,1));
        body.addView(current);
        if(days.isEmpty()){
            if(usable){
                TextView empty=text(L10n.text("Daily forecast unavailable."),17,VelaTheme.SECONDARY,Ui.regular);
                empty.setPadding(0,dp(16),0,0);
                body.addView(empty);
            }
            return;
        }
        LinearLayout list=new LinearLayout(getContext());
        int usableWidth=getResources().getConfiguration().screenWidthDp;
        boolean stacked=Math.min(usableWidth-32,820)/VelaReading.scale(getContext())<620;
        list.setOrientation(stacked?LinearLayout.VERTICAL:LinearLayout.HORIZONTAL);
        list.setBaselineAligned(false);
        list.setPadding(0,dp(16),0,0);
        for(AmbientWeather.ForecastDay day:days){
            LinearLayout card=column();
            card.setPadding(dp(14),dp(12),dp(14),dp(12));
            card.setBackground(VelaTheme.shape(VelaTheme.CARD,dp(12)));
            LinearLayout title=new LinearLayout(getContext());
            title.setGravity(Gravity.CENTER_VERTICAL);
            symbol(title,day.icon(),22,8);
            title.addView(text(day.label,18,VelaTheme.WHITE,Ui.semibold));
            card.addView(title);
            if(!day.condition().isEmpty())card.addView(text(day.condition(),16,VelaTheme.SECONDARY,Ui.regular));
            TextView range=text(day.low(fahrenheit)+"  ·  "+day.high(fahrenheit),17,VelaTheme.WHITE,Ui.medium);
            range.setPadding(0,dp(8),0,0);
            card.addView(range);
            if(!day.precipitation().isEmpty())
                card.addView(text(day.precipitation(),15,VelaTheme.SECONDARY,Ui.regular));
            LinearLayout.LayoutParams params=stacked?new LinearLayout.LayoutParams(MATCH,WRAP):new LinearLayout.LayoutParams(0,MATCH,1);
            if(list.getChildCount()>0){if(stacked)params.topMargin=dp(8);else params.setMarginStart(dp(8));}
            list.addView(card,params);
        }
        body.addView(list,new LinearLayout.LayoutParams(MATCH,WRAP));
    }
}
