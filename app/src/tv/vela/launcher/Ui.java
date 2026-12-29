package tv.vela.launcher;

import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Typeface;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Fonts and text for the home screen, the screensaver and the settings. Font: Inter (variable, assets/fonts, SIL OFL),
 * with the "display" optical size for large text and the "text" size for small text; without it, the system font at a
 * similar weight.
 */
final class Ui {
    private Ui() {}

    static final Locale PT = new Locale("pt", "BR");
    static final Locale ES = new Locale("es", "ES");
    static String language = language();
    static boolean en = language.equals("en"), es = language.equals("es");
    static Typeface displayMedium, displaySemibold, regular, medium, semibold;
    private static Typeface thin, light;

    // These weights are only used by large clocks on the ambient screens.
    static synchronized Typeface thin(Context c) {
        if (thin == null) thin = font(c.getAssets(), 32, 200);
        return thin;
    }
    static synchronized Typeface light(Context c) {
        if (light == null) light = font(c.getAssets(), 32, 300);
        return light;
    }
    private static boolean loaded,fullFonts;
    private static final Rect BOUNDS = new Rect();
    private static final RectF OVAL = new RectF();

    static synchronized void init(Context c) {
        L10n.init(c,Config.LANGUAGE);language=L10n.language();en=language.equals("en");es=language.equals("es");
        boolean full=VelaEdition.mode(c).equals("full");
        if(loaded&&full==fullFonts)return;
        fullFonts=full;
        if(!full){AssetManager fonts=c.getAssets();regular=font(fonts,14,400);medium=font(fonts,14,500);displaySemibold=font(fonts,32,600);displayMedium=font(fonts,32,500);semibold=displaySemibold;thin=light=null;loaded=true;return;}
        loaded = true;
        AssetManager a = c.getAssets();
        displayMedium = font(a, 32, 500);
        displaySemibold = font(a, 32, 600);
        regular = font(a, 14, 400);
        medium = font(a, 14, 500);
        semibold = font(a, 14, 600);
    }

    /** Inter at an optical size (14 = text, 32 = display) and weight; the system font if the file is missing. */
    private static Typeface font(AssetManager a, int opticalSize, int weight) {
        try {
            Typeface t = new Typeface.Builder(a, FONT)
                    .setFontVariationSettings("'opsz' " + opticalSize + ", 'wght' " + weight).build();
            if (t != null) return t;
        } catch (RuntimeException ignored) {
            // Fall back to the system face if the asset is absent or unusable.
        }
        return android.os.Build.VERSION.SDK_INT>=28?Typeface.create(Typeface.DEFAULT,weight,false):Typeface.create("sans-serif",weight>=600?Typeface.BOLD:Typeface.NORMAL);
    }

    private static final String FONT = "fonts/InterVariable.ttf";

    /** Unsupported TV languages use English. */
    private static String language() {
        String lang = Config.LANGUAGE.trim().toLowerCase(Locale.ROOT);
        if (lang.equals("auto")) lang = Locale.getDefault().getLanguage();
        return L10n.normalize(lang);
    }

    static Locale locale() { return L10n.locale(); }

    static String apiLanguage() { return locale().toLanguageTag(); }

    static Paint text(Typeface face, float size, int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
        p.setTypeface(face);
        p.setTextSize(size);
        p.setColor(color);
        return p;
    }

    /** Fixed-width digits (the clock and the prices don't jitter when a digit changes). */
    static Paint numbers(Typeface face, float size, int color) {
        Paint p = text(face, size, color);
        p.setFontFeatureSettings("'tnum'");
        return p;
    }

    /** Height of capital letters (and digits) above the baseline. */
    static float cap(Paint p) {
        synchronized (BOUNDS) {
            p.getTextBounds("H8", 0, 2, BOUNDS);
            return -BOUNDS.top;
        }
    }

    /** Half the cap height: added to the center line, it gives the baseline that centers the text. */
    static float halfCap(Paint p) {
        return cap(p) / 2f;
    }

    /** Left bearing of the first character (large, thin fonts start a little inward). */
    static float leftBearing(Paint p, String s) {
        if (s.isEmpty()) return 0;
        synchronized (BOUNDS) {
            p.getTextBounds(s, 0, 1, BOUNDS);
            return BOUNDS.left;
        }
    }

    static int alpha(int color, float a) {
        int base = (color >>> 24) & 255;
        return (Math.round(base * Math.max(0, Math.min(1, a))) << 24) | (color & 0xFFFFFF);
    }

    static float clamp(float v) {
        return Math.max(0, Math.min(1, v));
    }

    static String tr(String pt, String english, String spanish) {
        return L10n.tr(pt,english,spanish);
    }

    static String problem(String english, String spanish) { return L10n.tr(english,english,spanish); }

    /** "21:47" (in English, "9:47", like the iPhone in the US). */
    static String clock(long now) {
        return en ? new SimpleDateFormat("h:mm", Locale.US).format(new Date(now))
                : new SimpleDateFormat("HH:mm", locale()).format(new Date(now));
    }

    /** "5:21" (sunrise and sunset; in English, "5:21 AM"). */
    static String time(long at) {
        return en ? new SimpleDateFormat("h:mm a", Locale.US).format(new Date(at))
                : new SimpleDateFormat("H:mm", locale()).format(new Date(at));
    }

    /** "domingo, 18 de outubro" (lowercase, like the iPhone in Portuguese); "Sunday, October 18" in English. */
    static String date(long now) {
        return en ? new SimpleDateFormat("EEEE, MMMM d", Locale.US).format(new Date(now))
                : new SimpleDateFormat("EEEE, d 'de' MMMM", locale()).format(new Date(now));
    }

    /** Spinning arc (work in progress). */
    static void spinner(Canvas c, float cx, float cy, float r, float seconds, Paint stroke) {
        OVAL.set(cx - r, cy - r, cx + r, cy + r);
        c.drawArc(OVAL, (seconds * 360f) % 360f, 270f, false, stroke);
    }
}
