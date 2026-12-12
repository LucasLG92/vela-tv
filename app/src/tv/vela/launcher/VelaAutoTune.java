package tv.vela.launcher;

import android.content.*;
import android.os.*;
import android.widget.*;
import org.json.*;
import java.io.IOException;
import java.util.*;
import java.util.function.LongSupplier;

/** Explicit one-shot guide choices. Only the visible Activity owns a timer; no resident service. */
final class VelaAutoTune {
    static final int MAX_PLANS=16,MAX_DOCUMENT=24*1024;
    static final long HORIZON=48*60*60,GRACE=90;
    static final String NAMESPACE="vela-auto-tune";
    static final class Plan {
        final String scope,key,channel,title,titleHash;
        final long start,end;
        Plan(String scope,String key,String channel,String title,long start,long end){
            this(scope,key,channel,VelaWorkspace.clean(title,240),longTitleHash(title),start,end);
        }
        private Plan(String scope,String key,String channel,String title,String titleHash,long start,long end){
            this.scope=scope;this.key=key;this.channel=VelaWorkspace.clean(channel,120);
            this.title=title;this.titleHash=titleHash;this.start=start;this.end=end;
        }
        Plan(String scope,String key,VelaShows.Airing p){
            this(scope,key,p.channel,p);
        }
        Plan(String scope,String key,String channel,VelaShows.Airing p){
            this(scope,key,channel,p.title,p.titleHash,p.start,p.end);
        }
        static String longTitleHash(String value){
            String full=VelaWorkspace.clean(value,Integer.MAX_VALUE);
            return full.length()>240?LiveTvData.hash(full):"";
        }
        boolean titled(String value){
            String full=VelaWorkspace.clean(value,Integer.MAX_VALUE);
            return titleHash.isEmpty()?title.equals(full):titleHash.equals(LiveTvData.hash(full));
        }
        boolean sameBroadcast(Plan that){
            return matches(that.scope,that.key,that.start)&&title.equals(that.title)&&titleHash.equals(that.titleHash);
        }
        boolean sameChoice(Plan that){
            return end==that.end&&sameBroadcast(that);
        }
        JSONObject json()throws JSONException{
            JSONObject item=new JSONObject().put("scope",scope).put("key",key).put("channel",channel).put("title",title).put("start",start).put("end",end);
            if(!titleHash.isEmpty())item.put("titleHash",titleHash);
            return item;
        }
        JSONObject activity(String profile)throws JSONException{return new JSONObject().put("profile",profile).put("kind","channel").put("scope",scope).put("key",key).put("title",channel);}
        boolean matches(String source,String id,long at){return scope.equals(source)&&key.equals(id)&&start==at;}
    }
    interface Host {String source();boolean allowed();void tune(Plan plan);}
    private static SharedPreferences prefs(Context c){return VelaWorkspace.prefs(c,NAMESPACE);}
    private static boolean id(String s,int limit){return s!=null&&!s.isEmpty()&&s.length()<=limit&&!s.contains("://")&&!s.matches("(?s).*[\\p{Cntrl}].*");}
    static List<Plan> decode(String text){
        List<Plan> out=new ArrayList<>();if(text==null||text.length()>MAX_DOCUMENT)return out;
        try{JSONArray a=new JSONArray(text);if(a.length()>MAX_PLANS)return out;
            for(int i=0;i<a.length();i++){JSONObject j=a.getJSONObject(i);Plan p=new Plan(j.getString("scope"),j.getString("key"),j.getString("channel"),VelaWorkspace.clean(j.getString("title"),240),j.optString("titleHash",""),j.getLong("start"),j.getLong("end"));
                if(!id(p.scope,160)||!id(p.key,512)||p.channel.isEmpty()||p.title.isEmpty()||p.start<=0||p.end<=p.start||p.end-p.start>HORIZON||p.end>Long.MAX_VALUE/1000||(!p.titleHash.isEmpty()&&!p.titleHash.matches("[a-f0-9]{64}")))throw new JSONException("Invalid automatic switch");
                for(Plan old:out)if(Math.abs(old.start-p.start)<60)throw new JSONException("Conflicting automatic switches");out.add(p);
            }
        }catch(JSONException|ClassCastException invalid){out.clear();}out.sort(Comparator.comparingLong(p->p.start));return out;
    }
    static List<Plan> plans(Context c){try{return decode(prefs(c).getString("plans","[]"));}catch(ClassCastException invalid){return new ArrayList<>();}}
    private static void save(Context c,List<Plan> values)throws IOException{
        JSONArray a=new JSONArray();try{for(Plan p:values)a.put(p.json());}catch(JSONException invalid){throw new IOException(invalid);}
        String text=a.toString();if(text.length()>MAX_DOCUMENT||!prefs(c).edit().putString("plans",text).commit())throw new IOException("Could not save automatic switch");
    }
    static boolean scheduled(Context c,String scope,String key,long start){for(Plan p:plans(c))if(p.matches(scope,key,start))return true;return false;}
    private static Plan choice(Context c,String scope,String key,LiveTvData.Programme showing){
        for(Plan p:plans(c))if(p.matches(scope,key,showing.start)&&p.titled(showing.title))return p;
        return null;
    }
    static boolean scheduled(Context c,String scope,String key,LiveTvData.Programme showing){
        return choice(c,scope,key,showing)!=null;
    }
    static synchronized boolean cancel(Context c,String profile,Plan choice)throws IOException{
        if(!profile.equals(VelaWorkspace.active(c)))return false;
        List<Plan> values=plans(c);
        if(!values.removeIf(p->p.sameChoice(choice)))return false;
        save(c,values);
        return true;
    }
    static synchronized boolean toggle(Context c,Plan next,long now)throws IOException{
        List<Plan> values=plans(c);boolean removed=values.removeIf(next::sameBroadcast);
        // A guide click can run before the timer queued for the same second.
        values.removeIf(p->p.end<=now||p.start<now-GRACE);
        if(!removed){
            if(next.start<=now||next.start>now+HORIZON||decode("["+json(next)+"]").size()!=1)throw new IOException("Programme is no longer upcoming");
            // An explicit choice on a replacement listing supersedes the old choice in this slot.
            values.removeIf(p->p.matches(next.scope,next.key,next.start));
            if(values.size()>=MAX_PLANS)throw new Limit();
            for(Plan p:values)if(Math.abs(p.start-next.start)<60)throw new Conflict();values.add(next);values.sort(Comparator.comparingLong(p->p.start));
        }
        save(c,values);return !removed;
    }
    /** Tie a guide response to the user choices that were present when the read began. */
    static final class GuideRead {
        private final Context context;
        private final String profile,scope;
        private final List<Plan> before;
        GuideRead(Context c,String scope){
            this.context=c;this.profile=VelaWorkspace.active(c);this.scope=scope;
            before=plans(c);before.removeIf(p->!p.scope.equals(scope));
        }
        boolean pending(){return !before.isEmpty();}
        void apply(String activeSource,Map<String,List<LiveTvData.Programme>> rows,List<LiveTvData.Channel> antenna){
            if(!pending()||rows.isEmpty()||!scope.equals(activeSource)||!profile.equals(VelaWorkspace.active(context)))return;
            Map<String,String> keys=antenna==null?Collections.emptyMap():LiteChannelPersonal.keys(antenna);
            synchronized(VelaAutoTune.class){
                List<Plan> values=plans(context);
                long now=System.currentTimeMillis()/1000;
                boolean changed=false;
                for(Map.Entry<String,List<LiveTvData.Programme>> entry:rows.entrySet()){
                    String key=antenna==null?entry.getKey():keys.get(entry.getKey());
                    for(int i=0;i<values.size();i++){
                        Plan plan=values.get(i);
                        if(!plan.scope.equals(scope)||!plan.key.equals(key)||plan.start<=now||before.stream().noneMatch(plan::sameChoice))continue;
                        long start=correctedStart(plan,entry.getValue(),now);
                        if(start==plan.start||values.stream().anyMatch(other->other!=plan&&Math.abs(other.start-start)<60))continue;
                        values.set(i,new Plan(scope,key,plan.channel,plan.title,plan.titleHash,start,plan.end));
                        changed=true;
                    }
                }
                if(changed){
                    values.sort(Comparator.comparingLong(p->p.start));
                    try{save(context,values);}catch(IOException unavailable){/* Keep the previous durable choice. */}
                }
            }
        }
        // A title can repeat. Only move a start when its channel, full title and end agree and
        // the guide has just one matching interval. Missing, partial and conflicting rows leave the plan alone.
        private static long correctedStart(Plan plan,List<LiveTvData.Programme> rows,long now){
            long next=0;
            for(LiveTvData.Programme row:rows){
                if(row==null||!plan.titled(row.title))continue;
                if(row.start==plan.start)return plan.start;
                if(row.end<=plan.start||row.start>=plan.end)continue;
                if(row.end!=plan.end||row.start<=now||row.start>=row.end||row.start>now+HORIZON||row.end-row.start>HORIZON)return plan.start;
                if(next!=0&&next!=row.start)return plan.start;
                next=row.start;
            }
            return next==0?plan.start:next;
        }
    }
    private static String json(Plan p)throws IOException{try{return p.json().toString();}catch(JSONException bad){throw new IOException(bad);}}
    private static final class Conflict extends IOException {}
    private static final class Limit extends IOException {}
    static void action(VelaContentDetails card,Context c,String scope,String key,String channel,LiveTvData.Programme p){
        if(p.start<=System.currentTimeMillis()/1000)return;
        TextView button=card.action("","",()->{});
        card.clockAction(button);
        bind(card,button,new Plan(scope,key,channel,p.title,p.start,p.end),()->"");
    }
    static Plan choice(Context c,Plan target){
        for(Plan p:plans(c))if(target.sameBroadcast(p))return p;
        return null;
    }
    static void bind(VelaContentDetails card,TextView button,Plan plan,java.util.function.Supplier<String> idle){
        Context c=card.getContext();
        String profile=VelaWorkspace.active(c);
        Plan[] shown={null};
        String hint=L10n.text("Keep Vela on screen for automatic switching.");
        Runnable display=()->{
            shown[0]=choice(c,plan);
            boolean on=shown[0]!=null;
            card.updateAction(button,L10n.text(on?"Cancel switch":"Switch when it starts"));
            card.notice(on?L10n.text("Switch scheduled")+"  ·  "+
                    new java.text.SimpleDateFormat("HH:mm",Ui.locale()).format(new Date(plan.start*1000)):idle.get());
            card.hint(hint);
        };
        button.setOnClickListener(v->{
            if(!card.ready.getAsBoolean())return;
            try{
                if(!profile.equals(VelaWorkspace.active(c)))return;
                if(shown[0]!=null){
                    if(!cancel(c,profile,shown[0])){
                        display.run();
                        card.hint(L10n.text("Could not cancel this switch."));
                        return;
                    }
                }
                else if(choice(c,plan)==null)toggle(c,plan,System.currentTimeMillis()/1000);
                display.run();
            }
            catch(Conflict conflict){card.hint(L10n.text("Another channel is scheduled at this time. Cancel it first."));}
            catch(Limit limit){card.hint(L10n.text("You can schedule up to 16 channel switches."));}
            catch(IOException failed){card.hint(L10n.text("Could not schedule this programme. It may have already started."));}
        });
        display.run();
    }
    /** One bounded list and one main-loop callback, only while the owner is resumed. */
    static final class Session implements AutoCloseable {
        private final Context context;private final Host host;private final Handler main=new Handler(Looper.getMainLooper());private final LongSupplier clock;
        private SharedPreferences observed;private String profile="";private long visibleFrom;private boolean running,dispatching;
        private final BroadcastReceiver timeChanged=new BroadcastReceiver(){
            @Override public void onReceive(Context c,Intent i){
                if(running&&Intent.ACTION_TIME_CHANGED.equals(i.getAction()))refresh();
            }
        };
        private final Runnable rearm=this::refresh;
        private final Runnable due=this::deliver;
        private final SharedPreferences.OnSharedPreferenceChangeListener changed=(p,key)->{if(running){main.removeCallbacks(rearm);main.post(rearm);}};
        Session(Context context,Host host){this(context,host,System::currentTimeMillis);}
        Session(Context context,Host host,LongSupplier clock){this.context=context;this.host=host;this.clock=clock;}
        private void refresh(){if(running){if(!profile.equals(VelaWorkspace.active(context))){bind();visibleFrom=now();}arm();}}
        private long now(){return clock.getAsLong()/1000;}
        void resume(){if(running)return;running=true;visibleFrom=now();bind();VelaWorkspace.registry(context).registerOnSharedPreferenceChangeListener(changed);context.registerReceiver(timeChanged,new IntentFilter(Intent.ACTION_TIME_CHANGED));arm();}
        private void bind(){if(observed!=null)observed.unregisterOnSharedPreferenceChangeListener(changed);profile=VelaWorkspace.active(context);observed=prefs(context);observed.registerOnSharedPreferenceChangeListener(changed);}
        private void retry(){
            main.removeCallbacks(rearm);
            main.postDelayed(rearm,5000);
        }
        private void arm(){
            main.removeCallbacks(due);
            if(!running||dispatching)return;
            long now=now();
            visibleFrom=Math.min(visibleFrom,now);
            synchronized(VelaAutoTune.class){
                List<Plan> values=plans(context);
                boolean pruned=values.removeIf(p->p.start<visibleFrom||p.end<=now||p.start<now-GRACE);
                if(pruned)try{save(context,values);}catch(IOException failed){retry();return;}
                if(!values.isEmpty())main.postDelayed(due,Math.max(0,Math.min(60000,values.get(0).start*1000-clock.getAsLong())));
            }
        }
        private Plan takeDue(long now)throws IOException{
            synchronized(VelaAutoTune.class){
                List<Plan> values=plans(context);
                for(Iterator<Plan> it=values.iterator();it.hasNext();){
                    Plan p=it.next();
                    if(p.start<visibleFrom||p.start>now||p.end<=now||now-p.start>GRACE)continue;
                    it.remove();
                    save(context,values);
                    return p;
                }
                return null;
            }
        }
        private void deliver(){
            if(!running||!profile.equals(VelaWorkspace.active(context))){refresh();return;}
            long now=now();
            visibleFrom=Math.min(visibleFrom,now);
            dispatching=true;
            try{
                Plan chosen=takeDue(now);
                if(chosen!=null&&running&&profile.equals(VelaWorkspace.active(context))&&chosen.scope.equals(host.source())&&host.allowed()){
                    PowerManager power=(PowerManager)context.getSystemService(Context.POWER_SERVICE);
                    if(power==null||power.isInteractive())host.tune(chosen);
                }
            }catch(IOException failed){retry();return;}
            finally{dispatching=false;}
            arm();
        }
        void pause(){if(!running)return;running=false;context.unregisterReceiver(timeChanged);main.removeCallbacksAndMessages(null);if(observed!=null){observed.unregisterOnSharedPreferenceChangeListener(changed);observed=null;}VelaWorkspace.registry(context).unregisterOnSharedPreferenceChangeListener(changed);}
        @Override public void close(){pause();}
    }
}
