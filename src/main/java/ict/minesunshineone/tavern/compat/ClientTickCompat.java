package ict.minesunshineone.tavern.compat;

import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.kaleidoscope.lib.scheduler.ClientTickService;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

/** Compatibility facade for callers compiled against the original dispatcher. */
@Deprecated
public final class ClientTickCompat {
    private ClientTickCompat() { }

    public static AutoCloseable register(Plugin plugin, Consumer<Player> onTick) {
        return register(plugin, () -> true, onTick);
    }

    public static AutoCloseable register(Plugin plugin, BooleanSupplier hasWork, Consumer<Player> onTick) {
        return ClientTickService.register(plugin, hasWork, onTick);
    }
}
