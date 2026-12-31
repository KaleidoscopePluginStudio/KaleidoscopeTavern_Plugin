package ict.minesunshineone.tavern.item;

/** The clock only bounds an unacknowledged handoff; all actual progress belongs to CE's mining input. */
public final class LightMiningState {
    public enum Phase { WAITING, MINING, CLOSED }
    private final long started;
    private final int waitTicks;
    private Phase phase=Phase.WAITING;
    private boolean acknowledged;
    private long lastSwing;
    public LightMiningState(long tick,int pingMillis){started=lastSwing=tick;waitTicks=(int)Math.max(20,Math.min(200,20L+Math.max(0L,pingMillis)*2/50));}
    public synchronized Phase phase(){return phase;}
    public synchronized void acknowledge(){if(phase!=Phase.CLOSED)acknowledged=true;}
    public synchronized void swing(long tick){lastSwing=tick;}
    public synchronized boolean observe(long tick,boolean valid,boolean mining,boolean sameTarget){
        if(phase==Phase.CLOSED)return false;
        if(!valid||mining&&!sameTarget||phase==Phase.MINING&&!mining||phase==Phase.WAITING&&!mining&&tick-started>=waitTicks){phase=Phase.CLOSED;return false;}
        // A client that still holds the button on the cell it mined last sends neither a start nor an abort, only swings; CE starts by those.
        if(!acknowledged&&phase==Phase.MINING&&tick-lastSwing>=waitTicks){phase=Phase.CLOSED;return false;}
        if(mining)phase=Phase.MINING;
        return true;
    }
    public synchronized void close(){phase=Phase.CLOSED;}
}
