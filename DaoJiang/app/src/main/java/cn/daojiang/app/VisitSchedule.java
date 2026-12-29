package cn.daojiang.app;

/** All transitions run on the service's main thread. Deadlines use elapsed realtime. */
final class VisitSchedule {
    private long due;
    private boolean paused,returnToPause,manual;

    boolean paused(){return paused;}
    boolean manual(){return manual;}
    long alarm(){return paused?0:due;}
    boolean canCheck(){return paused||due>0;}

    void waitUntil(long deadline){
        due=deadline;
        paused=returnToPause;
        returnToPause=manual=false;
    }
    void pause(){
        paused=true;
        returnToPause=manual=false;
    }
    // The worker and research timers keep advancing while the app is paused.
    long resume(long now){
        paused=false;
        if(due<=now)due=0;
        return due;
    }
    boolean checkNow(){
        if(!canCheck())return false;
        returnToPause=paused;
        manual=true;
        paused=false;
        due=0;
        return true;
    }
    boolean fire(long now){
        if(alarm()==0||due>now)return false;
        due=0;
        return true;
    }
}
