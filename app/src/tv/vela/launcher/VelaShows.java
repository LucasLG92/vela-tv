package tv.vela.launcher;

import android.app.*;
import android.content.*;
import android.os.Build;
import android.os.Bundle;
import android.service.notification.StatusBarNotification;
import org.json.*;
import java.text.Normalizer;
import java.util.*;
import java.util.regex.Pattern;

/** Bounded recurring titles and cached airings. One inexact alarm, never a resident service. */
final class VelaShows {
    static final int MAX_RULES=32,MAX_AIRINGS=128;
    private static final int MAX_TITLE=240;
    private static final int FIRST_NOTIFICATION=703,NOTIFICATION_SLOTS=4;
    private static final String POSTED="posted-airings",NOTICE_IDS="vela.airings";
    private static final Pattern EPISODE_SUFFIX=Pattern.compile(
            "\\s+(?:[ts]\\s*\\d+\\s*e\\s*\\d+|(?:temporada|episodio|cap[ií]tulo)\\s+\\d+)(?:$|[\\s\\p{P}].*$)",
            Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);
    static final class Airing {
        final String title,channel,eventId,description,image,logo,source,channelKey,titleHash;final long start,end;
        Airing onChannel(String source,String key){
            return new Airing(this,source,key,logo);
        }
        Airing withLogo(String logo){return new Airing(this,source,channelKey,logo);}
        private Airing(Airing p,String source,String key,String logo){
            this.source=source;channelKey=key;this.logo=logo;title=p.title;titleHash=p.titleHash;
            channel=p.channel;eventId=p.eventId;description=p.description;image=p.image;start=p.start;end=p.end;
        }
        Airing(String title,String channel,long start,long end){this(title,channel,start,end,"");}
        Airing(String title,String channel,long start,long end,String id){this(title,channel,start,end,id,"","","");}
        Airing(String title,String channel,long start,long end,String id,String description,String image,String logo){this(title,channel,start,end,id,description,image,logo,"","");}
        Airing(String title,String channel,long start,long end,String id,String description,String image,String logo,String source,String channelKey){this.source=source;this.channelKey=channelKey;this.description=VelaWorkspace.clean(description==null?"":description,1600);this.image=VelaProgrammeArt.url(image);this.logo=VelaProgrammeArt.url(logo);eventId=id==null?"":id;this.title=VelaWorkspace.clean(title,MAX_TITLE);
            // The guide stores a short display title plus an identity for unusually long listings.
            titleHash=title!=null&&title.length()>MAX_TITLE?VelaAutoTune.Plan.longTitleHash(title):"";
            this.channel=VelaWorkspace.clean(channel,120);this.start=start;this.end=end;}
    }
    static SharedPreferences prefs(Context c){return VelaWorkspace.prefs(c,"vela-programmes");}
    private static String seriesTitle(String title){
        String series=EPISODE_SUFFIX.matcher(Normalizer.normalize(title,Normalizer.Form.NFC)).replaceFirst("");
        return VelaWorkspace.clean(series,MAX_TITLE);
    }
    static String identity(String title){return VelaWorkspace.normal(seriesTitle(title));}
    static List<String> rules(Context c){List<String> out=new ArrayList<>();try{JSONArray a=new JSONArray(prefs(c).getString("rules","[]"));for(int i=0;i<Math.min(MAX_RULES,a.length());i++){String s=VelaWorkspace.clean(a.getString(i),MAX_TITLE);if(!s.isEmpty()&&!out.contains(s))out.add(s);}}catch(JSONException invalid){}return out;}
    static boolean follows(Context c,String title){for(String rule:rules(c))if(identity(rule).equals(identity(title)))return true;return false;}
    static void toggle(Context c,String title){
        synchronized(VelaWorkspace.class){
            List<String> values=rules(c);
            String key=identity(title);
            boolean removed=values.removeIf(s->identity(s).equals(key));
            if(!removed&&values.size()<MAX_RULES&&!key.isEmpty())
                values.add(seriesTitle(title));
            prefs(c).edit().putString("rules",new JSONArray(values).toString()).remove("scan").commit();
        }
        schedule(c);
    }
    static boolean enabled(Context c){return prefs(c).getBoolean("notifications",false);}
    static boolean permitted(Context c){NotificationManager m=(NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE);if(m==null||!m.areNotificationsEnabled()||Build.VERSION.SDK_INT>=33&&c.checkSelfPermission("android.permission.POST_NOTIFICATIONS")!=android.content.pm.PackageManager.PERMISSION_GRANTED)return false;NotificationChannel channel=m.getNotificationChannel("vela-programmes");return channel==null||channel.getImportance()!=NotificationManager.IMPORTANCE_NONE;}
    static void invalidate(Context c){cancel(c);prefs(c).edit().remove("airings").remove("scan").remove("shown").remove(POSTED).commit();}
    static void enabled(Context c,boolean enabled){
        synchronized(VelaWorkspace.class){
            prefs(c).edit().putBoolean("notifications",enabled).commit();
            if(!enabled)dismissNotifications(c);
            schedule(c);
        }
    }
    static void dismissNotifications(Context c){
        NotificationManager manager=c.getSystemService(NotificationManager.class);
        if(manager!=null)for(int id=FIRST_NOTIFICATION;id<FIRST_NOTIFICATION+NOTIFICATION_SLOTS;id++)manager.cancel(id);
    }
    private static Set<String> ruleKeys(Context c){Set<String> out=new HashSet<>();for(String title:rules(c))out.add(identity(title));return out;}
    static List<Airing> cached(Context c){Set<String> keys=ruleKeys(c);List<Airing> result=new ArrayList<>();if(keys.isEmpty())return result;try{JSONArray a=new JSONArray(prefs(c).getString("airings","[]"));for(int i=0;i<Math.min(a.length(),MAX_AIRINGS);i++){JSONObject j=a.getJSONObject(i);Airing p=VelaWatchlist.asAiring(j);if(p.end>System.currentTimeMillis()/1000&&keys.contains(identity(p.title)))result.add(p);}}catch(JSONException invalid){}return result;}
    private static List<String> namedSlot(Airing p,String source){
        return Arrays.asList(source,p.channel,Long.toString(p.start),p.title);
    }
    static void remember(Context c,List<Airing> airings){
        synchronized(VelaWorkspace.class){
            List<Airing> merged=cached(c);
            // Older cached rows may have only a name. Prefer fresh tuning references for that slot.
            Set<List<String>> refreshed=new HashSet<>();
            for(Airing p:airings)if(!p.channelKey.isEmpty()){
                refreshed.add(namedSlot(p,p.source));
                refreshed.add(namedSlot(p,""));
            }
            merged.removeIf(p->p.channelKey.isEmpty()&&refreshed.contains(namedSlot(p,p.source)));
            // replace keeps the first entry in each slot. Prefer corrections to its name or end time.
            merged.addAll(0,airings);
            replace(c,merged);
        }
    }
    private static Map<String,Long> posted(Context c){
        SharedPreferences state=prefs(c);
        Map<String,Long> entries=new LinkedHashMap<>();
        String saved=state.getString(POSTED,null);
        if(saved!=null){
            try{
                JSONObject json=new JSONObject(saved);
                for(Iterator<String> keys=json.keys();keys.hasNext();){
                    String id=keys.next();
                    entries.put(id,json.optLong(id));
                }
                return entries;
            }catch(JSONException invalid){/* Rebuild the local delivery history from the old cache. */}
        }
        // Older releases only recorded the latest notified start. Migrate the old list before replacing it.
        long last=state.getLong("shown",0);
        if(last>0)for(Airing p:cached(c))if(p.start<=last)entries.put(VelaWatchlist.airingId(p),p.end);
        return entries;
    }

