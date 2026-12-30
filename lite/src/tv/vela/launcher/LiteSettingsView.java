package tv.vela.launcher;

import android.content.*;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import java.io.*;
import java.util.*;
import static tv.vela.launcher.LiteTvUi.*;

/** One settings surface: fixed categories, one aligned detail panel, deterministic remote focus. */
final class LiteSettingsView extends FrameLayout {
    interface Host {void navigation();void category(int page);void homeSettings();void systemSettings();void antenna();void appearance();void install();}
    private final int accent;
    private final boolean largeText;
    private final Host host;private final LiteUpdateManager updates;private final FrameLayout right;
    private final View[] categories=new View[5];private final TextView[] categoryText=new TextView[5];private final Icon[] icons=new Icon[5];
    private final List<View> controls=new ArrayList<>();private int page=-1;private boolean building=true,credits,languages,hdmiChoices;
    private TextView updateStatus,updatePrimary,updateCheck;private Row automatic,download,channel;
    private void put(FrameLayout parent,View v,int x,int y,int w,int h){LayoutParams p=new LayoutParams(w,h);p.leftMargin=x;p.topMargin=y;if(parent==right&&rowBody!=null&&y>=184){p.topMargin=y-(page==2?184:204);rowBody.addView(v,p);}else parent.addView(v,p);}
    private final String[] titles={t("Television","Televisión"),t("Appearance","Aspecto"),t("Updates","Actualizaciones"),t("System","Sistema"),t("Information","Información")};
    LiteSettingsView(Context c,LiteUpdateManager updates,int initial,Host host){super(c);accent=VelaReading.accent(c);this.host=host;this.updates=updates;right=new FrameLayout(c);
        largeText=VelaReading.scale(c)>1.05f;
        put(this,right,520,12,1218,904);
        sectionTitle=text(c,"",34,VelaTheme.WHITE);sectionTitle.setSingleLine(false);
        sectionTitle.setMaxLines(2);sectionTitle.setTypeface(Ui.displaySemibold);
        sectionTitle.setLetterSpacing(-.018f);sectionTitle.setAutoSizeTextTypeUniformWithConfiguration(26,40,2,android.util.TypedValue.COMPLEX_UNIT_PX);
        put(this,sectionTitle,78,20,422,92);
        sectionNote=text(c,"",24,VelaTheme.SECONDARY);sectionNote.setTypeface(Ui.regular);
        sectionNote.setSingleLine(false);sectionNote.setMaxLines(3);sectionNote.setGravity(Gravity.TOP);
        SettingsViewport.note(this,sectionNote);
        for(int i=0;i<5;i++){final int index=i;FrameLayout row=new FrameLayout(c);row.setId(View.generateViewId());row.setFocusable(true);row.setFocusableInTouchMode(true);row.setDefaultFocusHighlightEnabled(false);Icon icon=new Icon(c,i);icons[i]=icon;put(row,icon,22,19,34,34);TextView label=text(c,titles[i],27,VelaTheme.WHITE);categoryText[i]=label;SettingsSample.categoryText(label);put(row,label,74,0,308,72);put(this,row,78,144+i*82,422,72);categories[i]=row;row.setBackground(new SettingsSample.Surface(accent,true));row.setContentDescription(titles[i]);row.setOnFocusChangeListener((v,focus)->{if(!building&&focus)select(index);skin();});row.setOnClickListener(v->{select(index);focusControl();});row.setOnKeyListener((v,key,event)->{if(event.getAction()!=KeyEvent.ACTION_DOWN)return false;if(key==KeyEvent.KEYCODE_DPAD_LEFT){host.navigation();return true;}if(key==KeyEvent.KEYCODE_DPAD_RIGHT){select(index);focusControl();return true;}if(key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN){categories[Math.max(0,Math.min(4,index+(key==KeyEvent.KEYCODE_DPAD_DOWN?1:-1)))].requestFocus();return true;}return false;});}
        identity=new SettingsViewport.Identity(this,sectionTitle,LiteUpdateManager.version(c));
        building=false;select(Math.max(0,Math.min(4,initial)));categories[page].requestFocus();}
    private SharedPreferences prefs(){return VelaWorkspace.prefs(getContext(),"lite_home");}
    private SharedPreferences television(){return VelaWorkspace.prefs(getContext(),"lite_tv");}
    private static String on(boolean enabled){return enabled?t("On","Activado"):t("Off","Desactivado");}
    private void select(int value){if(page==value&&right.getChildCount()>0){skin();return;}page=value;credits=false;languages=false;hdmiChoices=false;host.category(page);render(-1);skin();}
    private void skin(){for(int i=0;i<5;i++)if(categories[i]!=null){boolean focused=categories[i].hasFocus();categories[i].setActivated(page==i);categoryText[i].setTypeface(page==i?Ui.semibold:Ui.medium);categoryText[i].setTextColor(focused?VelaTheme.INK:page==i?VelaTheme.WHITE:VelaTheme.SECONDARY);icons[i].color(focused?VelaTheme.INK:page==i?VelaTheme.cue(accent):VelaTheme.SECONDARY);}}
    private TextView sectionTitle,sectionNote;
    private final SettingsViewport.Identity identity;
    private FrameLayout rowBody;private int rowBottom;private final int[] focusMemory=new int[5];
    private void header(String title,String caption){
        sectionTitle.setText(title);
        identity.show(!languages&&!hdmiChoices&&page!=4);
        sectionNote.setText(page==2?"":caption);
        ScrollView viewport=new SettingsViewport(getContext());
        rowBody=new FrameLayout(getContext());
        viewport.addView(rowBody,new ScrollView.LayoutParams(-1,-2));
        LayoutParams bounds=new LayoutParams(1218,884);bounds.topMargin=12;
        right.addView(viewport,bounds);
    }
    private Row row(String label,String value,int y,Runnable click){boolean preview=page==0&&controls.size()<2;
        int height=preview?VelaGuidePreview.CARD_HEIGHT:largeText?102:page==3?82:90;
        Row view=new Row(label,value,click,height,preview);

        int index=controls.size();
        if(preview){
            VelaGuidePreview.tile(view,view.label,view.detail,index==0,accent);
            put(right,view,42+index*VelaGuidePreview.CARD_STEP,204,VelaGuidePreview.CARD_WIDTH,height);
            rowBottom=204+height;controls.add(view);return view;
        }
        boolean appearance=page==1&&!languages&&!hdmiChoices;
        boolean gap=appearance&&(index==4||index==6)||page==3&&index==2||page==0&&index==2;
        int top=Math.max(y,rowBottom+(gap?18:0));
        put(right,view,42,top,1134,height);
        if(appearance){
            if(index==0)SettingsSample.attach(view,view.label,SettingsSample.STYLE,VelaStyle.selected(getContext()));
            if(index==1)SettingsSample.attach(view,view.label,SettingsSample.HDMI,TvInputs.Layout.selected(getContext()).ordinal());
            if(index==2)SettingsSample.attach(view,view.label,SettingsSample.BACKGROUND,prefs().getBoolean("black_background",false)?0:1);
            if(index==3)SettingsSample.attach(view,view.label,SettingsSample.WIDGETS,0);
        }
        if(hdmiChoices&&index<TvInputs.Layout.values().length)SettingsSample.attach(view,view.label,SettingsSample.HDMI,index);
        rowBottom=top+height;controls.add(view);return view;
    }
    private void note(String message,int y){
        TextView v=text(getContext(),message,24,VelaTheme.SECONDARY);
        v.setTypeface(Ui.regular);v.setSingleLine(false);v.setGravity(Gravity.TOP);
        v.setLineSpacing(3,1);v.setMaxLines(5);
        put(right,v,70,Math.max(y,rowBottom+28),1074,LayoutParams.WRAP_CONTENT);
    }
    private void render(int focus){building=true;right.setDescendantFocusability(FOCUS_BLOCK_DESCENDANTS);right.removeAllViews();rowBody=null;rowBottom=184;controls.clear();updateStatus=updatePrimary=null;automatic=download=channel=null;Context c=getContext();
        if(hdmiChoices){
            header(L10n.text("HDMI layout"),L10n.text("Choose how HDMI inputs appear for this profile."));
            TvInputs.Layout current=TvInputs.Layout.selected(c);
            for(TvInputs.Layout layout:TvInputs.Layout.values())row(layout.label(),layout==current?"✓":"",204,()->{layout.save(c);hdmiChoices=false;render(1);});
            row(L10n.text("Manage HDMI inputs"),"›",204,()->VelaHdmiPorts.manage((android.app.Activity)c,TvInputs.all(c),()->{}));
            showChoices(current.ordinal());return;
        }
        if(languages){
            header(L10n.text("Language"),L10n.text("Choose a language or follow this television's system language."));
            int current=Math.max(0,Arrays.asList(L10n.CODES).indexOf(L10n.choice()));
            for(int i=0;i<L10n.CODES.length;i++){
                final String code=L10n.CODES[i];
                row(i==0?L10n.text("System language"):L10n.NAMES[i],i==current?"✓":"",204+i*98,()->{
                    if(!L10n.choose(c,code)){Toast.makeText(c,L10n.text("Could not save language."),Toast.LENGTH_SHORT).show();return;}
                    Ui.init(c);
                    ((android.app.Activity)c).recreate();
                });
            }
            showChoices(current);return;
        }
        if(page==0){
            header(titles[0],t("Channels, programmes and your TV guide.","Canales, programas y tu guía de televisión."));
            boolean cards=television().getBoolean("channel_view",false);
            row(L10n.text("Guide"),cards?"":"✓",204,()->chooseLayout(false));
            row(L10n.text("Channels"),cards?"✓":"",204,()->chooseLayout(true));
            TextView subtitle=text(c,L10n.text("Antenna settings").toUpperCase(Ui.locale()),20,VelaTheme.MUTED);
            subtitle.setTypeface(Ui.semibold);subtitle.setLetterSpacing(.08f);put(right,subtitle,70,rowBottom+12,1074,36);
            boolean online=television().getBoolean("online_guide",true);
            Row guide=row(L10n.text("Online programme guide"),on(online),rowBottom+58,()->{
                television().edit().putBoolean("online_guide",!online).apply();render(2);
            });
            SettingsSample.toggle(guide.detail,online,accent);
            row(L10n.text("Channels and tuning"),"›",rowBottom,host::antenna);
            row(L10n.text("Guide corrections"),"›",rowBottom,()->((VelaHub.Owner)c).tools(9));
            row(L10n.text("Reading and margins"),"›",rowBottom,()->((VelaHub.Owner)c).tools(2));
            note(L10n.text("The channels come from your television. The dobleM programme guide completes their schedules; antenna information remains available offline."),rowBottom+28);
        }
        else if(page==1){header(titles[1],t("Make Vela Lite feel like yours.","Dale tu estilo a Vela Lite."));row(L10n.text("Visual styles"),VelaStyle.name(VelaStyle.selected(c)),204,()->((VelaHub.Owner)c).toolsStyles());row(L10n.text("HDMI layout"),TvInputs.Layout.selected(c).label(),290,()->{hdmiChoices=true;render(TvInputs.Layout.selected(c).ordinal());});row(t("Background","Fondo"),prefs().getBoolean("black_background",false)?t("Black","Negro"):t("Graphite","Grafito"),290,()->{prefs().edit().putBoolean("black_background",!prefs().getBoolean("black_background",false)).apply();host.appearance();render(2);});row(L10n.text("Home widgets"),"›",376,()->((VelaHub.Owner)getContext()).tools(VelaHub.WIDGETS));row(t("Focus movement","Movimiento al enfocar"),prefs().getBoolean("reduce_motion",false)?t("Reduced","Reducido"):t("Subtle","Suave"),462,()->{prefs().edit().putBoolean("reduce_motion",!prefs().getBoolean("reduce_motion",false)).apply();render(4);});String[] starts={t("HDMI inputs","Entradas HDMI"),t("Television","Televisión"),t("Apps","Aplicaciones")};int start=LiteHomeActivity.startSection(getContext(),prefs().getInt("start_section",0));row(t("When pressing Home","Al pulsar Inicio"),starts[start],498,()->{try{org.json.JSONObject layout=VelaLayout.read(getContext());if(layout.has("start")){layout.remove("start");VelaLayout.save(getContext(),layout,true);}prefs().edit().putInt("start_section",(start+1)%3).apply();render(5);}catch(Exception invalid){Toast.makeText(getContext(),L10n.text("Could not save the change."),Toast.LENGTH_SHORT).show();}});row(t("Reading and screen margins","Lectura y márgenes"),"›",596,()->((VelaHub.Owner)getContext()).tools(2));row(L10n.text("Language"),L10n.name(),720,()->{languages=true;render(0);});row(L10n.text("Performance profile"),VelaPerformance.quality(getContext()),812,()->{VelaPerformance.cycle(getContext());render(8);});}
        else if(page==2){
            header(titles[2],"Vela Lite "+LiteUpdateManager.version(c));
            FrameLayout status=new FrameLayout(c);status.setBackground(plate(VelaTheme.CARD,VelaTheme.CONTROL_RADIUS));
            put(right,status,42,194,1134,132);
            updateStatus=text(c,"",24,VelaTheme.SECONDARY);updateStatus.setSingleLine(false);updateStatus.setMaxLines(3);
            put(status,updateStatus,26,18,1082,96);
            updateCheck=button(c,"",()->{if(updates.busy())updates.cancel();else updates.check();});
            updateCheck.setBackground(SettingsControls.pill(accent,false));updateCheck.setOnFocusChangeListener((v,f)->{if(f)focusMemory[page]=0;((TextView)v).setTextColor(f?VelaTheme.INK:VelaTheme.WHITE);});put(right,updateCheck,42,350,704,76);controls.add(updateCheck);
            updatePrimary=button(c,"",()->{if(updates.ready())host.install();else updates.download();});
            updatePrimary.setBackground(SettingsControls.pill(accent,true));updatePrimary.setOnFocusChangeListener((v,f)->{if(f)focusMemory[page]=1;((TextView)v).setTextColor(f?VelaTheme.INK:VelaTheme.WHITE);});put(right,updatePrimary,42,440,704,76);controls.add(updatePrimary);
            automatic=row(t("Check automatically","Buscar automáticamente"),"",544,()->{LiteUpdateManager.prefs(c).edit().putBoolean("automatic",!updates.automatic()).apply();refreshUpdates();});
            download=row(t("Download automatically","Descargar automáticamente"),"",642,()->{LiteUpdateManager.prefs(c).edit().putBoolean("download",!updates.autoDownload()).apply();refreshUpdates();});
            if(VelaEdition.unified(c)){
                channel=row(L10n.text("Include preview releases"),"",740,()->{
                    updates.togglePreviews();
                    refreshUpdates();
                });
            }
            note(VelaEdition.unified(c)
                    ?t("New GitHub releases, on your TV. Android asks before installing and keeps your settings.","Las nuevas versiones de GitHub, en tu televisión. Android pide confirmar la instalación y conserva tu configuración.")
                    :t("Only Vela Lite releases are received. Android asks you to confirm installation.","Solo se reciben versiones de Vela Lite. Android pedirá confirmar la instalación."),770);
            refreshUpdates();
        }
        else if(page==3){header(titles[3],t("Your television's own controls.","Los controles de tu televisión."));row(t("Home screen","Pantalla de inicio"),"›",204,host::homeSettings);row(t("TV settings","Ajustes del televisor"),"›",302,host::systemSettings);
            for(String target:VelaConnectionSettings.TARGETS)
                row(VelaConnectionSettings.label(target),"›",rowBottom,()->VelaConnectionSettings.open(c,target));
            row(L10n.text("Remote shortcuts"),"›",350,()->((VelaHub.Owner)getContext()).tools(VelaHub.REMOTE));row(L10n.text("Voice and search"),"›",400,()->((VelaHub.Owner)getContext()).tools(VelaHub.SEARCH_SETTINGS));row(t("Your Vela","Tu Vela"),"›",450,()->((VelaHub.Owner)getContext()).tools(1));row(L10n.text(VelaEdition.unified(c)?"Launcher mode":"Move to unified Vela"),VelaEdition.unified(c)?L10n.text("Lite"):"›",548,()->{if(VelaEdition.unified(c))VelaEdition.chooser(c);else VelaEdition.legacyUpgrade(c);});note(t("The television manages tuning, sound, the remote and its HDMI connections.","La televisión gestiona la sintonización, el sonido, el mando y sus conexiones HDMI."),618);}
        else{header("Vela Lite",t("Your inputs, live television and apps, together.","Tus entradas, la televisión y tus apps, en un mismo lugar."));if(credits){headerCredits();}else{put(right,text(c,t("Version","Versión"),23,VelaTheme.SECONDARY),48,210,650,48);TextView version=text(c,LiteUpdateManager.version(c),23,VelaTheme.WHITE);version.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);put(right,version,710,210,420,48);row(t("Licenses and credits","Licencias y créditos"),"›",316,()->{credits=true;render(0);});note(t("A simple home screen, made for television.","Un inicio sencillo, pensado para la televisión."),474);}}
        right.setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);wire();if(focus>=0&&!controls.isEmpty())controls.get(Math.min(focus,controls.size()-1)).requestFocus();building=false;skin();}
    private void chooseLayout(boolean cards){
        if(cards==television().getBoolean("channel_view",false))return;
        television().edit().putBoolean("channel_view",cards).apply();
        render(cards?1:0);
    }
    private void wire(){
        if(!credits){
            if(page==2)SettingsSample.group(channel==null?Arrays.asList(automatic,download):Arrays.asList(automatic,download,channel));
            else SettingsSample.group(controls);
        }
        for(int i=0;i<controls.size();i++){
            View control=controls.get(i);final int index=i;
            control.setId(View.generateViewId());control.setNextFocusLeftId(categories[page].getId());
            control.setOnKeyListener((v,key,event)->{
                if(event.getAction()!=KeyEvent.ACTION_DOWN)return false;
                if(page==0&&index<2){
                    if(key==KeyEvent.KEYCODE_DPAD_RIGHT){controls.get(1).requestFocus();return true;}
                    if(key==KeyEvent.KEYCODE_DPAD_LEFT&&index==1){controls.get(0).requestFocus();return true;}
                    if(key==KeyEvent.KEYCODE_DPAD_DOWN){controls.get(2).requestFocus();return true;}
                    if(key==KeyEvent.KEYCODE_DPAD_UP)return true;
                }
                if(page==0&&index==2&&key==KeyEvent.KEYCODE_DPAD_UP){controls.get(tvColumn).requestFocus();return true;}
                if(key==KeyEvent.KEYCODE_DPAD_LEFT){categories[page].requestFocus();return true;}
                if(!(control instanceof ScrollView)&&(key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN)){
                    moveFocus(index,key==KeyEvent.KEYCODE_DPAD_DOWN?1:-1);return true;
                }
                return false;
            });
        }
        if(page==0)VelaGuidePreview.directions(controls,tvColumn);
    }
    private int tvColumn;
    private void moveFocus(int index,int direction){
        for(int next=index+direction;next>=0&&next<controls.size();next+=direction){
            View view=controls.get(next);
            if(view.isEnabled()&&view.requestFocus())return;
        }
    }
    // Keep the cursor in a picker separate from the row that opened it in Appearance.
    private int choiceFocus;
    private void showChoices(int current){
        choiceFocus=current;
        controls.get(current).setSelected(true);
        right.setDescendantFocusability(FOCUS_AFTER_DESCENDANTS);
        wire();focusControl();building=false;skin();
    }
    private void focusControl(){
        if(controls.isEmpty())return;
        int remembered=Math.min(languages||hdmiChoices?choiceFocus:focusMemory[page],controls.size()-1);
        View previous=controls.get(remembered);
        if(!previous.isEnabled()||!previous.requestFocus())moveFocus(-1,1);
    }
    void refreshUpdates(){
        if(page!=2||updateStatus==null)return;
        boolean busy=updates.busy(),offered=updates.available()!=null;
        updateStatus.setText(updates.status());
        updateCheck.setText(busy?t("Cancel","Cancelar"):t("Check for updates","Buscar actualización"));
        updatePrimary.setText(!offered?t("No update available","No hay actualización disponible"):updates.ready()?t("Install update","Instalar actualización"):t("Download update","Descargar actualización"));
        if((busy||!offered)&&updatePrimary.hasFocus())updateCheck.requestFocus();
        updatePrimary.setEnabled(offered&&!busy);
        updatePrimary.setAlpha(updatePrimary.isEnabled()?1f:.45f);
        automatic.value(on(updates.automatic()));download.value(on(updates.autoDownload()));
        if(channel!=null){
            channel.value(on(updates.previews()));
            if(busy&&channel.hasFocus())updateCheck.requestFocus();
            channel.setEnabled(!busy);
            channel.setAlpha(busy?.45f:1f);
        }
    }
    boolean back(){if(!hasFocus())return false;if(hdmiChoices){hdmiChoices=false;render(1);}else if(languages){languages=false;render(7);}else if(credits){credits=false;render(0);}else if(right.hasFocus())categories[page].requestFocus();else host.navigation();return true;}
    private void headerCredits(){ScrollView scroll=new ScrollView(getContext());scroll.setVerticalScrollBarEnabled(true);TextView body=text(getContext(),"",20,VelaTheme.SECONDARY);body.setSingleLine(false);body.setGravity(Gravity.TOP);StringBuilder all=new StringBuilder();for(String file:new String[]{"LICENSE.txt","device-icons.txt","simple-icons-CC0.txt","simple-icons-DISCLAIMER.txt","Inter-OFL.txt","LICENSE-material-symbols.txt","channel-logos.txt"})try(InputStream in=getContext().getAssets().open("licenses/"+file)){ByteArrayOutputStream bytes=new ByteArrayOutputStream();byte[] b=new byte[4096];for(int n;(n=in.read(b))!=-1;)bytes.write(b,0,n);all.append(bytes.toString("UTF-8")).append("\n\n");}catch(IOException absent){}body.setText(all);body.setPadding(8,0,30,30);scroll.addView(body);scroll.setFocusable(true);put(right,scroll,42,204,1134,636);controls.add(scroll);}
    private final class Row extends FrameLayout {
        final TextView label,detail;
        Row(String title,String value,Runnable action,int height,boolean preview){
            super(LiteSettingsView.this.getContext());
            setFocusable(true);setFocusableInTouchMode(true);setDefaultFocusHighlightEnabled(false);
            label=text(getContext(),title,preview?28:26,VelaTheme.WHITE);
            label.setSingleLine(false);label.setMaxLines(2);
            if(preview)label.setTypeface(Ui.displaySemibold);
            detail=text(getContext(),value,25,VelaTheme.SECONDARY);detail.setTypeface(Ui.regular);
            detail.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);
            boolean marker=value.equals("›")||value.equals("✓");
            if(!marker){detail.setSingleLine(false);detail.setMaxLines(2);}
            put(this,label,preview?224:28,0,preview?432:marker?982:624,height);
            SettingsControls.placeValue(this,detail,670,434,height,accent);
            setBackground(new SettingsSample.Surface(accent,false));
            setContentDescription(languages||hdmiChoices?title:title+" · "+value);
            setOnFocusChangeListener((v,f)->{
                if(f){
                    int index=Math.max(0,controls.indexOf(this));
                    if(languages||hdmiChoices)choiceFocus=index;
                    else focusMemory[page]=index;
                    if(preview)tvColumn=index;
                }
                label.setTextColor(f?VelaTheme.INK:VelaTheme.WHITE);
                if(!preview)label.setTypeface(f?Ui.semibold:Ui.medium);
                SettingsControls.styleValue(detail,f,accent);
            });
            setOnClickListener(v->action.run());
        }
        void value(String value){
            if(value.contentEquals(detail.getText()))return;
            detail.setText(value);setContentDescription(label.getText()+" · "+value);
            SettingsSample.toggle(detail,value.equals(on(true)),accent);
        }
    }
    private static final class Icon extends View {
        final int kind;final Paint paint=new Paint(3);int color=VelaTheme.WHITE;
        Icon(Context c,int kind){super(c);this.kind=kind;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        void color(int value){color=value;invalidate();}
        protected void onDraw(Canvas c){c.save();c.scale(getWidth()/32f,getHeight()/32f);paint.setColor(color);paint.setStyle(Paint.Style.STROKE);paint.setStrokeWidth(2.2f);paint.setStrokeCap(Paint.Cap.ROUND);if(kind==0){c.drawRoundRect(4,7,28,24,3,3,paint);c.drawLine(16,24,16,28,paint);c.drawLine(11,28,21,28,paint);}else if(kind==1){c.drawCircle(16,16,11,paint);c.save();c.clipRect(16,0,32,32);paint.setStyle(Paint.Style.FILL);c.drawCircle(16,16,9,paint);c.restore();}else if(kind==2){c.drawArc(5,5,27,27,35,300,false,paint);c.drawLine(25,4,25,11,paint);c.drawLine(25,11,18,9,paint);}else if(kind==3){for(int i=0;i<3;i++){int y=8+i*8,x=i==1?22:11;c.drawLine(5,y,27,y,paint);paint.setStyle(Paint.Style.FILL);c.drawCircle(x,y,3.5f,paint);paint.setStyle(Paint.Style.STROKE);}}else{c.drawCircle(16,16,11,paint);c.drawLine(16,15,16,23,paint);paint.setStyle(Paint.Style.FILL);c.drawCircle(16,9.5f,1.5f,paint);}c.restore();}
    }
}

