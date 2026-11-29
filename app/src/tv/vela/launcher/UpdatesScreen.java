package tv.vela.launcher;

import android.app.Activity;
import android.content.*;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import java.util.*;

/** TV-native update controls. Android always owns the final installation confirmation. */
final class UpdatesScreen extends VelaScreen {
    private final boolean detailOnly;
    UpdatesScreen(Activity owner, Navigation navigation){this(owner,navigation,false);}
    UpdatesScreen(Activity owner, Navigation navigation,boolean detailOnly){super(owner,navigation);this.detailOnly=detailOnly;}
    @Override boolean standaloneChrome(){return !detailOnly;}
    private FrameLayout stage;
    private TextView title,status,action,check,automatic,download,channel,extra,cancel;
    private View focusBeforeJob;
    private boolean active,waitingPermission,cancelledByViewer;
    private String installAfterDownload="";
    private String message="";
    private final Updates.Listener listener=()->{if(active)render();};
    private static String t(String pt,String en,String es){return Ui.tr(pt,en,es);}
    @Override protected void onCreate(Bundle state){
        super.onCreate(state);Ui.init(this);Watchdog.install(this);
        if(detailOnly){createDetail(state);return;}
        FrameLayout root=new FrameLayout(this){@Override protected void onSizeChanged(int w,int h,int oldw,int oldh){float scale=Math.min(w/1920f,h/1080f);stage.setScaleX(scale);stage.setScaleY(scale);stage.setTranslationX((w-1920*scale)/2);stage.setTranslationY((h-1080*scale)/2);}};root.setBackgroundColor(VelaTheme.BACKGROUND);
        stage=new FrameLayout(this);stage.setPivotX(0);stage.setPivotY(0);root.addView(stage,new FrameLayout.LayoutParams(1920,1080));
        View glow=new View(this);GradientDrawable gradient=new GradientDrawable();gradient.setGradientType(GradientDrawable.RADIAL_GRADIENT);gradient.setGradientRadius(1000);gradient.setGradientCenter(.2f,.4f);gradient.setColors(new int[]{VelaTheme.PANEL,VelaTheme.BACKGROUND});glow.setBackground(gradient);put(glow,0,0,1920,1080);
        put(text(t("Atualizações","Updates","Actualizaciones"),58,0xFFF7F7FA),112,132,750,90);
        TextView heading=text(t("Sempre em dia.","Always up to date.","Siempre al día."),43,0xFFF7F7FA);put(heading,116,308,650,100);
        TextView explanation=text(t("Novas versões do GitHub, na sua TV. O Android pede confirmação antes de instalar e suas configurações são mantidas.","New GitHub releases, on your TV. Android asks before installing and keeps your settings.","Las nuevas versiones de GitHub, en tu televisión. Android pide confirmar la instalación y conserva tu configuración."),24,VelaTheme.SECONDARY);explanation.setMaxLines(5);explanation.setGravity(Gravity.TOP);explanation.setLineSpacing(6,1);put(explanation,116,444,630,190);
        put(text("Vela · "+Updates.version(this),19,VelaTheme.MUTED),116,970,650,40);
        title=text("",34,0xFFF7F7FA);put(title,936,155,840,90);status=text("",21,VelaTheme.SECONDARY);status.setMaxLines(3);status.setGravity(Gravity.TOP);put(status,936,258,840,100);
        action=button("",360,this::downloadOrInstall);
        check=button(t("Buscar agora","Check now","Buscar ahora"),452,()->{message="";Updates.check(this);});
        automatic=button("",590,()->{Updates.prefs(this).edit().putBoolean("automatic",!Updates.automaticEnabled(this)).apply();render();Updates.automatic(this);});
        download=button("",682,()->{Updates.prefs(this).edit().putBoolean("download",!Updates.automaticDownload(this)).apply();render();Updates.automatic(this);});
        channel=button("",774,()->{Updates.prefs(this).edit().putBoolean("previews",!Updates.previews(this)).putLong("checked",0).putLong("attempt",0).apply();render();Updates.automatic(this);});
        createFooter(866);
        waitingPermission=state!=null&&state.getBoolean("permission");installAfterDownload=state==null?"":state.getString("downloadForInstall","");render();setContentView(root);(Updates.state()==Updates.IDLE?check:cancel).requestFocus();
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN|View.SYSTEM_UI_FLAG_HIDE_NAVIGATION|View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);getWindow().setBackgroundDrawable(null);
    }
    private void createDetail(Bundle saved){
        stage=new FrameLayout(this);
        title=text("",26,VelaTheme.WHITE);put(title,0,0,1134,44);
        status=text("",20,VelaTheme.SECONDARY);status.setMaxLines(3);status.setGravity(Gravity.TOP);put(status,0,50,1134,66);
        action=button("",130,this::downloadOrInstall);
        check=button(t("Buscar agora","Check now","Buscar ahora"),212,()->{message="";Updates.check(this);});
        automatic=button("",294,()->{Updates.prefs(this).edit().putBoolean("automatic",!Updates.automaticEnabled(this)).apply();render();Updates.automatic(this);});
        download=button("",376,()->{Updates.prefs(this).edit().putBoolean("download",!Updates.automaticDownload(this)).apply();render();Updates.automatic(this);});
        channel=button("",458,()->{Updates.prefs(this).edit().putBoolean("previews",!Updates.previews(this)).putLong("checked",0).putLong("attempt",0).apply();render();Updates.automatic(this);});
        createFooter(540);
        TextView[] controls={action,check,automatic,download,channel,extra};for(int i=0;i<controls.length;i++){if(i>0)controls[i].setNextFocusUpId(controls[i-1].getId());if(i+1<controls.length)controls[i].setNextFocusDownId(controls[i+1].getId());}
        waitingPermission=saved!=null&&saved.getBoolean("permission");installAfterDownload=saved==null?"":saved.getString("downloadForInstall","");render();setContentView(stage);(Updates.state()==Updates.IDLE?check:cancel).requestFocus();
    }
    private void downloadOrInstall(){
        ReleaseFeed.Release release=Updates.available(this);
        if(release==null||Updates.state()!=Updates.IDLE)return;
        message="";
        if(Updates.ready(this,release))requestInstall();
        else{installAfterDownload=Updates.identity(release);Updates.download(this);}
    }
    private void createFooter(int y){
        extra=button(t("Ver no GitHub","View on GitHub","Ver en GitHub"),y,()->{
            ReleaseFeed.Release release=Updates.available(this);
            try{startActivity(new Intent(Intent.ACTION_VIEW,Uri.parse(release==null?ReleaseFeed.REPO+"/releases":release.page())));}
            catch(ActivityNotFoundException absent){message=t("Nenhum navegador disponível.","No browser available.","No hay un navegador disponible.");render();}
        });
        cancel=button(t("Cancelar","Cancel","Cancelar"),y,()->{
            if(Updates.state()==Updates.IDLE)return;
            installAfterDownload="";cancelledByViewer=true;Updates.cancel(this);
        });
    }
    private void updateControls(boolean busy,ReleaseFeed.Release release){
        if(busy){
            if(cancel.getVisibility()!=View.VISIBLE&&stage.hasFocus())focusBeforeJob=stage.findFocus();
            cancel.setVisibility(View.VISIBLE);
            if(stage.hasFocus()&&!cancel.hasFocus())cancel.requestFocus();
            extra.setVisibility(View.GONE);
        }
        action.setEnabled(!busy&&release!=null);action.setFocusable(action.isEnabled());action.setAlpha(action.isEnabled()?1:.45f);
        check.setEnabled(!busy);check.setFocusable(!busy);check.setAlpha(busy?.45f:1);
        for(TextView option:new TextView[]{automatic,download,channel}){option.setEnabled(!busy);option.setFocusable(!busy);}
        if(!busy){
            extra.setVisibility(View.VISIBLE);
            if(cancel.hasFocus()){
                View target=focusBeforeJob;
                if(target==null||!target.isEnabled())target=check;
                if(target==check&&release!=null&&!cancelledByViewer&&Updates.error().isEmpty())target=action;
                target.requestFocus();
            }
            cancel.setVisibility(View.GONE);focusBeforeJob=null;cancelledByViewer=false;
        }
    }
    private TextView text(String value,int size,int color){TextView view=new TextView(this);view.setText(value);view.setTextSize(TypedValue.COMPLEX_UNIT_PX,size);view.setTextColor(color);view.setTypeface(Ui.medium);view.setIncludeFontPadding(false);view.setGravity(Gravity.CENTER_VERTICAL);return view;}
    private void put(View view,int x,int y,int width,int height){FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(width,height);p.leftMargin=x;p.topMargin=y;stage.addView(view,p);}
    private GradientDrawable round(int color){GradientDrawable drawable=new GradientDrawable();drawable.setColor(color);drawable.setCornerRadius(VelaTheme.CONTROL_RADIUS);return drawable;}
    private TextView button(String value,int y,Runnable run){TextView view=text(value,detailOnly?23:25,0xFFF7F7FA);view.setId(View.generateViewId());view.setFocusable(true);view.setFocusableInTouchMode(true);view.setDefaultFocusHighlightEnabled(false);view.setSingleLine();view.setEllipsize(android.text.TextUtils.TruncateAt.END);view.setPadding(26,0,26,0);view.setBackground(round(VelaTheme.CARD));put(view,detailOnly?0:936,y,detailOnly?1134:840,detailOnly?72:76);view.setOnFocusChangeListener((v,focused)->{view.setBackground(round(focused?Appearance.accent(this):VelaTheme.CARD));view.setTextColor(focused?VelaTheme.INK:0xFFF7F7FA);});view.setOnClickListener(v->run.run());return view;}
    private void render(){
        ReleaseFeed.Release release=Updates.available(this);int state=Updates.state();boolean busy=state!=Updates.IDLE,ready=Updates.ready(this,release);
        String subtitle=t("Busca automática uma vez por dia, ao abrir o Vela.","Automatic checks once a day when Vela opens.","Comprobación automática una vez al día al abrir Vela.");
        if(state==Updates.CHECKING)title.setText(t("Buscando versões…","Checking releases…","Buscando versiones…"));
        else if(state==Updates.DOWNLOADING)title.setText(t("Baixando · ","Downloading · ","Descargando · ")+Updates.progress()+"%");
        else if(state==Updates.VERIFYING)title.setText(t("Verificando o instalador…","Verifying installer…","Comprobando el instalador…"));
        else if(!Updates.error().isEmpty()){title.setText(t("Não foi possível concluir.","Could not complete.","No se ha podido completar."));subtitle=Updates.error();}
        else if(release!=null){title.setText("Vela "+release.version+(ready?t(" pronta"," ready"," preparada"):t(" disponível"," available"," disponible")));subtitle=String.format(Ui.locale(),"%.1f MB",release.size/1048576f)+" · "+t("Assinatura e integridade verificadas antes de instalar.","Signature and integrity checked before installation.","Firma e integridad comprobadas antes de instalar.");}
        else title.setText(Updates.prefs(this).getLong("checked",0)>0?t("Nenhuma nova versão neste canal.","No new releases in this channel.","No hay nuevas versiones en este canal."):t("Encontre a próxima versão.","Find the next version.","Busca la próxima versión."));
        status.setText(message.isEmpty()?subtitle:message);action.setText(release==null?t("Nenhuma atualização disponível","No update available","No hay actualización disponible"):ready?t("Instalar ","Install ","Instalar ")+release.version:t("Baixar e instalar ","Download and install ","Descargar e instalar ")+release.version);
        if(!busy&&action.hasFocus()&&release==null){check.setEnabled(true);check.setFocusable(true);check.requestFocus();}
        updateControls(busy,release);
        String yes=t("Ativada","On","Activada"),no=t("Desativada","Off","Desactivada");automatic.setText(t("Comprovar automaticamente","Check automatically","Comprobar automáticamente")+"  ·  "+(Updates.automaticEnabled(this)?yes:no));download.setText(t("Baixar automaticamente","Download automatically","Descargar automáticamente")+"  ·  "+(Updates.automaticDownload(this)?yes:no));channel.setText(t("Incluir versões prévias","Include preview releases","Incluir versiones preliminares")+"  ·  "+(Updates.previews(this)?yes:no));
        if(active&&!busy&&!installAfterDownload.isEmpty()){
            boolean matches=ready&&installAfterDownload.equals(Updates.identity(release));installAfterDownload="";
            if(matches&&Updates.error().isEmpty())requestInstall();
        }
        else if(active&&!busy&&Updates.installationRequested(this)&&getPackageManager().canRequestPackageInstalls())Updates.install(owner);
    }
    private void requestInstall(){
        if(!Updates.requestInstallation(this)){message=t("Não foi possível preparar a instalação. Baixe a atualização novamente.","Could not prepare installation. Download the update again.","No se ha podido preparar la instalación. Descarga la actualización de nuevo.");render();return;}
        if(!getPackageManager().canRequestPackageInstalls()){
            waitingPermission=true;message=t("Permita instalar atualizações do Vela e volte a esta tela.","Allow Vela to install updates and return to this screen.","Permite instalar actualizaciones desde Vela y vuelve a esta pantalla.");
            try{startActivityForResult(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+getPackageName())),901);}catch(ActivityNotFoundException|SecurityException missing){waitingPermission=false;Updates.clearInstallationRequest(this);message=t("Abra as permissões de instalação nos ajustes da TV.","Open install permissions in TV settings.","Abre los permisos de instalación en los ajustes de la televisión.");render();}return;
        }
        Updates.install(owner);
    }
    boolean canShowInstaller(){return active;}
    @Override protected void onResume(){
        super.onResume();Updates.cleanupInstalled(this);active=true;Updates.observe(listener);
        if(waitingPermission||Updates.installationRequested(this)){
            waitingPermission=false;
            if(getPackageManager().canRequestPackageInstalls())message="";
            else{Updates.clearInstallationRequest(this);message=t("Permissão não concedida. Você pode tentar instalar novamente.","Permission not granted. You can try installing again.","No se ha concedido el permiso. Puedes volver a intentar la instalación.");}
            action.requestFocus();
        }
        render();Updates.automatic(this);
    }
    @Override protected void onPause(){active=false;Updates.forget(listener);if(isFinishing())Updates.clearInstallationRequest(this);super.onPause();}
    @Override protected void onSaveInstanceState(Bundle state){state.putBoolean("permission",waitingPermission);state.putString("downloadForInstall",installAfterDownload);super.onSaveInstanceState(state);}
    @Override protected void onActivityResult(int request,int result,Intent data){super.onActivityResult(request,result,data);if(request==UpdateInstaller.REQUEST&&result==RESULT_CANCELED)message=t("Instalação cancelada. Você pode tentar novamente.","Installation cancelled. You can try again.","Instalación cancelada. Puedes intentarlo de nuevo.");}
}
