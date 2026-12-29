package ict.minesunshineone.tavern.block.behavior;

import ict.minesunshineone.tavern.block.entity.DrinkController;
import net.kaleidoscope.lib.block.TabletopBehavior;
import ict.minesunshineone.tavern.block.entity.DrinkFacing;
import ict.minesunshineone.tavern.item.DrinkItemBehavior;
import ict.minesunshineone.tavern.plugin.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.bukkit.block.behavior.WaterloggedBlockBehavior;
import net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine;
import net.momirealms.craftengine.bukkit.util.LocationUtils;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.behavior.EntityBlock;
import net.momirealms.craftengine.core.block.entity.*;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.*;
import net.momirealms.craftengine.libraries.antigrieflib.Flag;
import net.momirealms.craftengine.proxy.minecraft.core.DirectionProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelAccessorProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.LevelWriterProxy;
import net.momirealms.craftengine.proxy.minecraft.server.level.ServerPlayerProxy;
import net.momirealms.craftengine.proxy.minecraft.world.entity.EntityProxy;
import net.momirealms.craftengine.proxy.minecraft.world.phys.BlockHitResultProxy;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import org.bukkit.Location;
import org.bukkit.entity.Player;

public final class DrinkBehavior extends WaterloggedBlockBehavior implements EntityBlock {
    private final KaleidoscopeTavernPlugin plugin;
    public final int maxCount;
    public final boolean bottled;
    public final String storedItem;
    private final boolean populateDefault;
    @SuppressWarnings("unchecked")
    public DrinkBehavior(BlockDefinition definition, KaleidoscopeTavernPlugin plugin, int maxCount, boolean bottled, String storedItem, boolean populateDefault) {
        super(definition, (Property<Boolean>) definition.getProperty("waterlogged"));
        if (maxCount < 1 || maxCount > 4) throw new IllegalArgumentException("Drink group size must be 1..4");
        this.plugin = plugin; this.maxCount = maxCount; this.bottled = bottled;
        this.storedItem = storedItem.isEmpty() ? definition.id().asString() : Key.of(storedItem).asString();
        this.populateDefault = populateDefault;
    }
    @Override public void initControllerId(int id) { }
    @Override public BlockEntityController createBlockEntityController(BlockEntity entity) { return new DrinkController(entity, plugin, maxCount, bottled, storedItem, populateDefault); }
    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        ImmutableBlockState next = super.updateStateForPlacement(context, state);
        return next == null ? null : DrinkFacing.orient(next, context.getHorizontalDirection().opposite());
    }
    @Override public boolean canSurvive(Object block, Object[] args) {
        return TabletopBehavior.supported(args[0], args[1], args[2]);
    }
    @Override public Object updateShape(Object block, Object[] args) {
        if (args[updateShape$direction] == DirectionProxy.DOWN) {
            // Recheck after a neighbor replacement has settled; native destruction retains water
            // and lets the controller drop its actual stored stacks exactly once.
            LevelAccessorProxy.INSTANCE.scheduleTick$0(args[updateShape$level], args[updateShape$blockPos], block, 1);
        }
        return super.updateShape(block, args);
    }
    @Override public void tick(Object block, Object[] args) {
        if (!canSurvive(block, args)) LevelWriterProxy.INSTANCE.destroyBlock(args[1], args[2], true);
    }
    @Override public void placeMultiState(Object block, Object[] args) {
        DrinkItemBehavior.verifyPlacement(args[0], LocationUtils.fromBlockPos(args[1]));
        super.placeMultiState(block, args);
    }
    @Override public boolean canUseOnBlockIfSecondaryUseActive(UseOnContext context, ImmutableBlockState state) { return true; }
    @Override public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        if (!plugin.isEnabled() || context.getPlayer() == null) return InteractionResult.PASS;
        Player player = (Player) context.getPlayer().platformPlayer();
        if (!org.bukkit.Bukkit.isOwnedByCurrentRegion(player) || player.getGameMode() == org.bukkit.GameMode.SPECTATOR) return InteractionResult.FAIL;
        var pos = context.getClickedPos(); var world = (org.bukkit.World) context.getLevel().platformWorld();
        if(!org.bukkit.Bukkit.isOwnedByCurrentRegion(world,pos.x()>>4,pos.z()>>4))return InteractionResult.FAIL;
        if (!BukkitCraftEngine.instance().antiGriefProvider().test(player, Flag.INTERACT, new Location(world, pos.x(), pos.y(), pos.z()))) return InteractionResult.FAIL;
        BlockEntity entity = context.getLevel().storageWorld().getBlockEntityAtIfLoaded(pos);
        DrinkController controller = entity == null ? null : entity.controller.get(DrinkController.class, 0);
        return controller != null && controller.interact(player, context.getHand()) ? InteractionResult.SUCCESS_AND_CANCEL : InteractionResult.PASS;
    }
    @Override public Object playerWillDestroy(Object block, Object[] args) {
        Player player = ServerPlayerProxy.INSTANCE.getBukkitEntity(args[3]);
        if (player.getGameMode() == org.bukkit.GameMode.CREATIVE) {
            var pos = LocationUtils.fromBlockPos(args[1]);
            BlockEntity entity = BukkitAdaptor.adapt(LevelProxy.INSTANCE.getWorld(args[0])).storageWorld().getBlockEntityAtIfLoaded(pos);
            DrinkController controller = entity == null ? null : entity.controller.get(DrinkController.class, 0);
            if (controller != null) controller.suppressDrops();
        }
        return args[2];
    }
    @Override public void onProjectileHit(Object block, Object[] args) {
        if (!plugin.isEnabled()) return;
        var pos = LocationUtils.fromBlockPos(BlockHitResultProxy.INSTANCE.getBlockPos(args[2]));
        if (!ict.minesunshineone.tavern.block.BlockCompatBridge.INSTANCE.projectileMayInteract(args[0], args[3], pos.x(), pos.y(), pos.z())) return;
        var world = LevelProxy.INSTANCE.getWorld(args[0]);
        var projectile = (org.bukkit.entity.Projectile) EntityProxy.INSTANCE.getBukkitEntity(args[3]);
        DrinkEvents.shatter(plugin, projectile, world.getBlockAt(pos.x(), pos.y(), pos.z()));
    }
}
