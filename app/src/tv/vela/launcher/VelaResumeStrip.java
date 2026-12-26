package tv.vela.launcher;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;
import java.util.List;

/** A single D-pad stop on Play drives three reusable previews of the upcoming titles. */
final class VelaResumeStrip extends FrameLayout {
    interface Brand { Drawable forFilm(PlexClient.Film film); }
    private static final int COUNT=3,WIDTH=210,HEIGHT=118,GAP=16;
    static final int SPAN=COUNT*(WIDTH+GAP)+36;
    private final Tile[] tiles=new Tile[COUNT];
    private int previous=-1;
    private static final android.view.animation.DecelerateInterpolator EASE=new android.view.animation.DecelerateInterpolator(1.5f);

    // Keep the text count for accessibility. Short queues have room for a spatial indicator.
    static final class Steps extends android.text.style.ReplacementSpan {
        private final int active,count;
        Steps(int active,int count){this.active=active;this.count=count;}
        @Override public int getSize(Paint p,CharSequence text,int from,int to,Paint.FontMetricsInt fm){
            return 20+count*17+16;
        }
        @Override public void draw(Canvas c,CharSequence t,int from,int to,float x,int top,int y,int bottom,Paint p){
            int color=p.getColor();
            float cy=y-p.getTextSize()*.32f;
            x+=20;
            for(int i=0;i<count;i++){
                float width=i==active?25:9;
                p.setColor(i==active?VelaTheme.WHITE:0x78FFFFFF);
                c.drawRoundRect(x,cy-4.5f,x+width,cy+4.5f,4.5f,4.5f,p);
                x+=width+8;
            }
            p.setColor(color);
        }
    }
    private final CinemaImages images;
    private final Brand brands;
    private final int decodeWidth;
    private final Paint ink=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint time=new Paint(Paint.ANTI_ALIAS_FLAG);
    private final LinearGradient shading=new LinearGradient(0,HEIGHT-74,0,HEIGHT,
            new int[]{0x00000000,0x9E000000,0xEA000000},null,Shader.TileMode.CLAMP);

    VelaResumeStrip(Context context,CinemaImages images,Drawable chevron,Brand brands){
        super(context);
        this.images=images;
        this.brands=brands;
        time.setColor(VelaTheme.WHITE);
        time.setTextAlign(Paint.Align.RIGHT);
        time.setTypeface(Ui.semibold);
        time.setTextSize(18);
        decodeWidth=CinemaHomeView.cardWidth(WIDTH,getResources().getDisplayMetrics().widthPixels);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        setVisibility(GONE);
        for(int i=0;i<COUNT;i++){
            LayoutParams p=new LayoutParams(WIDTH,HEIGHT,Gravity.CENTER_VERTICAL);
            p.leftMargin=i*(WIDTH+GAP);
            addView(tiles[i]=new Tile(context),p);
        }
        ImageView arrow=new ImageView(context);
        arrow.setImageDrawable(chevron);
        addView(arrow,new LayoutParams(32,32,Gravity.RIGHT|Gravity.CENTER_VERTICAL));
    }

