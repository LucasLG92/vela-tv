package tv.vela.launcher;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** Native first-run and reversible mode selection. No library, player or IPTV client is constructed. */
public class EditionActivity extends Activity {
    static final int IMPORT=9061;
    private TextView message;
    private String setupMode="",lastMode="",lastPreset="";
    private boolean choosingInputs;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private Future<?> importing;private boolean busy;
    @Override public void onCreate(Bundle state){super.onCreate(state);if(!VelaEdition.mode(this).isEmpty()&&VelaSessions.blocked(this)){startActivity(new Intent().setClassName(getPackageName(),VelaEdition.home(this)).putExtra("velaTools",4));finish();return;}Ui.init(this);setupMode=state==null||!VelaEdition.mode(this).isEmpty()?"":state.getString("setupMode","");choosingInputs=!setupMode.isEmpty()&&state!=null&&state.getBoolean("choosingInputs");
        if(state!=null){lastMode=state.getString("lastMode","");lastPreset=state.getString("lastPreset","");}
        render();}
    private void render(){
        FrameLayout root=new FrameLayout(this);root.setBackground(VelaTheme.canvas());setContentView(root);
        VelaReading.Stage stage=new VelaReading.Stage(this,1920,1080);root.addView(stage,new FrameLayout.LayoutParams(-1,-1));getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        if(choosingInputs){renderInputStyles(stage);return;}
        if(!setupMode.isEmpty()){
            VelaHomePresets picker=new VelaHomePresets(this,setupMode.equals("lite"),lastPreset,false,this::chooseHome,this::backToMode);
            FrameLayout page=new FrameLayout(this);stage.addView(page);
            put(page,picker,82,70,1790,940);picker.focusChoice();
            return;
        }
        FrameLayout page=new FrameLayout(this);stage.addView(page);
        header(page,L10n.text("Choose your Vela"),L10n.text("One app. Choose the experience that fits this television."));
        int height=VelaReading.scale(this)>1.1f?288:236;
        int top=494-height/2;
        View full=card(R.drawable.nav_library,L10n.text("Full"),L10n.text("Plex, Jellyfin, IPTV, antenna, HDMI and apps."),()->choose("full"));
        full.setEnabled(VelaEdition.fullAvailable());full.setAlpha(VelaEdition.fullAvailable()?1:.45f);full.setFocusable(VelaEdition.fullAvailable());
        put(page,full,160,top,784,height);
        View lite=card(R.drawable.nav_tv,L10n.text("Lite"),L10n.text("HDMI, antenna and apps. Only the essentials start."),()->choose("lite"));
        put(page,lite,976,top,784,height);
        message=label(VelaEdition.fullAvailable()?L10n.text("You can change modes in Settings. Your profiles and accounts stay saved."):L10n.text("This Android version supports Lite. Full requires Android 11 or newer."),25);
        message.setTextColor(VelaTheme.SECONDARY);message.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        VelaTheme.icon(message,VelaTheme.Mark.INFO,29,VelaTheme.SECONDARY);
        put(page,message,162,top+height+28,1596,90);
        if(legacyInstalled()){View migration=button(L10n.text("Import current Lite profile"),this::importLegacy);put(page,migration,160,820,700,76);}
        if(!VelaEdition.mode(this).isEmpty())put(page,backButton(this::openHome),1510,820,250,76);
        String focusMode=lastMode.isEmpty()?VelaEdition.mode(this):lastMode;
        (focusMode.equals("lite")||!VelaEdition.fullAvailable()?lite:full).requestFocus();
    }
    private void header(FrameLayout page,String title,String subtitle){
        ImageView mark=new ImageView(this);mark.setImageResource(R.drawable.vela_mark);
        android.graphics.ColorMatrix neutral=new android.graphics.ColorMatrix();neutral.setSaturation(0);
        mark.setColorFilter(new android.graphics.ColorMatrixColorFilter(neutral));
        mark.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);put(page,mark,160,144,122,122);
        TextView heading=label(title,56);heading.setTypeface(Ui.displaySemibold);put(page,heading,316,116,1444,94);
        TextView copy=label(subtitle,27);copy.setGravity(Gravity.TOP);copy.setTextColor(VelaTheme.SECONDARY);
        put(page,copy,318,222,1442,90);
    }
    private TextView label(String text,int size){
        TextView v=new TextView(this);v.setText(text);VelaReading.textSize(v,size);
        v.setTextColor(VelaTheme.WHITE);v.setTypeface(Ui.medium);v.setIncludeFontPadding(false);
        v.setGravity(Gravity.CENTER_VERTICAL);v.setMaxLines(2);v.setEllipsize(android.text.TextUtils.TruncateAt.END);return v;
    }
    private View card(int symbol,String title,String detail,Runnable action){
        LinearLayout box=new LinearLayout(this);
        box.setFocusable(true);box.setFocusableInTouchMode(true);box.setDefaultFocusHighlightEnabled(false);
        int accent=VelaReading.accent(this),cue=VelaTheme.cue(accent);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(42,0,42,0);
        TextView heading=label(title,41),body=label(detail,27);
        android.graphics.drawable.Drawable icon=getDrawable(symbol).mutate();
        icon.setBounds(0,0,46,46);icon.setTint(cue);
        heading.setCompoundDrawables(icon,null,null,null);heading.setCompoundDrawablePadding(20);
        heading.setTypeface(Ui.displaySemibold);
        box.addView(heading,new LinearLayout.LayoutParams(-1,-2));
        body.setMaxLines(3);body.setTextColor(VelaTheme.SECONDARY);body.setPadding(0,20,0,0);
        box.addView(body,new LinearLayout.LayoutParams(-1,-2));
        box.setContentDescription(title+". "+detail);box.setBackground(VelaTheme.shape(VelaTheme.CARD,26));
        box.setOnFocusChangeListener((v,focus)->{
            box.setBackground(VelaTheme.shape(focus?VelaTheme.pearl(accent):VelaTheme.CARD,26));
            icon.setTint(focus?VelaTheme.INK:cue);
            heading.setTextColor(focus?VelaTheme.INK:VelaTheme.WHITE);
            body.setTextColor(focus?0xFF404040:VelaTheme.SECONDARY);
        });
        box.setOnClickListener(v->action.run());return box;
    }
    private View backButton(Runnable action){
        TextView back=label(L10n.text("Back"),25);
        int accent=VelaReading.accent(this);
        back.setFocusable(true);back.setDefaultFocusHighlightEnabled(false);back.setPadding(24,0,24,0);
        VelaTheme.command(back,VelaTheme.Mark.BACK,false,accent);
        back.setOnFocusChangeListener((v,f)->VelaTheme.command(back,VelaTheme.Mark.BACK,f,accent));
        back.setOnClickListener(v->action.run());return back;
    }
    private View button(String text,Runnable action){
        TextView v=label(text,24);int accent=VelaReading.accent(this);
        v.setGravity(Gravity.CENTER);v.setFocusable(true);v.setDefaultFocusHighlightEnabled(false);
        v.setBackground(VelaTheme.option(accent));
        v.setOnFocusChangeListener((w,f)->v.setTextColor(f?VelaTheme.INK:VelaTheme.WHITE));
        v.setOnClickListener(w->action.run());return v;
    }
    private void put(FrameLayout parent,View v,int x,int y,int w,int h){FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(w,h);p.leftMargin=x;p.topMargin=y;parent.addView(v,p);}
    private void backToMode(){setupMode="";render();}
    private void chooseHome(String preset){
        lastPreset=preset;
        if(VelaLayout.DEVICES.equals(preset)){choosingInputs=true;render();}
        else firstHome(preset);
    }
    private void renderInputStyles(VelaReading.Stage stage){
        FrameLayout page=new FrameLayout(this);stage.addView(page);
        header(page,L10n.text("HDMI layout"),L10n.text("Choose how HDMI inputs appear for this profile."));
        TvInputs.Layout current=TvInputs.Layout.selected(this);
        for(TvInputs.Layout style:TvInputs.Layout.values()){
            int y=340+style.ordinal()*142;
            View choice=button(style.label(),()->{style.save(this);firstHome(VelaLayout.DEVICES);});
            choice.setContentDescription(style.label()+". "+L10n.text(style.detail));
            put(page,choice,160,y,600,98);
            TextView detail=label(L10n.text(style.detail),25);detail.setTextColor(VelaTheme.SECONDARY);
            put(page,detail,820,y,940,98);
            if(style==current)choice.requestFocus();
        }
        put(page,backButton(this::backToPresets),160,828,250,76);
    }
    private void backToPresets(){choosingInputs=false;render();}
    private void firstHome(String preset){
        try{
            VelaLayout.save(this,VelaLayout.preset(VelaLayout.read(this),preset));
            VelaEdition.select(this,setupMode);
            if(setupMode.equals("full")){Personalization.prepare(this);Personalization.complete(this);}
            openHome();
        }catch(Exception failed){
            Toast.makeText(this,L10n.text("Could not save the change."),Toast.LENGTH_SHORT).show();
        }
    }
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);out.putString("setupMode",setupMode);out.putBoolean("choosingInputs",choosingInputs);out.putString("lastMode",lastMode);out.putString("lastPreset",lastPreset);}
    private void choose(String mode){if(busy)return;if(VelaEdition.mode(this).isEmpty()){if(!mode.equals(lastMode))lastPreset="";lastMode=mode;setupMode=mode;render();return;}try{VelaEdition.select(this,mode);if(mode.equals("full")&&!VelaLayout.start(this).isEmpty()){Personalization.prepare(this);Personalization.complete(this);}openHome();}catch(RuntimeException failed){message.setText(L10n.text("Could not save mode. Try again."));}}
    private void openHome(){if(busy)return;String mode=VelaEdition.mode(this);if(mode.isEmpty())return;Intent next=new Intent(getIntent());next.removeExtra("changeMode");next.removeExtra("importLegacy");next.setClassName(getPackageName(),VelaEdition.home(this));next.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TASK);startActivity(next);finish();}
    private boolean legacyInstalled(){return getPackageManager().checkSignatures(getPackageName(),"tv.vela.launcher.lite")==PackageManager.SIGNATURE_MATCH;}
    private void importLegacy(){if(busy)return;try{startActivityForResult(new Intent().setClassName("tv.vela.launcher.lite","tv.vela.launcher.LiteExportActivity"),IMPORT);}catch(ActivityNotFoundException|SecurityException unavailable){message.setText(L10n.text("Update the old Lite app to the migration release first."));}}
    @Override protected void onActivityResult(int request,int result,Intent data){
        super.onActivityResult(request,result,data);if(request!=IMPORT||result!=RESULT_OK||data==null||data.getData()==null||busy)return;
        Uri uri=data.getData();if(!"content".equals(uri.getScheme())||!"tv.vela.launcher.lite.migration".equals(uri.getAuthority())||!legacyInstalled())return;
        String original=VelaWorkspace.active(this),previousMode=VelaEdition.mode(this),name=VelaWorkspace.clean(data.getStringExtra("profileName"),24);busy=true;message.setText(L10n.text("Importing Lite settings…"));
        importing=worker.submit(()->{
            try(InputStream input=getContentResolver().openInputStream(uri)){
                JSONObject backup=VelaWorkspace.read(input);if(!backup.optString("edition").equals("lite"))throw new IOException("Not a Lite profile");
                main.post(()->{if(isFinishing()||isDestroyed()||!VelaWorkspace.active(this).equals(original)||VelaSessions.blocked(this)){busy=false;return;}
                    String created=null;boolean reuse=previousMode.isEmpty()&&VelaWorkspace.profiles(this).size()==1&&pristine();
                    try{
                        if(!reuse){String base=VelaWorkspace.clean("Lite · "+(name.isEmpty()?"Profile":name),26),candidate=base;Set<String> names=new HashSet<>();for(String existing:VelaWorkspace.profiles(this).values())names.add(VelaWorkspace.normal(existing));int n=2;while(names.contains(VelaWorkspace.normal(candidate)))candidate=base+" "+n++;created=VelaWorkspace.create(this,candidate);VelaWorkspace.select(this,created);}
                        VelaEdition.select(this,"lite");VelaWorkspace.apply(this,backup,true);VelaEdition.prefs(this).edit().putBoolean("imported",true).commit();busy=false;openHome();
                    }catch(Exception failed){try{VelaWorkspace.select(this,original);if(created!=null)VelaWorkspace.delete(this,created);if(previousMode.isEmpty())VelaEdition.prefs(this).edit().remove("mode").commit();else VelaEdition.select(this,previousMode);}catch(Exception ignored){}busy=false;message.setText(L10n.text("Could not import. Your existing profiles were kept."));}
                });
            }catch(Exception failed){main.post(()->{if(!isFinishing()&&!isDestroyed()){busy=false;message.setText(L10n.text("Could not import. Your existing profiles were kept."));}});}
        });
    }
    private boolean pristine(){try{return !VelaEdition.prefs(this).getBoolean("imported",false)&&VelaWorkspace.snapshot(this).getJSONObject("settings").length()==0;}catch(Exception invalid){return false;}}
    @Override public void onBackPressed(){if(busy)return;if(choosingInputs)backToPresets();else if(!setupMode.isEmpty())backToMode();else if(!VelaEdition.mode(this).isEmpty())openHome();}
    @Override protected void onDestroy(){if(importing!=null)importing.cancel(true);worker.shutdownNow();main.removeCallbacksAndMessages(null);super.onDestroy();}
}
