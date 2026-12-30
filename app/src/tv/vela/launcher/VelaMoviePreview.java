package tv.vela.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.view.View;

import java.util.Arrays;
import java.util.List;

/** A missing poster never hides the other titles or starts a new image request. */
final class VelaMoviePreview extends View {
    private static final int WIDTH=310,PITCH=364;
    private final CinemaHomeView.SidebarHeading heading=new CinemaHomeView.SidebarHeading();
    private final Bitmap[] covers=new Bitmap[3];
    private final StaticLayout[] labels=new StaticLayout[3];
    private final String[] metadata=new String[3];
    private final TextPaint paint=new TextPaint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final TextPaint info=new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF area=new RectF(0,0,WIDTH,WIDTH*1.5f);
    private final Path corners=new Path();
    private int count,textLeft,metaOffset;
    private boolean gallery;

    VelaMoviePreview(Context context){
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        paint.setColor(VelaTheme.WHITE);
        paint.setTypeface(Ui.displaySemibold);
        info.setTypeface(Ui.medium);
        corners.addRoundRect(area,18,18,Path.Direction.CW);
    }

    String bind(List<PlexClient.Film> top,Bitmap first,Bitmap second,Bitmap third){
        count=top.size();
        covers[0]=first;covers[1]=second;covers[2]=third;
        int loaded=0;
        boolean recent=true;
        String provider=top.get(0).provider;
        for(int i=0;i<count;i++){
            PlexClient.Film film=top.get(i);
            if(covers[i]!=null)loaded++;
            if(!film.recentlyAdded&&film.addedAtMs<=0)recent=false;
            if(!java.util.Objects.equals(provider,film.provider))provider="";
        }
        float scale=VelaReading.scale(getContext());
        String section=L10n.text(recent?"Recently added":"In your library");
        heading.bind(section,provider,scale);
        StringBuilder description=new StringBuilder(section);
        if(!TextUtils.isEmpty(provider))description.append(", ").append(provider);
        gallery=count>=2&&loaded==count;
        textLeft=gallery||loaded==0?0:172;
        int width=gallery?WIDTH:960-textLeft;
        paint.setTextSize((gallery?30:37)*scale);
        info.setTextSize(24*scale);
        info.setColor(VelaReading.prefs(getContext()).getBoolean("contrast",false)?VelaTheme.WHITE:VelaTheme.SECONDARY);
        metaOffset=0;
        for(int i=0;i<count;i++){
            PlexClient.Film film=top.get(i);
            String name=film.title;
            labels[i]=StaticLayout.Builder.obtain(name,0,name.length(),paint,width)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL).setIncludePad(false)
                    .setMaxLines(gallery?2:1).setEllipsize(TextUtils.TruncateAt.END).build();
            metaOffset=Math.max(metaOffset,labels[i].getHeight());
            String data=CinemaHomeView.previewMetadata(film);
            if(TextUtils.isEmpty(provider)&&!TextUtils.isEmpty(film.provider))
                data=film.provider+(data.isEmpty()?"":"   ·   "+data);
            metadata[i]=TextUtils.ellipsize(data,info,width,TextUtils.TruncateAt.END).toString();
            description.append(", ").append(name);
        }
        metaOffset+=Math.round(36*scale);
        setVisibility(VISIBLE);
        invalidate();
        return description.toString();
    }

    void clear(){
        setVisibility(GONE);
        Arrays.fill(covers,null);
        Arrays.fill(labels,null);
        Arrays.fill(metadata,null);
        count=0;
    }

    @Override protected void onDraw(Canvas canvas){
        heading.draw(canvas);
        for(int i=0;i<count;i++){
            canvas.save();
            canvas.translate(4+(gallery?i*PITCH:0),gallery?148:136+i*226);
            if(covers[i]!=null){
                canvas.save();
                if(!gallery)canvas.scale(.4f,.4f);
                canvas.clipPath(corners);
                canvas.drawBitmap(covers[i],null,area,paint);
                canvas.restore();
            }
            canvas.translate(textLeft,gallery?area.height()+24:40);
            labels[i].draw(canvas);
            canvas.drawText(metadata[i],0,metaOffset,info);
            canvas.restore();
        }
    }
}
