package ict.minesunshineone.tavern.block.entity;

import ict.minesunshineone.tavern.block.behavior.BarrelBehavior;
import java.util.UUID;
import net.kaleidoscope.lib.plugin.AddonPlugin;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.world.BlockPos;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.bukkit.World;

/** Structural barrel parts never own inventory, emit loot, or register a per-tick ticker. */
public final class BarrelPartController extends BlockEntityController {
    private record PendingPart(UUID world, long pos, int part) { }
    private static final ThreadLocal<PendingPart> PENDING = new ThreadLocal<>();

    private final AddonPlugin plugin;
    private int part = -1;

    public BarrelPartController(BlockEntity entity, AddonPlugin plugin) {
        super(entity);
        this.plugin = plugin;
    }

    public static void stagePart(World world, BlockPos pos, int part) {
        if (world != null && pos != null && part >= 0 && part < 26) {
            PENDING.set(new PendingPart(world.getUID(), pos.asLong(), part));
        }
    }

    public static void clearStagedPart() {
        PENDING.remove();
    }

    private static int consumePart(UUID worldId, BlockPos pos) {
        PendingPart pending = PENDING.get();
        if (pending != null && pending.world.equals(worldId) && pending.pos == pos.asLong()) {
            PENDING.remove();
            return pending.part;
        }
        return -1;
    }

    public int part() {
        if (this.part >= 0 && this.part < 26) {
            return this.part;
        }
        Property<Integer> prop = this.blockEntity.blockState.getProperty("part");
        return prop != null ? this.blockEntity.blockState.get(prop, 0) : -1;
    }

    public void setPart(int part) {
        if (part >= 0 && part < 26 && this.part != part) {
            this.part = part;
            if (this.blockEntity.world != null) {
                this.blockEntity.world.blockEntityChanged(this.blockEntity.pos);
            }
        }
    }

    @Override
    public void saveCustomData(CompoundTag tag) {
        if (this.part >= 0 && this.part < 26) {
            tag.putInt("barrel_part", this.part);
        }
    }

    @Override
    public void loadCustomData(CompoundTag tag) {
        if (tag.containsKey("barrel_part")) {
            int value = tag.getInt("barrel_part", -1);
            if (value >= 0 && value < 26) {
                this.part = value;
            }
        }
    }

    @Override
    public void onLoad() {
        if (!this.plugin.isEnabled() || this.blockEntity.world == null) {
            return;
        }
        World world = (World) this.blockEntity.world.world().platformWorld();
        if (this.part < 0) {
            int staged = consumePart(world.getUID(), this.blockEntity.pos);
            if (staged >= 0) {
                this.part = staged;
                this.blockEntity.world.blockEntityChanged(this.blockEntity.pos);
            } else {
                Property<Integer> prop = this.blockEntity.blockState.getProperty("part");
                if (prop != null) {
                    this.part = this.blockEntity.blockState.get(prop, 0);
                }
            }
        }
        BlockPos root = this.part >= 0
                ? BarrelBehavior.originFromPart(this.blockEntity.pos, this.part)
                : BarrelBehavior.origin(world, this.blockEntity.pos, this.blockEntity.blockState);
        if (root == null || !BarrelBehavior.owned(world, root)) {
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
        if (behavior != null && this.blockEntity.world != null) {
            World world = (World) this.blockEntity.world.world().platformWorld();
            BlockPos root = this.part >= 0
                    ? BarrelBehavior.originFromPart(this.blockEntity.pos, this.part)
                    : BarrelBehavior.origin(world, this.blockEntity.pos, this.blockEntity.blockState);
            if (root != null) {
                behavior.removeOthersFromOrigin(world, this.blockEntity.pos, root, true);
            }
        }
    }
}
