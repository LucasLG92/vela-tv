package tv.vela.launcher;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.net.Uri;
import android.os.Environment;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;
import android.provider.DocumentsContract;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/** Removable media belongs to Android storage, independently of TV input and HDMI state. */
final class VelaDrives extends TextView {
    static final int PICK_FILE=8340;
    private static final String PROVIDER="com.android.externalstorage.documents";
    private final Activity owner;
    private boolean listening;
    private AlertDialog chooser;
    private List<StorageVolume> dialogDrives;
    private final BroadcastReceiver changes=new BroadcastReceiver(){
        @Override public void onReceive(Context context,Intent intent){refresh();}
    };

    VelaDrives(Activity owner){
        super(owner);this.owner=owner;
        setGravity(Gravity.CENTER_VERTICAL);setPadding(24,0,24,0);
        setSingleLine();setEllipsize(TextUtils.TruncateAt.END);
        setTypeface(Ui.medium);VelaReading.textSize(this,22);
        setFocusable(true);setFocusableInTouchMode(true);setDefaultFocusHighlightEnabled(false);
        setOnFocusChangeListener((v,focused)->style(focused));style(false);
        setVisibility(GONE);setOnClickListener(v->choose());
    }

    private void style(boolean focused){
        int accent=VelaReading.accent(owner);
        setTextColor(focused?VelaTheme.INK:VelaTheme.WHITE);
        setBackground(VelaTheme.shape(focused?accent:VelaTheme.CARD,VelaTheme.CONTROL_RADIUS));
    }

    @Override protected void onAttachedToWindow(){super.onAttachedToWindow();observe(getWindowVisibility()==VISIBLE);}
    @Override protected void onWindowVisibilityChanged(int visibility){
        super.onWindowVisibilityChanged(visibility);
        if(owner!=null&&isAttachedToWindow())observe(visibility==VISIBLE);
    }
    @Override protected void onDetachedFromWindow(){observe(false);super.onDetachedFromWindow();}

    private void observe(boolean visible){
        if(visible==listening)return;
        if(visible){
            IntentFilter filter=new IntentFilter();
            for(String action:new String[]{Intent.ACTION_MEDIA_MOUNTED,Intent.ACTION_MEDIA_UNMOUNTED,Intent.ACTION_MEDIA_EJECT,Intent.ACTION_MEDIA_REMOVED,Intent.ACTION_MEDIA_BAD_REMOVAL})
                filter.addAction(action);
            filter.addDataScheme("file");
            owner.registerReceiver(changes,filter);
            listening=true;refresh();
        }else{
            owner.unregisterReceiver(changes);listening=false;
            dismissChooser();
        }
    }

    private List<StorageVolume> mounted(){
        List<StorageVolume> drives=new ArrayList<>();
        StorageManager manager=owner.getSystemService(StorageManager.class);
        if(manager!=null)for(StorageVolume volume:manager.getStorageVolumes()){
            String state=volume.getState();
            if(volume.isRemovable()&&!volume.isEmulated()&&(Environment.MEDIA_MOUNTED.equals(state)||Environment.MEDIA_MOUNTED_READ_ONLY.equals(state)))drives.add(volume);
        }
        return drives;
    }

    private void dismissChooser(){
        if(chooser!=null)chooser.dismiss();
        chooser=null;dialogDrives=null;
    }

    private void refresh(){
        List<StorageVolume> drives=mounted();
        if(chooser!=null&&!drives.equals(dialogDrives))dismissChooser();
        if(drives.isEmpty()){
            if(isFocused()){
                View next=focusSearch(FOCUS_UP);
                if(next!=null&&next!=this)next.requestFocus();
            }
            setVisibility(GONE);
        }else{
            String suffix=drives.size()==1?drives.get(0).getDescription(owner):Integer.toString(drives.size());
            setText(L10n.text("Removable storage")+"  ·  "+suffix);
            setVisibility(VISIBLE);
        }
    }

    private void choose(){
        List<StorageVolume> drives=mounted();
        if(drives.isEmpty()){refresh();message("Drive disconnected.");return;}
        if(drives.size()==1){open(drives.get(0));return;}
        String[] names=new String[drives.size()];
        for(int i=0;i<names.length;i++)names[i]=drives.get(i).getDescription(owner);
        String[] rows=names.clone();
        for(int i=0;i<rows.length;i++)for(int j=0;j<names.length;j++){
            if(i!=j&&names[i].equals(names[j])){
                String id=drives.get(i).getUuid();
                rows[i]=names[i]+" · "+(id!=null?id:Integer.toString(i+1));break;
            }
        }
        dialogDrives=drives;
        chooser=new AlertDialog.Builder(owner).setTitle(L10n.text("Removable storage"))
                .setItems(rows,(dialog,which)->open(drives.get(which)))
                .setNegativeButton(L10n.text("Close"),null).show();
    }