    private static void matchNewChannelKeys(Context c,Map<String,Long> delivered,List<Airing> current){
        if(delivered.isEmpty())return;
        for(Airing old:cached(c)){
            if(!old.channelKey.isEmpty()||!delivered.containsKey(VelaWatchlist.airingId(old)))continue;
            Airing match=null;
            for(Airing p:current){
                if(p.channelKey.isEmpty()||p.start!=old.start||!p.channel.equals(old.channel)||!p.title.equals(old.title)
                        ||(!old.source.isEmpty()&&!old.source.equals(p.source)))continue;
                // Multiple tuning keys can share a station name. Only migrate an unambiguous match.
                if(match!=null){match=null;break;}
                match=p;
            }
            if(match!=null)delivered.put(VelaWatchlist.airingId(match),match.end);
        }
    }

    private static String history(Map<String,Long> entries,List<Airing> current,long now){
        Map<String,Long> keep=new LinkedHashMap<>();
        if(!entries.isEmpty()){
            for(Airing p:current){
                String id=VelaWatchlist.airingId(p);
                if(entries.containsKey(id))keep.put(id,p.end);
            }
            // A short-lived omission from the guide should not notify an airing twice.
            for(Map.Entry<String,Long> old:entries.entrySet()){
                if(keep.size()>=2*MAX_AIRINGS)break;
                if(old.getValue()>now&&!keep.containsKey(old.getKey()))keep.put(old.getKey(),old.getValue());
            }
        }
        return new JSONObject(keep).toString();
    }

