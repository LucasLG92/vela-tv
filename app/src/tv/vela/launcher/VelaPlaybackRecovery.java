package tv.vela.launcher;

/** One foreground tune. Counts starts, retries transient faults once and never probes another stream in parallel. */
final class VelaPlaybackRecovery {
    enum Failure {NETWORK,STALLED,DECODER,ACCESS,BUSY,MISSING,START_TIMEOUT,ENDED,UNKNOWN}
    enum Action {RETRY,OTHER_ENGINE,NEXT_SIGNAL,STOP}
    static final int MAX_STARTS=10;
    static final long MAX_RECOVERY_MS=90_000;
    private static final long HEALTHY_PLAYBACK_MS=60_000;
    private String signal="";private int engines,retries,starts;private boolean accessDenied;private long began=-1;
    boolean start(String key,int engine){return start(key,engine,0);}
    boolean start(String key,int engine,long now){if(began<0)began=now;if(starts>=MAX_STARTS||now-began>=MAX_RECOVERY_MS)return false;starts++;if(!signal.equals(key)){signal=key;engines=0;retries=0;}engines|=1<<engine;return true;}
    Action failed(Failure reason,int engine,boolean automatic){
        return failed(reason,engine,automatic,false);
    }
    Action failed(Failure reason,int engine,boolean automatic,boolean alternative){
        if(starts>=MAX_STARTS||reason==Failure.BUSY)return Action.STOP;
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
    private boolean waitedForLink;
    boolean canWaitForLink(Failure failure){
        return !waitedForLink&&starts<MAX_STARTS&&(failure==Failure.NETWORK||failure==Failure.STALLED||failure==Failure.START_TIMEOUT);
    }
    void linkReturned(long offlineMs){
        waitedForLink=true;
        if(began>=0)began+=Math.max(0,Math.min(60_000,offlineMs));
    }
    boolean sameVariantOnly(){return accessDenied;}
    private long advancingMs=-1,lastCheck,position;
    void playing(long now,long token){
        accessDenied=false;
        advancingMs=0;
        lastCheck=now;
        position=token;
    }
    boolean progress(int engine,long now,long token,boolean paused){
        if(advancingMs<0)return false;
        long elapsed=Math.max(0,now-lastCheck);
        if(paused&&began>=0)began+=elapsed;
        // A brief hold must not erase a minute's worth of progress. Never pool
        // samples across a rewind, unknown position or separate tune.
        if(position==Long.MIN_VALUE||token<position)advancingMs=0;
        else if(!paused&&token>position){
            advancingMs+=elapsed;
            if(advancingMs>=HEALTHY_PLAYBACK_MS){
                stable(engine);
                advancingMs=-1;
                return true;
            }
        }
        position=token;
        lastCheck=now;
        return false;
    }
    void stable(int engine){waitedForLink=false;accessDenied=false;starts=0;retries=0;engines=1<<engine;began=-1;}
    int starts(){return starts;}

    /** One seek to the live edge per incident, renewed by a minute of observed playback. */
    static final class LiveWindow {
        private long advancingMs=-1,lastCheck,last;
        boolean claim(){
            if(advancingMs>=0)return false;
            advancingMs=0;
            lastCheck=-1;
            last=Long.MIN_VALUE;
            return true;
        }
        void sample(long now,long position,boolean playing){
            if(advancingMs<0)return;
            // Keep earned time across short holds. After a pause the first
            // playing sample only establishes a baseline for the next one.
            if(position==Long.MIN_VALUE||position<last)advancingMs=0;
            else if(playing&&lastCheck>=0&&position>last){
                advancingMs+=Math.max(0,now-lastCheck);
                if(advancingMs>=HEALTHY_PLAYBACK_MS)advancingMs=-1;
            }
            lastCheck=playing&&position!=Long.MIN_VALUE?now:-1;
            last=position;
        }
    }
}
