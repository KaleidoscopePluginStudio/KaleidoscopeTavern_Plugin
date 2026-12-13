package ict.minesunshineone.tavern.block.entity;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** One outstanding dispatch per owner key. Neither scheduling nor world work runs under the lock. */
final class SofaRefreshQueue<K, V> {
    private final Map<K, LinkedHashSet<V>> pending = new HashMap<>();
    private final BiConsumer<K, Runnable> dispatch;
    private final Consumer<V> refresh;
    private final int budget;

    SofaRefreshQueue(int budget, BiConsumer<K, Runnable> dispatch, Consumer<V> refresh) {
        if (budget < 1) throw new IllegalArgumentException("budget");
        this.budget = budget;
        this.dispatch = dispatch;
        this.refresh = refresh;
    }

    void request(K key, V value) {
        LinkedHashSet<V> batch;
        synchronized (pending) {
            batch = pending.get(key);
            if (batch != null) {
                batch.add(value);
                return;
            }
            batch = new LinkedHashSet<>();
            batch.add(value);
            pending.put(key, batch);
        }
        schedule(key, batch);
    }

    void discard(K key, V value) {
        synchronized (pending) {
            var batch = pending.get(key);
            if (batch != null && batch.remove(value) && batch.isEmpty()) pending.remove(key);
        }
    }

    void clear() {
        synchronized (pending) {
            pending.clear();
        }
    }

    private void schedule(K key, LinkedHashSet<V> batch) {
        try {
            dispatch.accept(key, () -> drain(key, batch));
        } catch (RuntimeException failure) {
            synchronized (pending) {
                if (pending.get(key) == batch) pending.remove(key);
            }
            throw failure;
        }
    }

    private void drain(K key, LinkedHashSet<V> batch) {
        try {
            for (int i = 0; i < budget; i++) {
                V value;
                synchronized (pending) {
                    if (pending.get(key) != batch || batch.isEmpty()) return;
                    // Unmark before evaluating: a concurrent change may dirty this very sofa again.
                    value = batch.removeFirst();
                }
                refresh.accept(value);
            }
        } finally {
            boolean more = false;
            synchronized (pending) {
                if (pending.get(key) == batch) {
                    more = !batch.isEmpty();
                    if (!more) pending.remove(key);
                }
            }
            if (more) schedule(key, batch);
        }
    }
}
