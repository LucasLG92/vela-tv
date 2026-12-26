package tv.vela.launcher;

/** One foreground tune. Counts starts, retries transient faults once and never probes another stream in parallel. */
final class VelaPlaybackRecovery {
    enum Failure {NETWORK,STALLED,DECODER,ACCESS,MISSING,START_TIMEOUT,ENDED,UNKNOWN}
    enum Action {RETRY,OTHER_ENGINE,NEXT_SIGNAL,STOP}
    static final int MAX_STARTS=10;
    static final long MAX_RECOVERY_MS=90_000;
    private String signal="";private int engines,retries,starts;private boolean accessDenied;private long began=-1;
    boolean start(String key,int engine){return start(key,engine,0);}
    boolean start(String key,int engine,long now){if(began<0)began=now;if(starts>=MAX_STARTS||now-began>=MAX_RECOVERY_MS)return false;starts++;if(!signal.equals(key)){signal=key;engines=0;retries=0;}engines|=1<<engine;return true;}
    Action failed(Failure reason,int engine,boolean automatic){
        return failed(reason,engine,automatic,false);
    }
    Action failed(Failure reason,int engine,boolean automatic,boolean alternative){
        if(starts>=MAX_STARTS)return Action.STOP;
        if(reason==Failure.ACCESS){accessDenied=true;return Action.NEXT_SIGNAL;}
        if(reason==Failure.MISSING||reason==Failure.START_TIMEOUT||reason==Failure.ENDED)return Action.NEXT_SIGNAL;
        if(reason==Failure.NETWORK||reason==Failure.STALLED){
            // Media3 already retries a transient HTTP error. Do not spend a second
            // startup or freeze timeout on the same address if another one is ready.
            if(alternative&&(reason==Failure.STALLED||engine==VelaPlaybackPolicy.MEDIA3))return Action.NEXT_SIGNAL;
            return retries++==0?Action.RETRY:Action.NEXT_SIGNAL;
        }
        int other=engine==VelaPlaybackPolicy.MEDIA3?VelaPlaybackPolicy.SYSTEM:VelaPlaybackPolicy.MEDIA3;
        if(automatic&&(engines&(1<<other))==0)return Action.OTHER_ENGINE;
        return Action.NEXT_SIGNAL;
    }
    boolean sameVariantOnly(){return accessDenied;}
    private long stableSince=-1,lastCheck,position;
    void playing(long now,long token){
        accessDenied=false;
        stableSince=lastCheck=now;
        position=token;
    }
    void progress(int engine,long now,long token,boolean paused){
        if(stableSince<0)return;
        // A user pause is not a network incident. A short clip must not renew its own retries.
        if(paused&&began>=0)began+=Math.max(0,now-lastCheck);
        if(paused||position==Long.MIN_VALUE||token<=position)stableSince=now;
        else if(now-stableSince>=60_000){stable(engine);stableSince=-1;}
        position=token;
        lastCheck=now;
    }
    void stable(int engine){accessDenied=false;starts=0;retries=0;engines=1<<engine;began=-1;}
    int starts(){return starts;}
}