/** Shared by the two settings controllers. The scroll indicator has its own gutter. */
final class SettingsViewport extends ScrollView {
    private final Paint pen=new Paint(Paint.ANTI_ALIAS_FLAG);
    SettingsViewport(Context context){
        super(context);
        setFocusable(false);
        setVerticalScrollBarEnabled(false);
        setOverScrollMode(OVER_SCROLL_NEVER);
        setClipToPadding(true);
        setWillNotDraw(false);
        setSmoothScrollingEnabled(!VelaFocus.reduced(context));
        pen.setStrokeCap(Paint.Cap.ROUND);
    }

    @Override public void onDrawForeground(Canvas canvas){
        super.onDrawForeground(canvas);
        if(getChildCount()==0)return;
        int height=getHeight(),total=getChildAt(0).getHeight();
        if(total<=height)return;
        float x=getWidth()-15,track=height-76;
        float length=Math.min(track,Math.max(46,track*height/total));
        float start=38+(track-length)*getScrollY()/(total-height);
        canvas.save();canvas.translate(0,getScrollY());
        pen.setStrokeWidth(3);pen.setColor(0x20FFFFFF);
        canvas.drawLine(x,38,x,height-38,pen);
        pen.setColor(VelaTheme.SECONDARY);
        canvas.drawLine(x,start,x,start+length,pen);
        pen.setStrokeWidth(2.8f);
        if(canScrollVertically(-1)){
            canvas.drawLine(x-7,18,x,11,pen);canvas.drawLine(x,11,x+7,18,pen);
        }
        if(canScrollVertically(1)){
            canvas.drawLine(x-7,height-18,x,height-11,pen);canvas.drawLine(x,height-11,x+7,height-18,pen);
        }
        canvas.restore();
    }

