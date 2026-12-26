package ict.minesunshineone.tavern.block.behavior;

import net.kaleidoscope.lib.recipe.CropSettings;
import net.kaleidoscope.lib.recipe.CropLoot;
import net.kaleidoscope.lib.item.Items;
import ict.minesunshineone.tavern.crop.*;
import net.momirealms.craftengine.bukkit.api.event.CustomBlockPlaceEvent;
import net.momirealms.craftengine.bukkit.block.behavior.WaterloggedBlockBehavior;
import net.momirealms.craftengine.bukkit.util.*;
import net.momirealms.craftengine.core.block.*;
import net.momirealms.craftengine.core.block.behavior.*;
import net.momirealms.craftengine.core.block.property.Property;
import net.momirealms.craftengine.core.entity.player.InteractionResult;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.context.*;
import net.momirealms.craftengine.proxy.bukkit.craftbukkit.block.CraftBlockProxy;
import net.momirealms.craftengine.proxy.minecraft.world.level.*;
import net.momirealms.craftengine.proxy.minecraft.world.level.block.state.BlockBehaviourProxy;
import org.bukkit.*;
import org.bukkit.inventory.ItemStack;
import java.util.*;

public final class TrellisBehavior extends WaterloggedBlockBehavior implements BonemealableBlock, RandomTickBlock {
    private static final int[][] GROW_ORDER = {{0,1,0},{1,0,0},{-1,0,0},{0,0,1},{0,0,-1}};
    private static final Key CAN_GROW_GRAPE_TAG = Key.of("kaleidoscope_tavern:can_grow_grape");
    private static final Set<Key> DEFAULT_GRAPE_SOILS = Set.of(
            Key.of("minecraft:dirt"), Key.of("minecraft:grass_block"), Key.of("minecraft:podzol"),
            Key.of("minecraft:coarse_dirt"), Key.of("minecraft:mycelium"), Key.of("minecraft:rooted_dirt"),
            Key.of("minecraft:moss_block"), Key.of("minecraft:mud"), Key.of("minecraft:muddy_mangrove_roots"));
    private static final Object DIRT_STATE = BlockStateUtils.blockDataToBlockState(Material.DIRT.createBlockData());
    private final Property<String> variant;
    private final Property<String> type;
    private final Property<Integer> age;
    private final boolean planted;
    private final Property<Boolean> waxed;
    private final Key crop;
    private final GrapeClimate climate;
    private final List<Planting> planting;
    private record Planting(Key trellis, List<Key> blocks, List<Key> tagKeys, List<Object> tags) { }
    private record Growth(Object pos, ImmutableBlockState state) { }
    public TrellisBehavior(BlockDefinition definition, ConfigSection section) {
        super(definition, BlockBehaviorFactory.getProperty(section.path(), definition, "waterlogged", Boolean.class));
        variant = BlockBehaviorFactory.getOptionalProperty(definition, "variant", String.class);
        type = variant == null ? BlockBehaviorFactory.getProperty(section.path(), definition, "type", String.class) : null;
        age = variant == null ? BlockBehaviorFactory.getOptionalProperty(definition, "age", Integer.class) : null;
        planted = variant != null || age != null;
        waxed = planted ? null : BlockBehaviorFactory.getProperty(section.path(), definition, "waxed", Boolean.class);
        crop = planted ? section.getNonNullIdentifier("crop") : null;
        climate = GrapeClimate.parse(section);
        planting = section.getList("planting", v -> {
            var rule = v.getAsSection();
            var tags = rule.getList("ground_tags", value -> value.getAsIdentifier());
            // CE's tag cache is a plain map while behavior factories can run concurrently.
            List<Object> nativeTags;
            synchronized (BlockTags.class) { nativeTags = tags.stream().map(BlockTags::getOrCreate).toList(); }
            return new Planting(rule.getNonNullIdentifier("trellis"), rule.getList("ground_blocks", value -> value.getAsIdentifier()), List.copyOf(tags), nativeTags);
        });
    }
    public boolean planted() { return planted; }
    public TrellisType trellisType(ImmutableBlockState state) {
        if (variant != null) {
            String value = state.get(variant);
            return value.startsWith("single_") ? TrellisType.SINGLE : TrellisType.parse(value);
        }
        return TrellisType.parse(state.get(type));
    }
    public int age(ImmutableBlockState state) {
        if (!planted) return -1;
        if (variant != null) {
            String value = state.get(variant);
            return value.startsWith("single_") ? Integer.parseInt(value.substring(7)) : 3;
        }
        return state.get(age);
    }
    private ImmutableBlockState withTypeAndAge(ImmutableBlockState state, TrellisType nextType, int nextAge) {
        if (variant != null) {
            String value = nextType == TrellisType.SINGLE ? "single_" + Math.clamp(nextAge, 0, 3) : nextType.id();
            return state.with(variant, value);
        }
        ImmutableBlockState next = state.with(type, nextType.id());
        return age == null ? next : next.with(age, Math.clamp(nextAge, 0, 3));
    }
    @Override public boolean canRandomlyTick(ImmutableBlockState state) { return planted(); }
    private boolean neighbor(Object level, Object pos) {
        var state = GrapeAccess.state(level, pos); return state != null && state.behavior().getFirst(TrellisBehavior.class) != null;
    }
    private boolean[] axes(Object level, Object pos) {
        boolean[] axes = new boolean[3];
        for (int i = 0; i < 3; i++) {
            int x = i == 0 ? 1 : 0, y = i == 1 ? 1 : 0, z = i == 2 ? 1 : 0;
            Object plus = GrapeAccess.offset(pos, x,y,z), minus = GrapeAccess.offset(pos,-x,-y,-z);
            if (!GrapeAccess.outside(level, plus) && !GrapeAccess.readable(level, plus)
                    || !GrapeAccess.outside(level, minus) && !GrapeAccess.readable(level, minus)) return null;
            axes[i] = !GrapeAccess.outside(level, plus) && neighbor(level, plus) || !GrapeAccess.outside(level, minus) && neighbor(level, minus);
        }
        return axes;
    }
    @Override public ImmutableBlockState updateStateForPlacement(BlockPlaceContext context, ImmutableBlockState state) {
        state = super.updateStateForPlacement(context, state);
        boolean[] axes = axes(context.getLevel().minecraftWorld(), LocationUtils.toBlockPos(context.getClickedPos()));
        if (axes == null) return null;
        int clicked = switch (context.getClickedFace().axis()) { case X -> 1; case Y -> 2; case Z -> 4; };
        TrellisType placedType = TrellisType.placement(axes[0], axes[1], axes[2], clicked);
        return withTypeAndAge(state, placedType, placedType == TrellisType.SINGLE ? 0 : 3);
    }
    @Override public Object updateShape(Object block, Object[] args) {
        Object wet = super.updateShape(block, args);
        var state = BlockStateUtils.getOptionalCustomBlockState(wet).orElse(null);
        if (state == null) return wet;
        boolean[] axes = axes(args[updateShape$level], args[updateShape$blockPos]);
        if (axes == null) return wet;
        TrellisType currentType = trellisType(state);
        TrellisType nextType = currentType.update(axes[0], axes[1], axes[2]);
        int nextAge = nextType == TrellisType.SINGLE ? (currentType == TrellisType.SINGLE ? Math.max(0, age(state)) : 3) : 3;
        return withTypeAndAge(state, nextType, nextAge).customBlockState().minecraftState();
    }
    private Growth growth(Object level, Object pos, ImmutableBlockState state) {
        if (!planted) return null;
        int currentAge = age(state);
        if (currentAge < 3) {
            TrellisType currentType = trellisType(state);
            return new Growth(pos, withTypeAndAge(state, currentType, currentType.nextAge(currentAge)));
        }
        for (int[] step : GROW_ORDER) {
            Object target = GrapeAccess.offset(pos, step[0], step[1], step[2]);
            if (GrapeAccess.outside(level, target)) continue;
            // Adjacent Folia regions normally share a halo; never force a load or access a foreign owner.
            if (!GrapeAccess.readable(level, target)) return null;
            var neighbor = GrapeAccess.state(level, target);
            var behavior = neighbor == null ? null : neighbor.behavior().getFirst(TrellisBehavior.class);
            if (behavior != null && !behavior.planted() && !neighbor.get(behavior.waxed)) {
                var next = withTypeAndAge(
                        blockDefinition.defaultState().with(waterloggedProperty, neighbor.get(behavior.waterloggedProperty)),
                        behavior.trellisType(neighbor),
                        step[1] == 1 ? 0 : 3);
                return new Growth(target, next);
            }
        }
        Object below = LocationUtils.below(pos);
        if (!GrapeAccess.readable(level, below) || !BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.isAir(GrapeAccess.raw(level, below))) return null;
        return new Growth(below, GrapeAccess.defaultState(crop));
    }
    private void grow(Object level, Object pos, ImmutableBlockState state) {
        Growth next = growth(level, pos, state);
        if (next != null) {
            if (LocationUtils.fromBlockPos(next.pos).equals(LocationUtils.fromBlockPos(pos))) GrapeAccess.grow(level, pos, next.state);
            else GrapeAccess.spread(level, pos, next.pos, next.state);
        }
    }
    @Override public void randomTick(Object block, Object[] args) {
        var state = BlockStateUtils.getOptionalCustomBlockState(args[0]).orElse(null);
        if (planted && state != null && GrapeAccess.randomDouble(args[3]) < CropSettings.of(state).chance(climate.chance(GrapeAccess.temperature(args[1], args[2])))) grow(args[1], args[2], state);
    }
    @Override public boolean isValidBonemealTarget(Object block, Object[] args) {
        if (!CropSettings.of(blockDefinition).boneMeal()) return false;
        var state = BlockStateUtils.getOptionalCustomBlockState(args[2]).orElse(null);
        return state != null && growth(args[0], args[1], state) != null;
    }
    @Override public boolean isBonemealSuccess(Object block, Object[] args) { return true; }
    @Override public void performBonemeal(Object block, Object[] args) {
        if (!CropSettings.of(blockDefinition).boneMeal()) return;
        var state = BlockStateUtils.getOptionalCustomBlockState(args[3]).orElse(null);
        if (state != null) grow(args[0], args[2], state);
    }
    @Override public InteractionResult useOnBlock(UseOnContext context, ImmutableBlockState state) {
        var player = GrapeAccess.player(context); if (player == null) return InteractionResult.FAIL;
        Object level = context.getLevel().minecraftWorld(), pos = LocationUtils.toBlockPos(context.getClickedPos());
        ItemStack held = player.getInventory().getItem(GrapeAccess.slot(context));
        if (planted) {
            if (GrapeAccess.shears(context)) {
                if (!CropSettings.of(state).hand()) return InteractionResult.PASS;
                var bare = GrapeAccess.defaultState(Key.of("kaleidoscope_tavern:trellis"));
                bare = bare.with(bare.<String>getProperty("type"), trellisType(state).id()).with(bare.<Boolean>getProperty("waterlogged"), state.get(waterloggedProperty));
                GrapeAccess.shear(context, state, bare, CropLoot.adjust(state, false, List.of(GrapeAccess.item("kaleidoscope_tavern:grapevine", 1))), "minecraft:block.beehive.shear");
                return InteractionResult.SUCCESS_AND_CANCEL;
            }
            if (held.getType() == Material.BONE_MEAL && CropSettings.of(state).boneMeal() && growth(level, pos, state) != null) { context.getPlayer().swingHand(context.getHand()); return InteractionResult.SUCCESS; }
            return InteractionResult.PASS;
        }
        boolean wax = state.get(waxed);
        if (wax && org.bukkit.Tag.ITEMS_AXES.isTagged(held.getType()) || !wax && held.getType() == Material.HONEYCOMB) {
            if (player.getGameMode() == GameMode.ADVENTURE) return InteractionResult.FAIL;
            if (GrapeAccess.set(level, pos, state.with(waxed, !wax))) {
                if (!wax) Items.consume(player, held);
                else if (player.getGameMode() != GameMode.CREATIVE) player.damageItemStack(GrapeAccess.slot(context), 1);
                player.getWorld().playSound(player.getLocation(), wax ? "minecraft:item.axe.wax_off" : "minecraft:item.honeycomb.wax_on", 1, 1);
                LevelAccessorProxy.INSTANCE.levelEvent(level, wax ? 3004 : 3003, pos, 0);
            }
            return InteractionResult.SUCCESS_AND_CANCEL;
        }
        if (!Items.id(held).equals("kaleidoscope_tavern:grapevine") || !state.get(type).equals("single")) return InteractionResult.PASS;
        Object below = LocationUtils.below(pos); if (!GrapeAccess.readable(level, below)) return InteractionResult.FAIL;
        Object ground = GrapeAccess.raw(level, below);
        Key groundId = BlockStateUtils.getBlockOwnerIdFromState(ground);
        for (Planting rule : planting) if (matchesSoil(rule, ground, groundId)) {
            if (!CropSettings.of(rule.trellis).planting()) return InteractionResult.FAIL;
            var planted = GrapeAccess.defaultState(rule.trellis);
            planted = planted.with(planted.<Boolean>getProperty("waterlogged"), state.get(waterloggedProperty));
            var target = CraftBlockProxy.INSTANCE.at(level, pos); ItemStack original = held.clone();
            if (!net.momirealms.craftengine.bukkit.plugin.BukkitCraftEngine.instance().antiGriefProvider()
                    .test(player, net.momirealms.craftengine.libraries.antigrieflib.Flag.PLACE, target.getLocation())) return InteractionResult.FAIL;
            var event = new CustomBlockPlaceEvent(player, target.getLocation(), planted, target, context.getHand());
            if (event.callEvent() && Bukkit.isOwnedByCurrentRegion(player) && player.getWorld() == target.getWorld()
                    && GrapeAccess.state(level, pos) == state && original.equals(player.getInventory().getItem(GrapeAccess.slot(context)))
                    && GrapeAccess.set(level, pos, planted)) {
                Items.consume(player, held);
                player.getWorld().playSound(target.getLocation(), "minecraft:item.crop.plant", 1, 1);
            }
            break;
        }
        return InteractionResult.SUCCESS_AND_CANCEL;
    }

    private static boolean matchesSoil(Planting rule, Object ground, Key groundId) {
        if (rule.blocks.contains(groundId)) return true;
        for (int i = 0; i < rule.tags.size(); i++) {
            Object tag = rule.tags.get(i);
            if (BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.is$1(ground, tag)) return true;
            // Paper 1.21.1 lacks DATAPACK_DISCOVERY; fall back to the built-in soil whitelist when the tag is unloaded.
            if (CAN_GROW_GRAPE_TAG.equals(rule.tagKeys.get(i))
                    && DEFAULT_GRAPE_SOILS.contains(groundId)
                    && !BlockBehaviourProxy.BlockStateBaseProxy.INSTANCE.is$1(DIRT_STATE, tag)) {
                return true;
            }
        }
        return false;
    }
}
