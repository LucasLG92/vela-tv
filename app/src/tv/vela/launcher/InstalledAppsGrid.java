package tv.vela.launcher;

import android.content.Context;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.*;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;
import android.util.TypedValue;
import android.view.*;
import android.widget.*;
import java.util.*;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.function.Consumer;

/** A single recycled icon library. Only visible apps request local artwork. */
final class InstalledAppsGrid extends GridView {
    static final int COLUMNS=VelaAppActions.GridCursor.COLUMNS;
    private static final int PAGE_ROWS=3;
    private final VelaAppActions.GridCursor cursor=new VelaAppActions.GridCursor();
    private final int iconSize,cacheBytes;
    private final Handler main=new Handler(Looper.getMainLooper());
    private final ThreadPoolExecutor worker=Visuals.worker(1);
    private final LruCache<String,Bitmap> icons;
    private final Set<String> favorites;
    private final Map<String,IconJob> pending=new HashMap<>();
    private boolean refreshPosted;
    private int packageRevision;
    private final List<SidebarApps.Choice> choices=new ArrayList<>();
    private final View close,emptyAction,hint;
    private final AppsAdapter adapter=new AppsAdapter();
    private volatile boolean released;
    private int initialPosition,toolbarReturn=-1;
    private List<SidebarApps.Choice> catalogue;
    private final List<String> order;
    private final TextView status,count,range;
    private int shownFirst=-1,shownLast=-1,shownTotal=-1;
    private final Set<String> changedPackages=new HashSet<>();
    private final Runnable refreshPackages=new Runnable(){
        public void run(){
            if(released)return;
            if(worker.getQueue().remainingCapacity()==0){main.postDelayed(this,100);return;}
            Set<String> changed=new HashSet<>(changedPackages);
            changedPackages.clear();
            load(changed);
        }
    };

    InstalledAppsGrid(Context context,List<String> featured,View close,View emptyAction,TextView status,TextView count,View hint,TextView range,Consumer<SidebarApps.Choice> open){
        super(context);
        this.close=close;
        this.emptyAction=emptyAction;
        this.hint=hint;
        this.range=range;
        favorites=new HashSet<>(featured);
        // A focused 166-unit tile occupies at most 114 physical pixels on a 720p TV.
        int width=getResources().getDisplayMetrics().widthPixels;
        boolean small=Visuals.light(context)||(width>0&&width<=1280);
        iconSize=small?128:176;
        cacheBytes=small?512*1024:1024*1024;
        icons=new LruCache<String,Bitmap>(cacheBytes){@Override protected int sizeOf(String key,Bitmap bitmap){return bitmap.getAllocationByteCount();}};
        setId(View.generateViewId());setFocusable(true);setFocusableInTouchMode(true);setDefaultFocusHighlightEnabled(false);
        setNumColumns(COLUMNS);setColumnWidth(264);setHorizontalSpacing(26);setVerticalSpacing(18);setStretchMode(NO_STRETCH);
        setPadding(12,16,12,16);setClipToPadding(false);setClipChildren(false);setGravity(Gravity.LEFT);
        setSelector(new ColorDrawable(Color.TRANSPARENT));setCacheColorHint(Color.TRANSPARENT);setVerticalScrollBarEnabled(false);
        setAdapter(adapter);setEmptyView(status);
        setOnItemClickListener((parent,view,position,id)->{if(!released&&position>=0&&position<choices.size())open.accept(choices.get(position));});
        setOnItemSelectedListener(new OnItemSelectedListener(){
            public void onItemSelected(AdapterView<?> parent,View view,int position,long id){highlight();}
            public void onNothingSelected(AdapterView<?> parent){highlight();}
        });
        setOnFocusChangeListener((view,focus)->highlight());
        setOnScrollListener(new OnScrollListener(){
            public void onScrollStateChanged(AbsListView view,int state){}
            public void onScroll(AbsListView view,int first,int visible,int total){
                highlight();
                showRange(first,visible,total);
            }
        });
        this.status=status;
        this.count=count;
        order=new ArrayList<>(featured);
        load(Collections.emptySet());
    }

    void packagesChanged(String pkg){
        changedPackages.add(pkg);
        main.removeCallbacks(refreshPackages);
        main.postDelayed(refreshPackages,100);
    }

