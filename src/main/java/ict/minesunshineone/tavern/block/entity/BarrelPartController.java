package ict.minesunshineone.tavern.block.entity;

import ict.minesunshineone.tavern.block.behavior.BarrelBehavior;
import net.kaleidoscope.lib.plugin.AddonPlugin;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.World;

/** Structural barrel parts never own inventory, emit loot, or register a per-tick ticker. */
public final class BarrelPartController extends BlockEntityController {
    private final AddonPlugin plugin;

    public BarrelPartController(BlockEntity entity, AddonPlugin plugin) {
        super(entity);
        this.plugin = plugin;
    }

    @Override
    public void onLoad() {
        if (!this.plugin.isEnabled() || this.blockEntity.world == null) {
            return;
        }
        World world = (World) this.blockEntity.world.world().platformWorld();
        BlockPos root = BarrelBehavior.origin(this.blockEntity.pos, this.blockEntity.blockState);
        if (!BarrelBehavior.owned(world, root)) {
            return;
        }
        ImmutableBlockState rootState = CraftEngineBlocks.getCustomBlockState(world.getBlockAt(root.x(), root.y(), root.z()));
        if (!BarrelBehavior.root(rootState)) {
            CraftEngineBlocks.remove(
                    world.getBlockAt(this.blockEntity.pos.x(), this.blockEntity.pos.y(), this.blockEntity.pos.z()),
                    null, false, false, false);
        }
    }

    @Override
    public void onRemove() {
        BarrelBehavior behavior = this.blockEntity.blockState.behavior().getFirst(BarrelBehavior.class);
        if (behavior != null) {
            behavior.removeOthers(
                    (World) this.blockEntity.world.world().platformWorld(),
                    this.blockEntity.pos,
                    this.blockEntity.blockState,
                    true);
        }
    }
}