    private final class Tile extends FrameLayout {
        final ImageView art;
        final TextView label;
        PlexClient.Film film;
        CinemaImages.Request job;
        Drawable brand;
        String remaining;
        boolean wide,retained;
        Tile(Context c){
            super(c);
            GradientDrawable panel=new GradientDrawable();
            panel.setColor(VelaTheme.PANEL);panel.setCornerRadius(15);
            panel.setStroke(1,0x45FFFFFF);
            setBackground(panel);setClipToOutline(true);
            art=new ImageView(c);
            art.setScaleType(ImageView.ScaleType.CENTER_CROP);
            addView(art,new LayoutParams(-1,-1));
            label=new TextView(c);
            label.setTypeface(Ui.semibold);label.setTextColor(VelaTheme.WHITE);
            label.setTextSize(TypedValue.COMPLEX_UNIT_PX,20);
            label.setGravity(Gravity.CENTER);label.setPadding(10,4,10,8);
            label.setMaxLines(3);label.setEllipsize(TextUtils.TruncateAt.END);
            addView(label,new LayoutParams(-1,-1));
            setVisibility(GONE);
        }
        void settle(){
            if(getTranslationX()==0)return;
            animate().cancel();
            setTranslationX(0);
        }
        void release(){
            settle();
            if(job!=null){job.cancel();job=null;}
            film=null;brand=null;remaining=null;wide=false;
            art.setImageDrawable(null);label.setText(null);setVisibility(GONE);
        }
        void bind(PlexClient.Film item,int position){
            if(film!=item){
                release();film=item;
                long left=item.remainingMs();
                if(!item.nextEpisode&&left>0)remaining=ContinueWatching.duration(left);
                label.setPadding(10,4,10,8);
                label.setText(item.title);label.setVisibility(VISIBLE);
                setVisibility(VISIBLE);
            }
            LayoutParams lp=(LayoutParams)getLayoutParams();
            int left=position*(WIDTH+GAP);
            if(lp.leftMargin!=left){lp.leftMargin=left;setLayoutParams(lp);}
            retained=true;
        }
        void load(){
            if(film==null||art.getDrawable()!=null||job!=null&&job.pending())return;
            final PlexClient.Film requested=film;
            String path=TextUtils.isEmpty(film.art)?film.thumb:film.art;
            if(TextUtils.isEmpty(path))return;
            CinemaImages.Ready ready=b->{if(film==requested)show(b);};
            int height=(decodeWidth*9+15)/16;
            job=film.tvSource?images.loadTv(path,decodeWidth,height,ready):images.load(path,decodeWidth,height,ready);
        }
        private void show(Bitmap b){
            wide=b.getWidth()*4>=b.getHeight()*5;
            // Keep a vertical poster intact. Use the rest of the tile for the programme title.
            int width=wide?WIDTH:Math.max(1,Math.min(96,b.getWidth()*HEIGHT/b.getHeight()));
            LayoutParams lp=(LayoutParams)art.getLayoutParams();
            if(lp.width!=width){lp.width=width;art.setLayoutParams(lp);}
            art.setScaleType(wide?ImageView.ScaleType.CENTER_CROP:ImageView.ScaleType.FIT_CENTER);
            art.setImageBitmap(b);
            label.setVisibility(wide?INVISIBLE:VISIBLE);
            if(!wide)label.setPadding(width+7,2,7,10);
            brand=wide?brands.forFilm(film):null;
            if(brand!=null){
                int w=Math.max(16,Math.min(76,17*brand.getIntrinsicWidth()/Math.max(1,brand.getIntrinsicHeight())));
                brand.setBounds(12,HEIGHT-38,12+w,HEIGHT-21);
            }
            invalidate();
        }
        @Override protected void dispatchDraw(Canvas canvas){
            super.dispatchDraw(canvas);
            if(film==null)return;
            boolean timed=film.progress>0&&film.progress<1&&!film.nextEpisode;
            if(wide&&(timed||brand!=null||remaining!=null)){
                ink.setColor(0xFFFFFFFF);ink.setShader(shading);
                canvas.drawRect(0,HEIGHT-74,WIDTH,HEIGHT,ink);
                ink.setShader(null);
                if(brand!=null)brand.draw(canvas);
                if(remaining!=null)canvas.drawText(remaining,WIDTH-12,HEIGHT-23,time);
            }
            if(timed){
                ink.setColor(0x60FFFFFF);
                canvas.drawRoundRect(12,HEIGHT-11,WIDTH-12,HEIGHT-7,2,2,ink);
                ink.setColor(VelaTheme.WHITE);
                canvas.drawRoundRect(12,HEIGHT-11,12+(WIDTH-24)*film.progress,HEIGHT-7,2,2,ink);
            }
        }
    }

    private final Runnable load=()->{for(Tile tile:tiles)tile.load();};
    // The chevron is fixed and never covered, even while the next three tiles slide.
    @Override protected boolean drawChild(Canvas canvas,android.view.View child,long time){
        if(!(child instanceof Tile)||child.getTranslationX()==0)return super.drawChild(canvas,child,time);
        int save=canvas.save();
        canvas.clipRect(0,0,COUNT*(WIDTH+GAP)-GAP,getHeight());
        boolean more=super.drawChild(canvas,child,time);
        canvas.restoreToCount(save);
        return more;
    }
    void settle(){for(Tile tile:tiles)tile.settle();}
    void clear(){
        previous=-1;
        removeCallbacks(load);
        for(Tile tile:tiles)tile.release();
        setVisibility(GONE);
    }
    void bind(List<PlexClient.Film> queue,int current){
        int n=Math.min(COUNT,queue.size()-1);
        if(n<1){clear();return;}
        int direction=0;
        if(previous>=0&&previous!=current&&!VelaFocus.reduced(getContext()))
            direction=current==(previous+1)%queue.size()?1:-1;
        previous=current;
        // Move overlapping views with their pending requests instead of recycling bitmaps.
        int filled=0;
        for(Tile tile:tiles){
            tile.retained=false;
            for(int i=0;i<n;i++)if(tile.film==queue.get((current+1+i)%queue.size())){
                tile.bind(tile.film,COUNT-n+i);
                filled|=1<<i;
                break;
            }
        }
        for(Tile tile:tiles)if(!tile.retained){
            int i=Integer.numberOfTrailingZeros(~filled);
            if(i<n){
                tile.bind(queue.get((current+1+i)%queue.size()),COUNT-n+i);
                filled|=1<<i;
            }else if(tile.film!=null)tile.release();
        }
        if(direction!=0){
            for(Tile tile:tiles)if(tile.retained){
                tile.settle();
                tile.setTranslationX(direction*54f);
                tile.animate().translationX(0).setDuration(175).setInterpolator(EASE).start();
            }
        }
        setVisibility(VISIBLE);
        removeCallbacks(load);
        postDelayed(load,115);
    }
}
