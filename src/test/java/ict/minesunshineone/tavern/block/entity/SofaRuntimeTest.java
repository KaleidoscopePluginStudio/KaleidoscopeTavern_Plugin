package ict.minesunshineone.tavern.block.entity;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;

/** Standalone JVM contract, like the existing tavern tests. No Bukkit server required. */
public final class SofaRuntimeTest {
    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    public static void main(String[] args) throws Exception {
        persistence();
        directionsAndChunkEdges();
        coalescingAndTail();
        concurrentRedirty();
        cancellationAndFailure();
        System.out.println("SOFA_RUNTIME_CONTRACTS_PASS");
    }

    private static void persistence() {
        for (Direction facing : SofaRules.HORIZONTAL) {
            for (String connection : SofaRules.CONNECTIONS) {
                var pose = new SofaRules.Neighbor(facing, connection);
                var tag = new CompoundTag();
                tag.putString("other", "keep");
                SofaRules.save(tag, pose);
                check(tag.getString("sofa_facing", "").equals(facing.name()), "uppercase facing");
                check(tag.getString("sofa_connection", "").equals(connection), "connection name");
                check(tag.getString("other", "").equals("keep") && SofaRules.load(tag).equals(pose), "NBT round trip");
                check(SofaRules.boxes(facing, connection).size() == (connection.endsWith("_corner") ? 3 : 2), "corner shape");
            }
        }
        var tag = new CompoundTag();
        tag.putString("sofa_facing", "UP");
        tag.putString("sofa_connection", "bad");
        check(SofaRules.load(tag).equals(new SofaRules.Neighbor(Direction.NORTH, "single")), "invalid save");
    }

    private static void directionsAndChunkEdges() {
        var pos = new BlockPos(-1, 64, 0);
        var views = new HashMap<BlockPos, SofaRules.Neighbor>();
        for (Direction facing : SofaRules.HORIZONTAL) {
            views.clear();
            var side = new SofaRules.Neighbor(facing, "single");
            var left = pos.relative(facing.clockWise());
            var right = pos.relative(facing.counterClockWise());
            var front = pos.relative(facing);
            views.put(pos.relative(facing.opposite()), side);
            check("single".equals(SofaRules.connectionAt(pos, facing, p -> true, views::get)), "ignore back");
            views.put(left, side);
            check("right".equals(SofaRules.connectionAt(pos, facing, p -> true, views::get)), "left neighbor");
            views.put(right, side);
            check("middle".equals(SofaRules.connectionAt(pos, facing, p -> true, views::get)), "both neighbors");
            views.remove(left);
            check("left".equals(SofaRules.connectionAt(pos, facing, p -> true, views::get)), "right neighbor");
            views.remove(right);
            views.put(front, new SofaRules.Neighbor(facing.clockWise(), "single"));
            check("right_corner".equals(SofaRules.connectionAt(pos, facing, p -> true, views::get)), "clockwise front");
            views.put(front, new SofaRules.Neighbor(facing.counterClockWise(), "single"));
            check("left_corner".equals(SofaRules.connectionAt(pos, facing, p -> true, views::get)), "counterclockwise front");
            check(!SofaRules.update(facing, "left_corner", facing.clockWise()), "protected corner");
            check(!SofaRules.update(facing, "single", facing.opposite()), "irrelevant rear shape");
            check(SofaRules.connectionAt(pos, facing, p -> !p.equals(front), p -> {
                throw new AssertionError("must not read before activation");
            }) == null, "defer unavailable neighbor");
            AtomicBoolean ready = new AtomicBoolean(true);
            check(SofaRules.connectionAt(pos, facing, p -> ready.get(), p -> {
                ready.set(false);
                return views.get(p);
            }) == null, "unloaded during snapshot");
            views.remove(front);
            check("single".equals(SofaRules.connectionAt(pos, facing, p -> true, views::get)), "empty chunk reloaded");
        }
    }

    private static void coalescingAndTail() {
        var tasks = new ArrayDeque<Runnable>();
        var seen = new ArrayList<Integer>();
        var queue = new SofaRefreshQueue<String, Integer>(32, (key, task) -> tasks.add(task), seen::add);
        for (int pass = 0; pass < 20; pass++) for (int i = 0; i < 97; i++) queue.request("A", i);
        check(tasks.size() == 1, "one dispatch per chunk");
        tasks.remove().run();
        check(tasks.size() == 1 && seen.size() == 32, "bounded drain");
        queue.request("A", 96);
        queue.request("A", 97);
        queue.request("B", 1000);
        check(tasks.size() == 2, "different owners dispatch independently");
        int runs = 0;
        while (!tasks.isEmpty() && ++runs <= 5) tasks.remove().run();
        check(tasks.isEmpty() && runs == 4 && seen.remove(Integer.valueOf(1000)), "no idle work");
        check(seen.size() == 98, "tail retained");
        for (int i = 0; i < seen.size(); i++) check(seen.get(i) == i, "FIFO and deduplication");
    }

    private static void concurrentRedirty() throws Exception {
        var tasks = new ArrayDeque<Runnable>();
        var seen = new ArrayList<Integer>();
        var entered = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        var failure = new AtomicReference<Throwable>();
        var queue = new SofaRefreshQueue<Integer, Integer>(1, (k, t) -> tasks.add(t), value -> {
            seen.add(value);
            if (seen.size() != 1) return;
            entered.countDown();
            try { check(resume.await(5, TimeUnit.SECONDS), "blocked producer"); }
            catch (InterruptedException e) { throw new AssertionError(e); }
        });
        queue.request(0, 4);
        var drain = new Thread(tasks.remove());
        drain.setUncaughtExceptionHandler((t, e) -> failure.set(e));
        drain.start();
        check(entered.await(5, TimeUnit.SECONDS), "drain entered");
        for (int i = 0; i < 50; i++) queue.request(0, 4);
        queue.request(0, 5);
        resume.countDown();
        drain.join(5000);
        check(!drain.isAlive() && failure.get() == null && tasks.size() == 1, "single successor");
        tasks.remove().run();
        tasks.remove().run();
        check(seen.equals(List.of(4, 4, 5)) && tasks.isEmpty(), "redirtied last item lost or duplicated");
    }

    private static void cancellationAndFailure() {
        var tasks = new ArrayDeque<Runnable>();
        var seen = new ArrayList<Integer>();
        var queue = new SofaRefreshQueue<Integer, Integer>(32, (k, t) -> tasks.add(t), value -> {
            if (value == -1) throw new IllegalStateException("test");
            seen.add(value);
        });
        queue.request(1, 1);
        queue.discard(1, 1);
        queue.request(1, 1);
        tasks.remove().run();
        check(seen.isEmpty(), "unloaded callback stole replacement work");
        queue.clear();
        queue.request(1, -1);
        queue.request(1, 2);
        tasks.remove().run();
        check(seen.isEmpty(), "stale generation");
        try {
            tasks.remove().run();
            throw new AssertionError("refresh exception swallowed");
        } catch (IllegalStateException expected) {
            check("test".equals(expected.getMessage()), "unexpected failure");
        }
        tasks.remove().run();
        check(seen.equals(List.of(2)) && tasks.isEmpty(), "exception lost the tail");
    }
}
