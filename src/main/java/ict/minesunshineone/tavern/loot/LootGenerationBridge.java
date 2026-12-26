package ict.minesunshineone.tavern.loot;

import java.util.function.BiFunction;
import java.util.function.Consumer;

/** Defined in the server loader; frames and callbacks cross the loader boundary using JDK types only. */
public final class LootGenerationBridge {
    public static volatile BiFunction<String,Object[],Object> handler;
    public static volatile boolean active = true;
    private static final Object[] PASS_TOKEN = new Object[0];
    private static final ThreadLocal<Integer> DEPTH=new ThreadLocal<>();
    private LootGenerationBridge() { }
    public static Object[] begin(Object table,Object context,Consumer<?> output) {
        if (!active) return null;
        var callback=handler;
        if (callback==null) return null;
        Integer previous=DEPTH.get(); DEPTH.set(previous==null?1:previous+1);
        try {
            if (previous!=null) return PASS_TOKEN;
            Object[] frame=(Object[])callback.apply("begin",new Object[]{table,context,output});
            return frame==null?PASS_TOKEN:new Object[]{callback,frame[0],frame[1]};
        } catch(Throwable error) { leave(); throw error; }
    }
    @SuppressWarnings("unchecked")
    public static void end(Object[] token,Throwable failure) {
        if (token==null) return;
        try {
            if (token.length==3) ((BiFunction<String,Object[],Object>)token[0]).apply("end",new Object[]{token[1],failure});
        } finally { leave(); }
    }
    private static void leave() {
        Integer depth=DEPTH.get();
        if (depth==null || depth<=1) DEPTH.remove(); else DEPTH.set(depth-1);
    }
}
