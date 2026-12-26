package tv.vela.launcher;

import android.graphics.*;
import android.graphics.drawable.*;
import android.text.*;
import android.text.style.*;
import android.widget.TextView;

/** The sidebar's graphite palette; providers keep their own artwork and logos. */
final class VelaTheme {
    private VelaTheme(){}
    static final int CANVAS_LIGHT=0xFF232325, CANVAS_MID=0xFF131315, BACKGROUND=0xFF090A0D;
    static final int PANEL=0xFF1D1D1F, CARD=0xFF28282A, RAISED=0xFF373739;
    static final int WHITE=0xFFF7F8F5, SECONDARY=0xFFC6CCC9, MUTED=0xFFA6AFAB, INK=0xFF171C1D;
    static final int LINE=0x18F2F4F2, SELECTED=0x1CF5F7F6, SILVER=0xFFDEE7E2;
    static final int CONTROL_RADIUS=21, PANEL_RADIUS=34;
    static GradientDrawable shape(int color,int radius){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(radius);return d;}
    /** Full-screen canvas stays behind the moving foreground, including embedded menus. */
    static GradientDrawable canvas(){GradientDrawable d=new GradientDrawable();d.setGradientType(GradientDrawable.RADIAL_GRADIENT);d.setGradientCenter(.24f,.08f);d.setGradientRadius(1650);d.setColors(new int[]{CANVAS_LIGHT,CANVAS_MID,BACKGROUND});return d;}
    /** Keep port identifiers readable over every original device/brand colour. */
    static void inputPort(TextView label){label.setTextColor(WHITE);label.setBackground(shape(0xCC090A0D,8));label.setPadding(8,0,8,0);label.setGravity(android.view.Gravity.CENTER_VERTICAL);label.setSingleLine();label.setEllipsize(TextUtils.TruncateAt.END);}
    static GradientDrawable panel(){return shape(PANEL,PANEL_RADIUS);}
    /** Pearl focus and a fine outline keep the artwork visible on the app grid. */
    private static boolean neutral(int accent){return accent==0xFFF7F7FA||accent==0xFFFFFFFF||accent==WHITE||accent==0xFFE2E7E2;}
    static int pearl(int accent){return neutral(accent)?0xFFF1F4F1:accent;}
    static int cue(int accent){return neutral(accent)?SILVER:accent;}
    static int tint(int color,int alpha){return (color&0x00FFFFFF)|(alpha<<24);}
    static GradientDrawable pill(boolean focused,int accent){
        return shape(focused?pearl(accent):0xFF282A2C,40);
    }
    static GradientDrawable artworkFocus(int accent,int radius){
        GradientDrawable edge=shape(android.graphics.Color.TRANSPARENT,radius);
        edge.setStroke(4,pearl(accent));return edge;
    }
    /** Generous hit areas; focus has one meaning throughout the interface. */
    static Drawable row(boolean focus,int accent){return new Row(focus,accent);}
    static Drawable option(int accent){
        StateListDrawable states=new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused},row(true,accent));
        states.addState(android.util.StateSet.WILD_CARD,row(false,accent));
        return states;
    }
    static Drawable category(int accent){
        StateListDrawable states=new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused},shape(pearl(accent),CONTROL_RADIUS));
        states.addState(new int[]{android.R.attr.state_activated},shape(tint(cue(accent),37),CONTROL_RADIUS));
        return states;
    }
    private static final class Row extends Drawable {
        final boolean focus;final int accent;final Paint paint=new Paint(Paint.ANTI_ALIAS_FLAG);final RectF rect=new RectF();
        Row(boolean f,int color){focus=f;accent=color;}
        public void draw(Canvas c){Rect b=getBounds();if(focus){rect.set(b);paint.setColor(pearl(accent));c.drawRoundRect(rect,CONTROL_RADIUS,CONTROL_RADIUS,paint);}else{paint.setColor(LINE);c.drawRect(b.left+18,b.bottom-1,b.right-18,b.bottom,paint);}}
        public void setAlpha(int a){}public void setColorFilter(ColorFilter f){}public int getOpacity(){return PixelFormat.TRANSLUCENT;}
    }
    /** One text node keeps rows light while giving title and supporting text different weight. */
    static void rowText(TextView view,String title,String detail,boolean focus){
        String text=title+(detail.isEmpty()?"":"\n"+detail);SpannableString styled=new SpannableString(text);
        if(!detail.isEmpty()){int at=title.length()+1;styled.setSpan(new RelativeSizeSpan(.78f),at,text.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);styled.setSpan(new ForegroundColorSpan(focus?0xFF404748:VelaReading.prefs(view.getContext()).getBoolean("contrast",false)?0xFFE0E1E8:SECONDARY),at,text.length(),Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);}
        view.setTextColor(focus?INK:WHITE);view.setText(styled);
    }

    /** Icons align to a common 24-unit grid without allocating per frame. */
    enum Mark { INFO, LIBRARY, TUNE, SORT, ORGANIZE, VISIBLE, HISTORY, DOWNLOAD, BOOKMARK, PLAY, CHECK, BACK, SEASONS, NEXT, PLAYLIST, SERVER, TELEVISION, REFRESH }
    static void icon(TextView label,Mark mark,int size,int color){
        Drawable d=label.getCompoundDrawables()[0];
        if(!(d instanceof Glyph)||((Glyph)d).mark!=mark||d.getBounds().width()!=size){
            d=new Glyph(mark,size);
            label.setCompoundDrawablePadding(11);
            label.setCompoundDrawables(d,null,null,null);
        }
        ((Glyph)d).ink(color);
    }
    static void command(TextView label,Mark mark,boolean focus,int accent){
        int color=focus?INK:WHITE;
        label.setTextColor(color);
        label.setBackground(focus?shape(pearl(accent),28):null);
        icon(label,mark,24,color);
    }
    static void toolbar(TextView view,Mark mark){
        view.setSingleLine();
        view.setHorizontallyScrolling(false);
        view.setEllipsize(TextUtils.TruncateAt.END);
        view.setIncludeFontPadding(false);
        view.setPadding(12,0,12,0);
        view.setGravity(android.view.Gravity.CENTER_VERTICAL|android.view.Gravity.START);
        view.setAutoSizeTextTypeUniformWithConfiguration(16,22,1,android.util.TypedValue.COMPLEX_UNIT_PX);
        int color=Appearance.accent(view.getContext());
        command(view,mark,false,color);
        view.setOnFocusChangeListener((v,focus)->command(view,mark,focus,color));
    }
    /** A dark keyline keeps focus visible even over a white adaptive icon. */
    static Drawable appFocus(int accent){
        GradientDrawable inner=shape(Color.TRANSPARENT,36);
        inner.setStroke(3,0xCC0A0A0B);
        LayerDrawable layers=new LayerDrawable(new Drawable[]{artworkFocus(accent,39),inner});
        layers.setLayerInset(1,4,4,4,4);
        return layers;
    }
    private static final class Glyph extends Drawable{
        final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
        final Mark mark;
        final Path outline=new Path();
        Glyph(Mark m,int size){
            mark=m;
            setBounds(0,0,size,size);
            pen.setStyle(Paint.Style.STROKE);pen.setStrokeWidth(1.85f);
            pen.setStrokeCap(Paint.Cap.ROUND);pen.setStrokeJoin(Paint.Join.ROUND);
            switch(mark){
                case BOOKMARK:
                    outline.moveTo(5,21);outline.lineTo(5,5);outline.quadTo(5,3,7,3);outline.lineTo(17,3);
                    outline.quadTo(19,3,19,5);outline.lineTo(19,21);outline.lineTo(12,16);outline.close();break;
                case PLAY:
                    pen.setStyle(Paint.Style.FILL);outline.moveTo(6,3);outline.lineTo(21,12);outline.lineTo(6,21);outline.close();break;
                case VISIBLE:
                    outline.moveTo(2,12);outline.cubicTo(7,2,17,2,22,12);outline.cubicTo(17,22,7,22,2,12);outline.close();break;
                case HISTORY:outline.addArc(3,3,21,21,-143,296);break;
                default:break;
            }
        }
        void ink(int color){if(pen.getColor()!=color){pen.setColor(color);invalidateSelf();}}
        @Override public void draw(Canvas c){
            Rect b=getBounds();c.save();c.translate(b.left,b.top);c.scale(b.width()/24f,b.height()/24f);
            switch(mark){
                case INFO:c.drawCircle(12,12,9.3f,pen);c.drawLine(12,11,12,16.5f,pen);c.drawCircle(12,7.3f,.42f,pen);break;
                case PLAYLIST:
                    for(int i=0;i<3;i++){float y=6+i*6;c.drawCircle(4,y,.75f,pen);c.drawLine(9,y,21,y,pen);}
                    break;
                case SERVER:
                    for(int i=0;i<2;i++){float y=4+i*9;c.drawRoundRect(2.5f,y,21.5f,y+7,2,2,pen);c.drawCircle(6.5f,y+3.5f,.5f,pen);}
                    break;
                case TELEVISION:
                    c.drawRoundRect(2,4,22,17,2,2,pen);
                    c.drawLine(12,17,12,20,pen);c.drawLine(8,20,16,20,pen);break;
                case REFRESH:
                    c.drawArc(3,3,21,21,-24,321,false,pen);
                    c.drawLine(20,3,20,9,pen);c.drawLine(14,9,20,9,pen);break;
                case LIBRARY:c.drawRoundRect(3,3,8,21,1,1,pen);c.drawLine(12,3,12,21,pen);c.drawLine(16,4,21,20,pen);break;
                case SORT:c.drawLine(3,6,16,6,pen);c.drawLine(3,12,12,12,pen);c.drawLine(3,18,8,18,pen);c.drawLine(18,9,18,20,pen);c.drawLine(14.5f,16.5f,18,20,pen);c.drawLine(21.5f,16.5f,18,20,pen);break;
                case TUNE:
                    for(int i=0;i<2;i++){int x=i==0?9:15,y=i==0?7:17;c.drawLine(2,y,x-3,y,pen);c.drawCircle(x,y,3,pen);c.drawLine(x+3,y,22,y,pen);}break;
                case ORGANIZE:
                    for(int i=0;i<4;i++){int x=3+(i%2)*11,y=3+(i/2)*11;c.drawRoundRect(x,y,x+7,y+7,2,2,pen);}break;
                case VISIBLE:c.drawPath(outline,pen);c.drawCircle(12,12,3.2f,pen);break;
                case DOWNLOAD:c.drawLine(12,3,12,15,pen);c.drawLine(7,10,12,15,pen);c.drawLine(17,10,12,15,pen);c.drawLine(4,20,20,20,pen);break;
                case HISTORY:c.drawPath(outline,pen);c.drawLine(12,7,12,12,pen);c.drawLine(12,12,15,14,pen);
                    c.drawLine(3,2.5f,3,8,pen);c.drawLine(3,8,8,8,pen);break;
                case CHECK:c.drawLine(3,12,9,18,pen);c.drawLine(9,18,21,5,pen);break;
                case SEASONS:c.drawRoundRect(2,7,22,20,3,3,pen);c.drawLine(6,3,18,3,pen);break;
                case NEXT:c.rotate(180,12,12); // fall through
                case BACK:c.drawLine(3,12,21,12,pen);c.drawLine(3,12,10,5,pen);c.drawLine(3,12,10,19,pen);break;
                default:c.drawPath(outline,pen);
            }
            c.restore();
        }
        @Override public int getOpacity(){return PixelFormat.TRANSLUCENT;}
        @Override public void setAlpha(int a){pen.setAlpha(a);invalidateSelf();}
        @Override public void setColorFilter(ColorFilter f){pen.setColorFilter(f);invalidateSelf();}
    }
}