    private void load(Set<String> changed){
        Context context=getContext();
        worker.execute(()->{
            if(released)return;List<SidebarApps.Choice> found=new ArrayList<>();
            List<String> currentOrder=changed.isEmpty()?order:Arrays.asList(SidebarApps.slots(context));
            try{
                List<SidebarApps.Choice> all=SidebarApps.choices(context);Map<String,SidebarApps.Choice> remaining=new LinkedHashMap<>();
                for(SidebarApps.Choice choice:all)remaining.put(choice.pkg,choice);
                for(String pkg:currentOrder){SidebarApps.Choice choice=remaining.remove(pkg);if(choice!=null)found.add(choice);}
                found.addAll(remaining.values());List<String> custom=VelaLayout.apps(context);if(!custom.isEmpty())found.sort(Comparator.comparingInt(choice->{int at=custom.indexOf(choice.pkg);return at<0?10000:at;}));
            }catch(RuntimeException ignored){}
            main.post(()->{
                if(released)return;
                if(!changed.isEmpty())packageRevision++;
                for(String pkg:changed){
                    icons.remove(pkg);
                    IconJob old=pending.remove(pkg);
                    if(old!=null)worker.remove(old);
                }
                favorites.clear();favorites.addAll(currentOrder);
                catalogue=found;
                applyVisibility(changed.isEmpty());
            });
        });
    }

    Map<String,String> appNames(){
        if(catalogue==null)return null;
        Map<String,String> names=new LinkedHashMap<>();
        for(SidebarApps.Choice app:catalogue)names.put(app.pkg,app.label);
        return names;
    }

    void applyVisibility(boolean initial){
        if(catalogue==null||released)return;
        cursor.clear();
        toolbarReturn=-1;
        int position=getSelectedItemPosition();
        String selected=position>=0&&position<choices.size()?choices.get(position).pkg:null;
        // Only transfer the loading message's focus if the viewer is still waiting there.
        boolean focus=hasFocus()||(initial&&status.hasFocus());
        status.setFocusable(false);
        Set<String> hidden=VelaLayout.hiddenApps(getContext());
        choices.clear();
        for(SidebarApps.Choice app:catalogue)if(!hidden.contains(app.pkg))choices.add(app);
        adapter.notifyDataSetChanged();
        count.setText(VelaAppActions.countLabel(choices.size()));
        status.setText(L10n.text(catalogue.isEmpty()?"No apps available.":"Choose Visible apps to show apps here."));
        hint.setVisibility(choices.isEmpty()?View.GONE:View.VISIBLE);
        if(choices.isEmpty()){showRange(0,0,0);if(focus)emptyAction.requestFocus();return;}
        int target=initial||position<0?initialPosition:position;
        if(selected!=null)for(int i=0;i<choices.size();i++)if(choices.get(i).pkg.equals(selected)){target=i;break;}
        setSelection(Math.min(target,choices.size()-1));
        if(focus)requestFocus();
    }

    void initialSelection(int position){initialPosition=Math.max(0,position);if(!choices.isEmpty())setSelection(Math.min(initialPosition,choices.size()-1));}

    boolean returnFromToolbar(){
        int previous=toolbarReturn>=0?toolbarReturn:getSelectedItemPosition();
        if(!requestFocus())return false;
        toolbarReturn=-1;
        if(previous>=0&&previous<getCount()&&previous!=getSelectedItemPosition())setSelection(previous);
        return true;
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event){
        int key=event.getKeyCode(),position=getSelectedItemPosition();
        if(position<0)return super.dispatchKeyEvent(event);
        int page=cursor.pageDirection(key);
        if(page!=0){
            if(event.getAction()==KeyEvent.ACTION_DOWN&&event.getRepeatCount()==0){
                int target=cursor.move(position,getCount(),PAGE_ROWS,page);
                if(target!=position)setSelection(target);
            }
            return true;
        }
        if(event.getAction()==KeyEvent.ACTION_DOWN){
            if(key==KeyEvent.KEYCODE_DPAD_LEFT&&position%COLUMNS==0)return true;
            if(key==KeyEvent.KEYCODE_DPAD_RIGHT&&(position%COLUMNS==COLUMNS-1||position==getCount()-1))return true;
            if(key==KeyEvent.KEYCODE_DPAD_LEFT||key==KeyEvent.KEYCODE_DPAD_RIGHT)cursor.clear();
            if(key==KeyEvent.KEYCODE_DPAD_UP&&position<COLUMNS){
                toolbarReturn=position;
                close.requestFocus();
                return true;
            }
            if(key==KeyEvent.KEYCODE_DPAD_UP||key==KeyEvent.KEYCODE_DPAD_DOWN){
                int direction=key==KeyEvent.KEYCODE_DPAD_UP?-1:1;
                int target=cursor.move(position,getCount(),1,direction);
                if(target==position)return true;
                // Keep GridView's native scroll whenever the destination is directly above/below.
                if(target!=position+direction*COLUMNS){setSelection(target);return true;}
            }
        }
        return super.dispatchKeyEvent(event);
    }

