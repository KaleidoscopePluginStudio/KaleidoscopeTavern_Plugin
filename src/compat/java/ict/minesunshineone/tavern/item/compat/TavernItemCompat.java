package ict.minesunshineone.tavern.item.compat;

import ict.minesunshineone.tavern.item.ItemCompatBridge;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.world.context.InteractEntityContext;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.entity.Snowball;
import org.bukkit.inventory.EquipmentSlot;

/**
 * Multi-version (1.21.1-26.3) NMS/ByteBuddy facade for tavern items.
 * Delegates to focused domain compat classes with zero 26.3-only static links.
 */
public final class TavernItemCompat implements ItemCompatBridge {
    public static final String KEY_MOLOTOV_HIT = "tavern:molotov_hit";
    public static final String KEY_NPC_BEGIN = "tavern:npc_drink_begin";
    public static final String KEY_NPC_PRESERVE = "tavern:npc_drink_preserve";
    public static final String KEY_SHAKER_TICK = "tavern:shaker_use_tick";

    private final MolotovCompat molotov = new MolotovCompat();
    private final NpcDrinkCompat npcDrinks = new NpcDrinkCompat();

    public TavernItemCompat() { }

    @Override public void releaseUsingItem(Player player) { WearerCompat.releaseUsingItem(player); }
    @Override public Object rootVehicle(Entity entity) { return WearerCompat.rootVehicle(entity); }
    @Override public boolean selectableEntity(Entity actor, Object playerVehicle) { return WearerCompat.selectableEntity(actor, playerVehicle); }
    @Override public WearSnapshot inspectWearer(org.bukkit.entity.LivingEntity actor, boolean isPlayer, boolean sleeping, boolean fallFlying) { return WearerCompat.inspectWearer(actor, isPlayer, sleeping, fallFlying); }
    @Override public boolean isRemoved(org.bukkit.entity.LivingEntity actor) { return WearerCompat.isRemoved(actor); }
    @Override public net.kyori.adventure.text.Component noShadow(net.kyori.adventure.text.Component component) { return WearerCompat.noShadow(component); }
    @Override public void spawnEffectParticle(World world, Location location, int count, double dx, double dy, double dz, double extra, org.bukkit.Color color, float power) { WearerCompat.spawnEffectParticle(world, location, count, dx, dy, dz, extra, color, power); }

    @Override public void shootMolotov(Snowball projectile, org.bukkit.entity.LivingEntity shooter) { this.molotov.shootMolotov(projectile, shooter); }
    @Override public Object molotovFacing(Snowball projectile) { return this.molotov.molotovFacing(projectile); }
    @Override public BlockData molotovFire(Location location, Object facing) { return this.molotov.molotovFire(location, facing); }
    @Override public AutoCloseable installMolotovHit(Consumer<org.bukkit.entity.Projectile> onHit) { return this.molotov.installMolotovHit(onHit); }
    @Override public void setMolotovActive(boolean active) { this.molotov.setMolotovActive(active); }

    @Override public boolean permittedWater(Player player, Location location) { return LightWaterBlockCompat.permittedWater(player, location); }
    @Override public InteractionResult interactWater(Player player, EquipmentSlot hand, Location anchor, BlockFace face, BooleanSupplier valid) { return LightWaterBlockCompat.interactWater(player, hand, anchor, face, valid); }
    @Override public InteractionResult interactBlock(InteractEntityContext context, Location anchor, BooleanSupplier valid) { return LightWaterBlockCompat.interactBlock(context, anchor, valid); }

    @Override public LightMiningPacketHandle createLightMiningPackets() { return new LightMiningPacketCompat(); }

    @Override
    public AutoCloseable installNpcDrinks(
            BiFunction<org.bukkit.entity.LivingEntity, Object, Function<Throwable, org.bukkit.inventory.ItemStack>> onFinish,
            BiPredicate<org.bukkit.entity.LivingEntity, Object> onPortion,
            Supplier<BiConsumer<Player, Object>> onShakerTick) {
        return this.npcDrinks.installNpcDrinks(onFinish, onPortion, onShakerTick);
    }

    @Override public void setShakerTickActive(boolean active) { this.npcDrinks.setShakerTickActive(active); }
    @Override public int activeHand(org.bukkit.entity.LivingEntity actor, Object nmsStack) { return NpcDrinkCompat.activeHand(actor, nmsStack); }
    @Override public Object handStack(org.bukkit.entity.LivingEntity actor, int hand) { return NpcDrinkCompat.handStack(actor, hand); }
    @Override public boolean isConsumeCallerPortion() { return NpcDrinkCompat.isConsumeCallerPortion(); }
}
