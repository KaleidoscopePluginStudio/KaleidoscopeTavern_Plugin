package ict.minesunshineone.tavern.block.behavior;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.IntFunction;
import net.kaleidoscope.lib.block.BlockControllers;
import net.kaleidoscope.lib.plugin.AddonPlugin;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.core.world.CEWorld;
import net.momirealms.craftengine.core.world.ChunkPos;
import net.momirealms.craftengine.core.world.chunk.ChunkLoadSubscriptions;
import org.bukkit.Bukkit;
import org.bukkit.World;

/** Shared cross-region chunk-subscription and neighbor-read helpers for connected decoration blocks. */
final class CrossRegionConnections {
    private CrossRegionConnections() { }

    static boolean readable(World world, BlockPos pos) {
        if (!BlockControllers.owned(world, pos)) {
            return false;
        }
        return BlockControllers.activated(BukkitAdaptor.adapt(world).storageWorld(), pos);
    }

    static boolean allReadable(World world, List<BlockPos> positions) {
        for (int i = 0, n = positions.size(); i < n; i++) {
            if (!readable(world, positions.get(i))) {
                return false;
            }
        }
        return true;
    }

    static boolean chunksReady(CEWorld level, long[] chunks) {
        for (long key : chunks) {
            var chunk = level.getChunkAtIfLoaded(key);
            if (chunk == null || !chunk.isActivated()) {
                return false;
            }
        }
        return true;
    }

    static long[] distinctChunks(BlockPos center, List<BlockPos> positions) {
        long[] temp = new long[1 + positions.size()];
        int count = 0;
        temp[count++] = ChunkPos.asLong(center.x() >> 4, center.z() >> 4);
        for (int i = 0, n = positions.size(); i < n; i++) {
            BlockPos pos = positions.get(i);
            long key = ChunkPos.asLong(pos.x() >> 4, pos.z() >> 4);
            boolean duplicate = false;
            for (int j = 0; j < count; j++) {
                if (temp[j] == key) {
                    duplicate = true;
                    break;
                }
            }
            if (!duplicate) {
                temp[count++] = key;
            }
        }
        if (count == temp.length) {
            return temp;
        }
        long[] result = new long[count];
        System.arraycopy(temp, 0, result, 0, count);
        return result;
    }

    static ChunkLoadSubscriptions.Owner subscribeChunks(
            AddonPlugin plugin,
            World world,
            BlockPos center,
            CEWorld level,
            long[] chunks,
            BooleanSupplier active,
            BooleanSupplier live,
            Runnable onDiscard,
            Runnable onAllReady
    ) {
        Executor dispatch = work -> {
            if (active.getAsBoolean()) {
                try {
                    Bukkit.getRegionScheduler().run(plugin, world, center.x() >> 4, center.z() >> 4, task -> work.run());
                } catch (RuntimeException stopped) {
                    onDiscard.run();
                }
            }
        };
        ChunkLoadSubscriptions.Owner owner = level.chunkLoadSubscriptions().createOwner(dispatch, dispatch);
        for (long chunk : chunks) {
            if (!live.getAsBoolean()) {
                owner.cancelAll();
                break;
            }
            owner.subscribe(chunk, () -> {
                if (!live.getAsBoolean()) {
                    onDiscard.run();
                    return;
                }
                if (!chunksReady(level, chunks) || !readable(world, center)) {
                    return;
                }
                onAllReady.run();
            });
        }
        return owner;
    }

    static <T> void readNeighbors(
            AddonPlugin plugin,
            World world,
            BlockPos center,
            List<BlockPos> targets,
            BooleanSupplier active,
            BooleanSupplier live,
            BiFunction<World, BlockPos, T> reader,
            IntFunction<T[]> arrayFactory,
            Consumer<T[]> commitOnCenter,
            Runnable onDiscard,
            Runnable onRetry,
            String errorMessage
    ) {
        int size = targets.size();
        T[] values = arrayFactory.apply(size);
        List<CompletableFuture<Void>> work = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            int index = i;
            BlockPos target = targets.get(i);
            CompletableFuture<Void> done = new CompletableFuture<>();
            work.add(done);
            Runnable read = () -> {
                try {
                    if (!live.getAsBoolean() || !readable(world, target)) {
                        done.cancel(false);
                        return;
                    }
                    values[index] = reader.apply(world, target);
                    done.complete(null);
                } catch (Throwable failure) {
                    done.completeExceptionally(failure);
                }
            };
            try {
                if (readable(world, target)) {
                    read.run();
                } else if (world.isChunkLoaded(target.x() >> 4, target.z() >> 4)) {
                    Bukkit.getRegionScheduler().execute(plugin, world, target.x() >> 4, target.z() >> 4, read);
                } else {
                    done.cancel(false);
                }
            } catch (RuntimeException stopped) {
                done.completeExceptionally(stopped);
            }
        }
        CompletableFuture.allOf(work.toArray(CompletableFuture[]::new)).whenComplete((ignored, failure) -> {
            if (failure != null || !live.getAsBoolean()) {
                boolean cancelled = failure instanceof CancellationException
                        || (failure != null && failure.getCause() instanceof CancellationException);
                boolean retry = live.getAsBoolean() && cancelled;
                onDiscard.run();
                if (retry) {
                    try {
                        Bukkit.getRegionScheduler().run(plugin, world, center.x() >> 4, center.z() >> 4, task -> onRetry.run());
                    } catch (RuntimeException stopped) {
                        if (active.getAsBoolean()) {
                            throw stopped;
                        }
                    }
                }
                if (failure != null && !cancelled && active.getAsBoolean()) {
                    plugin.getLogger().log(java.util.logging.Level.WARNING, errorMessage, failure);
                }
                return;
            }
            try {
                Bukkit.getRegionScheduler().run(plugin, world, center.x() >> 4, center.z() >> 4,
                        task -> commitOnCenter.accept(values));
            } catch (RuntimeException stopped) {
                onDiscard.run();
            }
        });
    }
}