    private void highlight(){
        int selected=getSelectedItemPosition();
        for(int i=0;i<getChildCount();i++)((Tile)getChildAt(i)).selected(hasFocus()&&getFirstVisiblePosition()+i==selected);
    }

    private void showRange(int first,int visible,int total){
        int last=Math.min(first+visible,total);
        if(first==shownFirst&&last==shownLast&&total==shownTotal)return;
        shownFirst=first;shownLast=last;shownTotal=total;
        if(visible==0||visible>=total){range.setVisibility(GONE);return;}
        range.setText("CH +/−     ·     "+(first+1)+"–"+last+" / "+total);
        range.setVisibility(VISIBLE);
    }

    private void icon(Tile tile,SidebarApps.Choice choice){
        boolean favorite=favorites.contains(choice.pkg);
        boolean drawn=choice.pkg.equals(tile.pkg)&&tile.revision==packageRevision&&tile.image.getDrawable()!=null;
        tile.pkg=choice.pkg;
        tile.revision=packageRevision;
        tile.label.setText(favorite?"★  "+choice.label:choice.label);
        tile.setContentDescription(favorite?choice.label+", "+L10n.text("Favorite"):choice.label);
        tile.initial.setText(choice.label.isEmpty()?"?":choice.label.substring(0,choice.label.offsetByCodePoints(0,1)).toUpperCase(Ui.locale()));
        // GridView also rebinds visible rows on layout. The tile still owns
        // its icon even if it has already fallen out of the small LRU.
        if(drawn)return;
        Bitmap cached=icons.get(choice.pkg);
        // setImageBitmap(null) can leave a non-null BitmapDrawable on a recycled tile.
        if(cached==null)tile.image.setImageDrawable(null);
        else tile.image.setImageBitmap(cached);
        tile.initial.setVisibility(cached==null?VISIBLE:GONE);
        if(cached==null&&!released&&!refreshPosted){
            refreshPosted=true;
            main.post(this::loadVisibleIcons);
        }
    }

    // Work from the final viewport, not from GridView measurement or intermediate
    // positions during a fast scroll. All changes to pending happen on the UI thread.
    private void loadVisibleIcons(){
        refreshPosted=false;
        if(released)return;
        for(Iterator<IconJob> it=pending.values().iterator();it.hasNext();){
            IconJob job=it.next();
            if(visibleTile(job.pkg)==null){
                it.remove();
                worker.remove(job);
            }
        }
        for(int i=0;i<getChildCount();i++){
            Tile tile=(Tile)getChildAt(i);
            if(tile.image.getDrawable()!=null||pending.containsKey(tile.pkg))continue;
            IconJob job=new IconJob(tile.pkg);
            pending.put(tile.pkg,job);
            try{worker.execute(job);}
            catch(RejectedExecutionException full){
                pending.remove(tile.pkg);
                if(!released){
                    refreshPosted=true;
                    main.postDelayed(this::loadVisibleIcons,64);
                }
                return;
            }
        }
    }

    private Tile visibleTile(String pkg){
        for(int i=0;i<getChildCount();i++){
            Tile tile=(Tile)getChildAt(i);
            if(pkg.equals(tile.pkg))return tile;
        }
        return null;
    }