    private void open(StorageVolume selected){
        StorageVolume drive=null;
        for(StorageVolume current:mounted()){
            if(current.equals(selected)&&Objects.equals(current.getUuid(),selected.getUuid())){drive=current;break;}
        }
        if(drive==null){refresh();message("Drive disconnected.");return;}
        String id=drive.isPrimary()?"primary":drive.getUuid();
        Uri root=TextUtils.isEmpty(id)?null:DocumentsContract.buildRootUri(PROVIDER,id);
        if(root!=null){
            Intent browse=new Intent(Intent.ACTION_VIEW).addCategory(Intent.CATEGORY_DEFAULT)
                    .setDataAndType(root,DocumentsContract.Root.MIME_TYPE_ITEM);
            if(start(browse,false))return;
        }
        // Some TV builds expose a document picker but no root browser. Open the user's chosen file.
        Intent pick=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
        if(root!=null)pick.putExtra(DocumentsContract.EXTRA_INITIAL_URI,root);
        if(start(pick,true))return;
        Intent files=Intent.makeMainSelectorActivity(Intent.ACTION_MAIN,Intent.CATEGORY_APP_FILES);
        if(start(files,false))return;
        dialogDrives=mounted();
        chooser=new AlertDialog.Builder(owner).setTitle(drive.getDescription(owner))
                .setMessage(L10n.text("This TV needs a compatible file manager to browse this drive."))
                .setPositiveButton(L10n.text("Close"),null).show();
    }

    private boolean start(Intent intent,boolean pick){
        PackageManager pm=owner.getPackageManager();
        int flags=intent.getSelector()==null?PackageManager.MATCH_DEFAULT_ONLY:0;
        List<ResolveInfo> matches=new ArrayList<>(pm.queryIntentActivities(intent,flags));
        ResolveInfo preferred=pm.resolveActivity(intent,flags);
        if(preferred!=null&&preferred.activityInfo!=null){
            for(int i=1;i<matches.size();i++){
                ResolveInfo item=matches.get(i);
                if(item.activityInfo!=null&&item.activityInfo.packageName.equals(preferred.activityInfo.packageName)
                        &&item.activityInfo.name.equals(preferred.activityInfo.name)){
                    matches.add(0,matches.remove(i));break;
                }
            }
        }
        // Android TV framework stubs advertise file actions without implementing a file browser.
        for(ResolveInfo match:matches){
            if(match.activityInfo==null||!match.activityInfo.exported||match.activityInfo.packageName.equals("com.google.android.tv.frameworkpackagestubs")||match.activityInfo.packageName.equals("com.android.tv.frameworkpackagestubs"))continue;
            Intent target=intent.getSelector()==null?new Intent(intent):new Intent(intent.getSelector());
            target.setClassName(match.activityInfo.packageName,match.activityInfo.name);
            try{
                if(pick)owner.startActivityForResult(target,PICK_FILE);else owner.startActivity(target);
                return true;
            }catch(ActivityNotFoundException|SecurityException unavailable){/* Try another installed handler. */}
        }
        return false;
    }

    static void fileResult(Activity owner,int result,Intent data){
        if(result!=Activity.RESULT_OK||data==null||
                (data.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION)==0)return;
        Uri uri=data.getData();
        if(uri==null||!"content".equals(uri.getScheme())||uri.getHost()==null||
                uri.getHost().startsWith(owner.getPackageName()+"."))return;
        try{
            String type=owner.getContentResolver().getType(uri);
            if(type==null)type=data.getType();
            Intent view=new Intent(Intent.ACTION_VIEW).setDataAndType(uri,type==null?"application/octet-stream":type)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            owner.startActivity(view);
        }catch(ActivityNotFoundException|SecurityException|IllegalArgumentException unavailable){
            Toast.makeText(owner,L10n.text("No app could open this file."),Toast.LENGTH_LONG).show();
        }
    }

    private void message(String key){Toast.makeText(owner,L10n.text(key),Toast.LENGTH_SHORT).show();}
}
