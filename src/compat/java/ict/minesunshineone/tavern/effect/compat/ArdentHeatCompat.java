package ict.minesunshineone.tavern.effect.compat;

import ict.minesunshineone.tavern.effect.ArdentHeat;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.CraftWorldProxy;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.entity.CraftEntityProxy;
import org.bukkit.block.Block;
import org.bukkit.entity.Player;

/** Level.destroyBlock bypasses the player game mode's spawn and border checks. */
public final class ArdentHeatCompat implements ArdentHeat.BreakAccess {
    @Override public boolean mayBreak(Player player, Block block) {
        var level = (ServerLevel) CraftWorldProxy.INSTANCE.getWorld(block.getWorld());
        var actor = (ServerPlayer) CraftEntityProxy.INSTANCE.getEntity(player);
        var pos = new BlockPos(block.getX(), block.getY(), block.getZ());
        return level.getWorldBorder().isWithinBounds(pos)
                && !level.getServer().isUnderSpawnProtection(level, pos, actor);
    }

    @Override public int emptyToolExperience(Block block) {
        var level = (ServerLevel) CraftWorldProxy.INSTANCE.getWorld(block.getWorld());
        var pos = new BlockPos(block.getX(), block.getY(), block.getZ());
        var state = level.getBlockState(pos);
        // Seed the standard break event as Paper does for destroyBlock, respecting explicit zero too.
        return state.getBlock().getExpDrop(state, level, pos, ItemStack.EMPTY, true);
    }
}