    private final class IconJob implements Runnable {
        final String pkg;
        IconJob(String pkg){this.pkg=pkg;}
        @Override public void run(){
            if(released)return;
            Bitmap bitmap=loadIcon(pkg);
            main.post(()->{
                if(!pending.remove(pkg,this)||released){
                    if(bitmap!=null)bitmap.recycle();
                    return;
                }
                if(bitmap==null)return;
                Tile tile=visibleTile(pkg);
                if(tile==null){bitmap.recycle();return;}
                icons.put(pkg,bitmap);
                tile.image.setImageBitmap(bitmap);
                tile.initial.setVisibility(GONE);
            });
        }
    }

    private Bitmap loadIcon(String pkg){
        try{
            Drawable original=null;String provider=pkg.equals("com.plexapp.android")?"plex":pkg.equals(SidebarApps.YOUTUBE)?"youtube":pkg.equals("com.amazon.amazonvideo.livingroom")?"prime":null;
            if(provider!=null)try(java.io.InputStream in=getContext().getAssets().open("brands/icon-"+provider+".png")){
                BitmapFactory.Options options=new BitmapFactory.Options();options.inSampleSize=iconSize==128?4:2;
                Bitmap source=BitmapFactory.decodeStream(in,null,options);if(source!=null)original=new BitmapDrawable(getResources(),source);
            }catch(java.io.IOException ignored){}
            if(original==null)original=getContext().getPackageManager().getApplicationIcon(pkg);
            return VelaAppActions.renderIcon(original,iconSize);
        }catch(PackageManager.NameNotFoundException|RuntimeException ignored){return null;}
    }

    void trim(){icons.evictAll();}
    void release(){
        if(released)return;released=true;worker.shutdownNow();main.removeCallbacksAndMessages(null);pending.clear();
        for(int i=0;i<getChildCount();i++)((Tile)getChildAt(i)).image.setImageDrawable(null);
        setAdapter(null);icons.evictAll();choices.clear();
    }

    private final class AppsAdapter extends BaseAdapter {
        public int getCount(){return choices.size();}
        public SidebarApps.Choice getItem(int position){return choices.get(position);}
        public long getItemId(int position){return position;}
        public View getView(int position,View reused,ViewGroup parent){
            Tile tile=reused instanceof Tile?(Tile)reused:new Tile();icon(tile,choices.get(position));
            tile.selected(hasFocus()&&position==getSelectedItemPosition());return tile;
        }
    }

    private final class Tile extends FrameLayout {
        final ImageView image;
        final TextView label,initial;
        final FrameLayout artwork;
        String pkg;
        int revision;
        boolean styled,focused;
        private final ColorDrawable shade=new ColorDrawable(0x2408090B);
        Tile(){
            super(InstalledAppsGrid.this.getContext());setLayoutParams(new AbsListView.LayoutParams(264,226));
            setFocusable(false);setDefaultFocusHighlightEnabled(false);setClipChildren(false);
            artwork=new FrameLayout(getContext());artwork.setBackground(shape(VelaTheme.CARD,39));artwork.setClipToOutline(true);
            LayoutParams art=new LayoutParams(166,166,Gravity.TOP|Gravity.CENTER_HORIZONTAL);art.topMargin=10;addView(artwork,art);
            image=new ImageView(getContext());image.setScaleType(ImageView.ScaleType.FIT_CENTER);image.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);artwork.addView(image,new LayoutParams(-1,-1));
            initial=caption(56,Ui.displaySemibold);initial.setTextColor(0xFFB9BDCA);artwork.addView(initial,new LayoutParams(-1,-1));
            label=caption(23,Ui.medium);
            VelaAppActions.formatCaption(label);
            LayoutParams name=new LayoutParams(-2,38,Gravity.TOP|Gravity.CENTER_HORIZONTAL);name.topMargin=188;addView(label,name);
        }
        private TextView caption(int size,android.graphics.Typeface font){TextView text=new TextView(getContext());text.setTextSize(TypedValue.COMPLEX_UNIT_PX,size);text.setTypeface(font);text.setGravity(Gravity.CENTER);text.setIncludeFontPadding(false);text.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);return text;}
        void selected(boolean value){
            if(styled&&focused==value)return;styled=true;focused=value;
            VelaAppActions.focusApp(artwork,label,focused,
                    !focused&&VelaReading.prefs(getContext()).getBoolean("contrast",false)?null:shade);
        }
    }
    private static GradientDrawable shape(int color,int radius){GradientDrawable shape=new GradientDrawable();shape.setColor(color);shape.setCornerRadius(radius);return shape;}
}
