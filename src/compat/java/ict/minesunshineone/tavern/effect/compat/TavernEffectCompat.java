package ict.minesunshineone.tavern.effect.compat;

import ict.minesunshineone.tavern.effect.EffectCompatBridge;
import ict.minesunshineone.tavern.effect.MovementRules;
import ict.minesunshineone.tavern.effect.WaterWalkingHandle;
import java.util.Collection;
import java.util.List;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.bukkit.Location;
import org.bukkit.SoundCategory;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockState;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

/**
 * Multi-version (1.21.1-26.3) NMS/CraftBukkit/ByteBuddy facade for tavern effects.
 * Delegates to focused domain compat classes with zero Folia-only or 26.3-only static links.
 */
public final class TavernEffectCompat implements EffectCompatBridge {
    public TavernEffectCompat() { }

    @Override public Class<?> livingEntityClass() { return LivingEntity.class; }
    @Override public Class<?> mobEntityClass() { return Mob.class; }
    @Override public Class<?> experienceOrbEntityClass() { return ExperienceOrb.class; }

    @Override public float maxHealth(org.bukkit.entity.LivingEntity entity) { return EffectEntityCombatCompat.maxHealth(entity); }
    @Override public void heal(org.bukkit.entity.LivingEntity entity, float amount) { EffectEntityCombatCompat.heal(entity, amount); }
    @Override public int tickCount(Player player) { return EffectEntityCombatCompat.tickCount(player); }
    @Override public void resetTakeXpDelay(Player player) { EffectEntityCombatCompat.resetTakeXpDelay(player); }
    @Override public void playerTouchOrb(org.bukkit.entity.ExperienceOrb orb, Player player) { EffectEntityCombatCompat.playerTouchOrb(orb, player); }
    @Override public boolean isCropBlock(Object nmsBlock) { return EffectEntityCombatCompat.isCropBlock(nmsBlock); }
    @Override public void causeFoodExhaustion(Player player, float exhaustion) { EffectEntityCombatCompat.causeFoodExhaustion(player, exhaustion); }
    @Override public void clearMobTarget(org.bukkit.entity.Mob mob) { EffectEntityCombatCompat.clearMobTarget(mob); }
    @Override public double[] eyeAndLook(org.bukkit.entity.LivingEntity actor) { return EffectEntityCombatCompat.eyeAndLook(actor); }
    @Override public float health(org.bukkit.entity.LivingEntity actor) { return EffectEntityCombatCompat.health(actor); }
    @Override public float[] dimensions(org.bukkit.entity.LivingEntity entity) { return EffectEntityCombatCompat.dimensions(entity); }
    @Override public int sonicBoomHit(org.bukkit.entity.LivingEntity actor, org.bukkit.entity.LivingEntity target, float damage) { return EffectEntityCombatCompat.sonicBoomHit(actor, target, damage); }
    @Override public float entityRandomFloat(org.bukkit.entity.LivingEntity entity) { return EffectEntityCombatCompat.entityRandomFloat(entity); }
    @Override public org.bukkit.inventory.ItemStack damageToOneRemaining(org.bukkit.inventory.ItemStack original) { return EffectEntityCombatCompat.damageToOneRemaining(original); }
    @Override public SoundCategory entitySoundSource(Entity entity) { return EffectEntityCombatCompat.entitySoundSource(entity); }
    @Override public boolean zenithTeleport(org.bukkit.entity.LivingEntity actor, Location destination, Consumer<Entity> onDelivered) { return EffectEntityCombatCompat.zenithTeleport(actor, destination, onDelivered); }
    @Override public Object beginCaptureDrops(World world, List<Object> drops) { return EffectEntityCombatCompat.beginCaptureDrops(world, drops); }
    @Override public void endCaptureDrops(World world, Object token) { EffectEntityCombatCompat.endCaptureDrops(world, token); }
    @Override public boolean destroyBlock(World world, Player player, int x, int y, int z, boolean dropItems) { return EffectEntityCombatCompat.destroyBlock(world, player, x, y, z, dropItems); }
    @Override public void handleBlockDropItemEvent(Block block, BlockState before, Player player, List<Object> drops) { EffectEntityCombatCompat.handleBlockDropItemEvent(block, before, player, drops); }
    @Override public void wearRandomArmor(Player player, World world, Runnable onNoArmor) { EffectEntityCombatCompat.wearRandomArmor(player, world, onNoArmor); }

    @Override public void validateMovement() { EffectMovementCompat.validateMovement(); }
    @Override public boolean playerMoved(Player player) { return EffectMovementCompat.playerMoved(player); }
    @Override public MovementRules.Motion knownMovement(Player player) { return EffectMovementCompat.knownMovement(player); }
    @Override public float jumpPower(Player player) { return EffectMovementCompat.jumpPower(player); }
    @Override public void sendEntityMotion(Player player, int entityId, MovementRules.Motion velocity) { EffectMovementCompat.sendEntityMotion(player, entityId, velocity); }

    @Override public boolean isTeamPacket(Object packet) { return EffectTeamPacketCompat.isTeamPacket(packet); }
    @Override public String teamPacketName(Object packet) { return EffectTeamPacketCompat.teamPacketName(packet); }
    @Override public int teamPacketMode(Object packet) { return EffectTeamPacketCompat.teamPacketMode(packet); }
    @Override public Collection<String> teamPacketPlayers(Object packet) { return EffectTeamPacketCompat.teamPacketPlayers(packet); }
    @Override public Object teamPacketParameters(Object packet) { return EffectTeamPacketCompat.teamPacketParameters(packet); }
    @Override public Object copyTeamPacket(String team, int mode, Object parameters, Collection<String> players) { return EffectTeamPacketCompat.copyTeamPacket(team, mode, parameters, players); }
    @Override public Object createYellowTeamParameters(String name) { return EffectTeamPacketCompat.createYellowTeamParameters(name); }

    @Override public AutoCloseable installPlayerRespawn(ClassLoader pluginLoader, Consumer<Object> handler) { return EffectRespawnCompat.installPlayerRespawn(pluginLoader, handler); }
    @Override public WaterWalkingHandle installWaterWalking(ClassLoader pluginLoader, BiFunction<Object, Object, Object> handler) { return EffectWaterWalkingCompat.installWaterWalking(pluginLoader, handler); }
}
