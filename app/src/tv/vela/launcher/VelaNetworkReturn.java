package tv.vela.launcher;

import android.net.ConnectivityManager;
import android.net.Network;
import android.os.Handler;

/** Only installed after a live transport failure with no default network. Main thread only. */
final class VelaNetworkReturn {
    interface Link {
        boolean connected();
        void listen(ConnectivityManager.NetworkCallback callback,Handler main);
        void remove(ConnectivityManager.NetworkCallback callback);
    }
    static Link system(ConnectivityManager manager){
        return new Link(){
            public boolean connected(){return manager.getActiveNetwork()!=null;}
            public void listen(ConnectivityManager.NetworkCallback callback,Handler main){
                manager.registerDefaultNetworkCallback(callback,main);
            }
            public void remove(ConnectivityManager.NetworkCallback callback){
                manager.unregisterNetworkCallback(callback);
            }
        };
    }

    private final Link link;
    private final Handler main;
    private final Runnable resume,expired;
    private boolean listening;
    private final Runnable deadline=()->finish(false);
    private final Runnable check=this::settled;
    private final ConnectivityManager.NetworkCallback callback=new ConnectivityManager.NetworkCallback(){
        @Override public void onAvailable(Network network){
            if(!listening)return;
            main.removeCallbacks(check);
            main.postDelayed(check,700);
        }
    };
    VelaNetworkReturn(Link link,Handler main,Runnable resume,Runnable expired){
        this.link=link;this.main=main;this.resume=resume;this.expired=expired;
    }
    boolean start(){
        try{
            if(listening||link.connected())return false;
            link.listen(callback,main);
            listening=true;
            main.postDelayed(deadline,60_000);
            return true;
        }catch(RuntimeException unavailable){cancel();return false;}
    }
    private void settled(){
        if(!listening)return;
        boolean online;
        try{online=link.connected();}catch(RuntimeException unavailable){online=false;}
        if(online)finish(true);
    }
    private void finish(boolean online){
        if(!listening)return;
        cancel();
        (online?resume:expired).run();
    }
    void cancel(){
        if(!listening)return;
        listening=false;
        main.removeCallbacks(check);
        main.removeCallbacks(deadline);
        try{link.remove(callback);}catch(RuntimeException ignored){}
    }
}
