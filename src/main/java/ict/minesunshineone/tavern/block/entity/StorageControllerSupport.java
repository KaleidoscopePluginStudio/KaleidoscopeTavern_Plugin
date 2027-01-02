package ict.minesunshineone.tavern.block.entity;

import java.util.ArrayList;
import java.util.List;
import net.kaleidoscope.lib.block.BlockControllers;
import net.kaleidoscope.lib.item.Items;
import net.kaleidoscope.lib.plugin.AddonPlugin;
import net.kaleidoscope.lib.scheduler.SafeScheduler;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.inventory.ItemStack;

/** Shared region/copy/refresh/NBT helpers for Tavern item storage block entity controllers. */
final class StorageControllerSupport {
    private StorageControllerSupport() { }

    static World world(BlockEntity entity) {
        return (World) entity.world.world().platformWorld();
    }

    static Location center(BlockEntity entity) {
        return new Location(world(entity), entity.pos.x() + 0.5, entity.pos.y() + 0.5, entity.pos.z() + 0.5);
    }

    static boolean isEntityLive(BlockEntity entity, boolean destroyed) {
        if (destroyed || entity.world == null || !entity.isValid()) {
            return false;
        }
        World w = world(entity);
        return BlockControllers.owned(w, entity.pos)
                && entity.world.getBlockEntityAtIfLoaded(entity.pos, false) == entity
                && entity.world.getBlockStateAtIfLoaded(entity.pos) == entity.blockState;
    }

    static ItemStack copy(ItemStack item) {
        return item.isEmpty() ? ItemStack.empty() : ItemStackUtils.ensureCraftItemStack(item.clone());
    }

    static ItemStack[] snapshot(ItemStack[] items) {
        ItemStack[] copy = new ItemStack[items.length];
        for (int i = 0; i < items.length; i++) {
            copy[i] = copy(items[i]);
        }
        return copy;
    }

    static List<ItemStack> storedItems(ItemStack[] items) {
        List<ItemStack> result = new ArrayList<>(items.length);
        for (ItemStack item : items) {
            if (!item.isEmpty()) {
                result.add(copy(item));
            }
        }
        return result;
    }

    static boolean allEmpty(ItemStack[] items) {
        for (ItemStack item : items) {
            if (!item.isEmpty()) {
                return false;
            }
        }
        return true;
    }

    static void scheduleRefresh(
            AddonPlugin plugin,
            BlockEntity entity,
            boolean destroyed,
            Runnable removeLoaded,
            Runnable refresh
    ) {
        if (destroyed || entity.world == null || !entity.isValid()) {
            removeLoaded.run();
            return;
        }
        World w = world(entity);
        int cx = entity.pos.x() >> 4;
        int cz = entity.pos.z() >> 4;
        if (w.isChunkLoaded(cx, cz) && Bukkit.isOwnedByCurrentRegion(w, cx, cz)) {
            refresh.run();
        } else {
            SafeScheduler.runRegion(plugin, w, cx, cz, refresh);
        }
    }

    static void saveSlots(CompoundTag data, ItemStack[] items) {
        for (int slot = 0; slot < items.length; slot++) {
            if (!items[slot].isEmpty()) {
                data.putString("slot" + slot, Items.encodeBytes(items[slot]));
            }
        }
    }

    static ItemStack[] loadSlots(CompoundTag data, int size) {
        ItemStack[] restored = new ItemStack[size];
        for (int slot = 0; slot < size; slot++) {
            String encoded = data.getString("slot" + slot, "");
            restored[slot] = encoded.isEmpty() ? ItemStack.empty() : copy(Items.decodeBytes(encoded));
        }
        return restored;
    }
}