    static void replace(Context c,List<Airing> airings){
        synchronized(VelaWorkspace.class){
            long now=System.currentTimeMillis()/1000;
            Set<String> keys=ruleKeys(c);
            Set<List<String>> seen=new HashSet<>();
            List<Airing> sorted=new ArrayList<>(airings);
            sorted.sort(Comparator.comparingLong(p->p.start));
            JSONArray saved=new JSONArray();
            List<Airing> current=new ArrayList<>();
            try{
                for(Airing p:sorted){
                    if(p.start>=now+48*3600||saved.length()>=MAX_AIRINGS)break;
                    if(p.end<=now||p.end<=p.start||!keys.contains(identity(p.title)))continue;
                    // Legacy entries have only a display name. New guide entries carry a tuning key.
                    String station=p.channelKey.isEmpty()?"name:"+p.channel:"key:"+p.channelKey;
                    if(seen.add(Arrays.asList(p.source,station,Long.toString(p.start),p.title))){
                        saved.put(VelaWatchlist.broadcastFields(p));
                        current.add(p);
                    }
                }
                Map<String,Long> delivered=posted(c);
                matchNewChannelKeys(c,delivered,current);
                String previouslyPosted=history(delivered,current,now);
                prefs(c).edit().putString("airings",saved.toString()).putString(POSTED,previouslyPosted).commit();
                schedule(c);
            }catch(JSONException impossible){throw new IllegalStateException(impossible);}
        }
    }
    private static PendingIntent alarm(Context c){return PendingIntent.getBroadcast(c,701,new Intent(c,VelaReminderReceiver.class).setAction(c.getPackageName()+".PROGRAMME"),PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);}
    static void cancel(Context c){AlarmManager m=(AlarmManager)c.getSystemService(Context.ALARM_SERVICE);if(m!=null)m.cancel(alarm(c));}
    static void schedule(Context c){
        synchronized(VelaWorkspace.class){
            cancel(c);
            if(!enabled(c)||!permitted(c))return;
            long now=System.currentTimeMillis()/1000;
            Set<String> delivered=posted(c).keySet();
            for(Airing p:cached(c))if(p.start>now&&!delivered.contains(VelaWatchlist.airingId(p))){
                AlarmManager manager=c.getSystemService(AlarmManager.class);
                if(manager!=null)manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,
                        Math.max(System.currentTimeMillis()+1000,(p.start-120)*1000),alarm(c));
                return;
            }
        }
    }
    static void deliver(Context c){
        synchronized(VelaWorkspace.class){deliverCurrentProfile(c);}
    }
    private static void deliverCurrentProfile(Context c){
        if(!enabled(c)||!permitted(c))return;
        NotificationManager manager=(NotificationManager)c.getSystemService(Context.NOTIFICATION_SERVICE);
        manager.createNotificationChannel(new NotificationChannel("vela-programmes",VelaWorkspace.t("Programmes","Programas"),NotificationManager.IMPORTANCE_DEFAULT));
        String cls=VelaEdition.lite(c)?"tv.vela.launcher.LiteHomeActivity":"tv.vela.launcher.HomeActivity";
        Intent open=new Intent().setClassName(c.getPackageName(),cls).putExtra("velaTools",3).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK|Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pi=PendingIntent.getActivity(c,702,open,PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE);
        long now=System.currentTimeMillis()/1000;
        Map<String,Long> delivered=posted(c);
        List<Airing> current=cached(c),due=new ArrayList<>();
        Set<String> seen=new HashSet<>(delivered.keySet());
        for(Airing p:current)
            if(p.start<=now+150&&seen.add(VelaWatchlist.airingId(p)))due.add(p);
        if(due.isEmpty()){schedule(c);return;}

        SharedPreferences state=prefs(c);
        int slot=state.getInt("notice-slot",0);
        long latest=state.getLong("shown",0);
        try{
            Set<Integer> occupied=new HashSet<>();
            Set<String> visible=new HashSet<>();
            boolean grouped=false;
            for(StatusBarNotification item:manager.getActiveNotifications()){
                int id=item.getId();
                Notification notice=item.getNotification();
                if(item.getTag()!=null||id<FIRST_NOTIFICATION||id>=FIRST_NOTIFICATION+NOTIFICATION_SLOTS
                        ||!"vela-programmes".equals(notice.getChannelId()))continue;
                occupied.add(id);
                ArrayList<String> ids=notice.extras.getStringArrayList(NOTICE_IDS);
                if(ids!=null)visible.addAll(ids);
                grouped|=notice.number>1;
            }
            if(grouped||occupied.size()+due.size()>NOTIFICATION_SLOTS){
                for(Airing p:due)visible.add(VelaWatchlist.airingId(p));
                List<Airing> combined=new ArrayList<>();
                for(Airing p:current)if(visible.remove(VelaWatchlist.airingId(p)))combined.add(p);
                Notification.InboxStyle list=new Notification.InboxStyle();
                for(int i=0;i<Math.min(7,combined.size());i++){
                    Airing p=combined.get(i);
                    list.addLine(p.title+" · "+p.channel);
                }
                Airing first=combined.get(0);
                int id=FIRST_NOTIFICATION+1;
                Notification summary=new Notification.Builder(c,"vela-programmes").setSmallIcon(R.drawable.icon)
                        .setContentTitle(VelaWorkspace.t("Programmes","Programas")+" · "+combined.size())
                        .setContentText(first.title+" · "+first.channel).setNumber(combined.size()).setStyle(list)
                        .addExtras(notificationIds(combined)).setContentIntent(pi).setAutoCancel(true).build();
                manager.notify(id,summary);
                for(Airing p:due){
                    delivered.put(VelaWatchlist.airingId(p),p.end);
                    latest=Math.max(latest,p.start);
                }
                for(int old:occupied)if(old!=id)manager.cancel(old);
                slot=1;
            }else{
                for(Airing p:due){
                    do{slot=(slot+1)%NOTIFICATION_SLOTS;}while(occupied.contains(FIRST_NOTIFICATION+slot));
                    String timing=p.start>now?VelaWorkspace.t("Starting soon","Empieza pronto"):VelaWorkspace.t("On now","En emisión");
                    Notification notification=new Notification.Builder(c,"vela-programmes").setSmallIcon(R.drawable.icon)
                            .setContentTitle(p.title).setContentText(p.channel+" · "+timing)
                            .addExtras(notificationIds(Collections.singletonList(p))).setContentIntent(pi).setAutoCancel(true).build();
                    manager.notify(FIRST_NOTIFICATION+slot,notification);
                    occupied.add(FIRST_NOTIFICATION+slot);
                    delivered.put(VelaWatchlist.airingId(p),p.end);
                    latest=Math.max(latest,p.start);
                }
            }
        }catch(SecurityException permissionChanged){/* Keep unposted reminders pending. */}
        state.edit().putString(POSTED,history(delivered,current,now)).putLong("shown",latest).putInt("notice-slot",slot).commit();
        schedule(c);
    }

    private static Bundle notificationIds(List<Airing> airings){
        ArrayList<String> ids=new ArrayList<>();
        for(Airing p:airings)ids.add(VelaWatchlist.airingId(p));
        Bundle extras=new Bundle();
        extras.putStringArrayList(NOTICE_IDS,ids);
        return extras;
    }
}