    /** Same profile anchor and column edges as the personalisation panel. */
    static final class Identity {
        private final View badge;
        private final TextView name,build,heading;
        Identity(FrameLayout column,TextView heading,String version){
            this.heading=heading;
            Context c=column.getContext();
            String profile=VelaWorkspace.profiles(c).get(VelaWorkspace.active(c));
            badge=new View(c);
            badge.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
            badge.setBackground(new VelaHub.ProfileBadge(profile,VelaTheme.cue(VelaReading.accent(c))));
            place(column,badge,78,26,84,84);
            name=LiteTvUi.text(c,profile,30,VelaTheme.WHITE);
            name.setTypeface(Ui.displaySemibold);
            place(column,name,184,20,316,52);
            build=LiteTvUi.text(c,L10n.text("Version")+" "+version,21,VelaTheme.SECONDARY);
            place(column,build,184,73,316,38);
            footer(column);
        }
        void show(boolean root){
            int visible=root?VISIBLE:GONE;
            badge.setVisibility(visible);
            name.setVisibility(visible);
            build.setVisibility(visible);
            heading.setVisibility(root?GONE:VISIBLE);
        }
    }

    static void note(FrameLayout column,TextView note){
        note.setGravity(Gravity.CENTER_VERTICAL);
        note.setHorizontallyScrolling(false);
        note.setEllipsize(android.text.TextUtils.TruncateAt.END);
        note.setAutoSizeTextTypeUniformWithConfiguration(21,24,1,android.util.TypedValue.COMPLEX_UNIT_PX);
        place(column,note,82,746,414,98);
    }

    private static void footer(FrameLayout column){
        Context c=column.getContext();
        View divider=new View(c);divider.setBackgroundColor(VelaTheme.LINE);
        place(column,divider,536,28,1,874);
        View rule=new View(c);rule.setBackgroundColor(VelaTheme.LINE);place(column,rule,78,854,422,1);
        String menu=Ui.tr("Menu do Vela","Vela menu","Menú de Vela");
        String options=Ui.tr("Opções","Options","Opciones");
        TextView back=LiteTvUi.text(c,menu,22,VelaTheme.SECONDARY);
        TextView next=LiteTvUi.text(c,options,22,VelaTheme.SECONDARY);
        VelaTheme.icon(back,VelaTheme.Mark.BACK,23,VelaTheme.SECONDARY);
        VelaTheme.icon(next,VelaTheme.Mark.NEXT,23,VelaTheme.SECONDARY);
        place(column,back,78,864,224,52);place(column,next,312,864,188,52);
    }

    private static void place(FrameLayout parent,View view,int x,int y,int width,int height){
        FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(width,height);
        p.leftMargin=x;p.topMargin=y;parent.addView(view,p);
    }
}
