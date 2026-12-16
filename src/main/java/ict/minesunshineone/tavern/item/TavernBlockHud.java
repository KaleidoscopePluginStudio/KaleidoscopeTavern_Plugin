package ict.minesunshineone.tavern.item;

import static ict.minesunshineone.tavern.item.TavernHudSupport.isChinese;

import ict.minesunshineone.tavern.block.behavior.BarrelBehavior;
import ict.minesunshineone.tavern.block.entity.BarCabinetController;
import ict.minesunshineone.tavern.block.entity.BarrelController;
import ict.minesunshineone.tavern.block.entity.BarrelPartController;
import ict.minesunshineone.tavern.block.entity.BottleStorageController;
import ict.minesunshineone.tavern.block.entity.GlasswareHolderController;
import ict.minesunshineone.tavern.block.entity.PressingTubController;
import ict.minesunshineone.tavern.block.entity.ShakerController;
import ict.minesunshineone.tavern.block.entity.TapController;
import ict.minesunshineone.tavern.plugin.KaleidoscopeTavernPlugin;
import java.util.List;
import java.util.function.ObjIntConsumer;
import net.kaleidoscope.lib.hud.BlockHudAccess;
import net.kaleidoscope.lib.hud.BlockHudProvider;
import net.kaleidoscope.lib.hud.BlockHudSnapshot;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * Look-at Block HUD provider for Tavern workstations, taps, shakers, and bottle storage racks.
 */
public final class TavernBlockHud implements BlockHudProvider {
    private static final int BARREL_ACCENT = 0xFFD49A48;
    private static final int SHAKER_ACCENT = 0xFFC0C8D4;
    private static final int TAP_ACCENT = 0xFFB8864B;
    private static final int RACK_ACCENT = 0xFFC99B58;
    private static final int GOLD_COLOR = 0xFFFFD700;
    private static final int MUTED_COLOR = 0xFFA8A8A8;
    private static final int READY_COLOR = 0xFF6BE07B;
    private static final String RHOMBUS_SPRITE = "kaleidoscope_tavern:gui/rhombus";

    private final KaleidoscopeTavernPlugin plugin;

    public TavernBlockHud(KaleidoscopeTavernPlugin plugin) {
        this.plugin = plugin;
    }

    @Override
    public BlockHudSnapshot provide(Player player, Block block, BlockFace face, Location hitLocation) {
        if (player == null || block == null || !this.plugin.isEnabled()) {
            return null;
        }
        BlockHudAccess access = BlockHudAccess.target(player, block);
        if (access == null) return null;
        BlockEntity entity = access.entity();
        if (entity == null) {
            ImmutableBlockState state = CraftEngineBlocks.getCustomBlockState(block);
            if (!BarrelBehavior.isBarrel(state)) return null;
            BlockPos pos = new BlockPos(block.getX(), block.getY(), block.getZ());
            BarrelController root = resolveBarrelRoot(player, block.getWorld(), pos, state);
            return root == null ? null : buildBarrel(player, root);
        }

        BlockEntityController controller = hudController(entity.controller);
        if (controller instanceof BarrelController barrel) {
            return buildBarrel(player, barrel);
        }
        if (controller instanceof BarrelPartController part) {
            World world = block.getWorld();
            ImmutableBlockState state = entity.blockState;
            if (state == null) return null;
            // Prefer the block property just like BarrelBehavior.origin. For older parts use
            // the controller already in hand, falling back to the world search only if needed.
            var property = state.<Integer>getProperty("part");
            int index = property == null ? part.part() : state.get(property, 0);
            BlockPos origin = index >= 0 && !BarrelBehavior.root(state)
                    ? BarrelBehavior.originFromPart(entity.pos, index)
                    : BarrelBehavior.origin(world, entity.pos, state);
            BarrelController root = barrelAt(player, world, origin);
            return root == null ? null : buildBarrel(player, root);
        }
        if (controller instanceof PressingTubController tub) {
            return buildPressingTub(player, tub);
        }
        if (controller instanceof ShakerController shaker) {
            return buildShaker(player, shaker);
        }
        if (controller instanceof TapController tap) {
            return buildTap(player, block.getWorld(), entity, tap);
        }
        if (controller instanceof BarCabinetController barCabinet) {
            return buildStorage(player, entity.blockState, "酒柜", barCabinet.storedItems(), barCabinet.capacity());
        }
        if (controller instanceof BottleStorageController bottleStorage) {
            String fallback = switch (bottleStorage.kind()) {
                case CELLAR -> "窖藏酒柜";
                case TILTED -> "倾斜酒架";
                case CIRCULAR -> "圆周酒架";
                case HOLDER -> "单体酒架";
            };
            return buildStorage(player, entity.blockState, fallback, bottleStorage.storedItems(), bottleStorage.capacity());
        }
        if (controller instanceof GlasswareHolderController glasswareHolder) {
            return buildStorage(player, entity.blockState, "酒杯架", glasswareHolder.storedItems(), glasswareHolder.capacity());
        }
        return null;
    }

    // CE getAt indexes physical slots, whereas get(type, 0) rescans a composite for each type.
    // Keep the original type priority and first match within a type, regardless of slot order.
    static BlockEntityController hudController(BlockEntityController controllers) {
        BlockEntityController best = null;
        int priority = Integer.MAX_VALUE;
        for (int i = 0; ; i++) {
            BlockEntityController candidate = controllers.getAt(BlockEntityController.class, i);
            if (candidate == null) return best;
            if (candidate == controllers || candidate instanceof BarrelController) return candidate;
            int rank = switch (candidate) {
                case BarrelPartController ignored -> 1;
                case PressingTubController ignored -> 2;
                case ShakerController ignored -> 3;
                case TapController ignored -> 4;
                case BarCabinetController ignored -> 5;
                case BottleStorageController ignored -> 6;
                case GlasswareHolderController ignored -> 7;
                default -> Integer.MAX_VALUE;
            };
            if (rank < priority) {
                best = candidate;
                priority = rank;
            }
        }
    }

    private static BarrelController resolveBarrelRoot(Player player, World world, BlockPos pos, ImmutableBlockState state) {
        return state == null ? null : barrelAt(player, world, BarrelBehavior.origin(world, pos, state));
    }

    private static BarrelController barrelAt(Player player, World world, BlockPos root) {
        BlockEntity rootEntity = BlockHudAccess.secondary(player, world, root);
        return rootEntity == null || !BarrelBehavior.root(rootEntity.blockState) ? null
                : rootEntity.controller.get(BarrelController.class, 0);
    }

    private static int barrelSummary(BlockHudSnapshot.Builder builder, Player player, BarrelController barrel) {
        if (!barrel.isBrewing()) {
            builder.subtitle(BlockHudSnapshot.tr("message.kaleidoscope_tavern.barrel.not_brewing", "酿造尚未开始！"));
            return 0;
        }
        int quality = Math.max(1, Math.min(6, barrel.quality()));
        builder.subtitle(BlockHudSnapshot.tr("message.kaleidoscope_tavern.barrel.brew_level." + quality, tierFallback(quality)));
        List<ItemStack> results = barrel.results();
        if (!results.isEmpty()) builder.item(player, results.getFirst());
        return quality;
    }

    private BlockHudSnapshot buildBarrel(Player player, BarrelController barrel) {
        BlockHudSnapshot.Builder builder = BlockHudSnapshot.builder(
                        BlockHudSnapshot.tr("block.kaleidoscope_tavern.barrel", "酒桶"))
                .accentColor(BARREL_ACCENT);

        int quality = barrelSummary(builder, player, barrel);
        if (quality > 0) {
            if (quality >= barrel.maxQuality()) {
                String maxLevel = BlockHudSnapshot.tr("jade.plugin_kaleidoscope_tavern.barrel.max_level", "最大品质");
                builder.bar(maxLevel, 1.0f, GOLD_COLOR, "Lv." + quality + " / " + barrel.maxQuality());
                builder.line(maxLevel, GOLD_COLOR);
            } else {
                int stageTotal = Math.max(1, barrel.unitTime() * quality);
                int remaining = Math.max(0, barrel.remainingTicks());
                float progress = 1.0f - Math.min(1.0f, (float) remaining / stageTotal);
                builder.bar(
                        (isChinese(player) ? "酿造品质 Lv." : "Level ") + quality + " / " + barrel.maxQuality(),
                        progress,
                        BARREL_ACCENT,
                        DrinkTooltipText.duration(remaining));
            }
            return builder.build();
        }

        boolean zh = isChinese(player);
        int amount = barrel.fluidAmount();
        TavernHudSupport.fluid(amount > 0 ? barrel.fluid() : "", zh ? "液体" : "Fluid", BARREL_ACCENT)
                .bar(builder, amount, barrel.capacity());
        TavernHudSupport.items(builder, player, barrel.contents());

        String lidState = barrel.isOpen()
                ? (zh ? "开盖 · 可投料" : "Open · Ready for ingredients")
                : (zh ? "关盖" : "Closed");
        builder.line(lidState, MUTED_COLOR);
        return builder.build();
    }

    private BlockHudSnapshot buildPressingTub(Player player, PressingTubController tub) {
        boolean zh = isChinese(player);
        int fluidAmount = tub.fluidAmount();
        var fluid = TavernHudSupport.fluid(fluidAmount > 0 ? tub.fluid() : "", zh ? "压榨进度" : "Pressing",
                fluidAmount > 0 ? BARREL_ACCENT : 0xFF9C5BD4);
        BlockHudSnapshot.Builder builder = BlockHudSnapshot.builder(
                        BlockHudSnapshot.tr("block.kaleidoscope_tavern.pressing_tub", "果盆"))
                .accentColor(fluid.color());

        List<ItemStack> inputs = tub.contents();
        TavernHudSupport.items(builder, player, inputs);
        fluid.bar(builder, fluidAmount, 1000);

        if (fluidAmount >= 1000) {
            builder.line(zh ? "已满 · 空桶右键取汁" : "Full · Collect with empty bucket", READY_COLOR);
        } else if (tub.isTilted()) {
            builder.line(zh ? "倾斜放置 · 仅存储" : "Tilted · Storage only", MUTED_COLOR);
        } else if (!inputs.isEmpty()) {
            builder.line(zh ? "在果盆上跳跃压榨" : "Jump on tub to press", MUTED_COLOR);
        } else if (fluidAmount == 0) {
            builder.subtitle(zh ? "空" : "Empty");
        }
        return builder.build();
    }

    private BlockHudSnapshot buildShaker(Player player, ShakerController shaker) {
        boolean zh = isChinese(player);
        BlockHudSnapshot.Builder builder = BlockHudSnapshot.builder(
                        BlockHudSnapshot.tr("block.kaleidoscope_tavern.shaker", "雪克杯"))
                .accentColor(SHAKER_ACCENT);

        ItemStack pending = shaker.pendingResult();
        if (pending != null && !pending.isEmpty()) {
            builder.subtitle(zh ? "已调制 · 拿起倒入空酒杯" : "Mixed · Pick up to pour");
            builder.item(player, pending);
            return builder.build();
        }

        List<ItemStack> ingredients = shaker.contents();
        for (ItemStack ingredient : ingredients) {
            int color = this.plugin.resolveShakerIngredientColor(ingredient);
            if (color >= 0) {
                builder.spriteItem(RHOMBUS_SPRITE, 0xFF000000 | (color & 0xFFFFFF), 0);
            } else {
                builder.gridItem(player, ingredient);
            }
        }

        int minimum = plugin.brewingSettings().shaker().minimumIngredients();
        if (ingredients.isEmpty()) {
            builder.subtitle(zh ? "空" : "Empty");
        } else if (ingredients.size() >= 3) {
            builder.subtitle(zh ? "已装满 · 拿起长按右键摇制" : "Full · Pick up and hold right-click");
        } else if (ingredients.size() >= minimum) {
            builder.subtitle(zh ? "可摇制 · 仍可添加原料" : "Ready · More ingredients optional");
        }
        builder.bar(
                zh ? "原料" : "Ingredients",
                ingredients.size() / 3.0f,
                ingredients.size() >= minimum ? READY_COLOR : 0xFF7AD7F0,
                ingredients.size() + " / 3");
        return builder.build();
    }

    private BlockHudSnapshot buildTap(Player player, World world, BlockEntity entity, TapController tap) {
        // The tap may expose a barrel across a claim/chunk boundary. Authorize both the attached
        // part and its origin before asking the controller to validate the physical connection.
        var state = entity.blockState;
        Direction facing = state.get(state.<Direction>getProperty("facing"), Direction.NORTH);
        BlockPos source = entity.pos.relative(facing.opposite());
        Location at = new Location(world, source.x(), source.y(), source.z());
        if (!BlockHudAccess.canView(player, at)) return null;
        ImmutableBlockState attached = CraftEngineBlocks.getCustomBlockState(at.getBlock());
        BarrelController barrel = null;
        if (BarrelBehavior.isBarrel(attached)) {
            barrel = resolveBarrelRoot(player, world, source, attached);
            if (barrel == null || !entity.isValid() || state != entity.blockState || tap.attachedBarrel() != barrel) return null;
        }
        BlockHudSnapshot.Builder builder = BlockHudSnapshot.builder(
                        BlockHudSnapshot.tr("block.kaleidoscope_tavern.tap", "龙头"))
                .accentColor(TAP_ACCENT);

        if (barrel != null) barrelSummary(builder, player, barrel);
        List<ItemStack> pending = tap.results();
        TavernHudSupport.items(builder, player, pending);

        if (tap.isOpen()) {
            int elapsed = Math.max(0, Math.min(TapController.EXTRACTION_TICKS, tap.elapsedTicks()));
            builder.bar(
                    isChinese(player) ? "取液中" : "Extracting",
                    (float) elapsed / TapController.EXTRACTION_TICKS,
                    0xFF56C8E8,
                    elapsed + " / " + TapController.EXTRACTION_TICKS);
        } else if (barrel == null && pending.isEmpty()) {
            builder.subtitle(isChinese(player) ? "关闭" : "Closed");
        }
        return builder.build();
    }

    private BlockHudSnapshot buildStorage(Player player, ImmutableBlockState state, String fallbackName,
                                          List<ItemStack> stored, int capacity) {
        Key id = state.owner().value().id();
        String title = BlockHudSnapshot.tr("block." + id.namespace() + "." + id.value(), fallbackName);
        BlockHudSnapshot.Builder builder = BlockHudSnapshot.builder(title)
                .accentColor(RACK_ACCENT)
                .bottomCounter(stored.size() + " / " + capacity);

        if (stored.isEmpty()) {
            builder.subtitle(isChinese(player) ? "空" : "Empty");
        } else if (stored.size() == 1) {
            builder.item(player, stored.getFirst());
        } else {
            aggregateItems(stored, (item, count) -> builder.item(player, item, count));
        }
        return builder.build();
    }

    // storedItems() already provided a detached snapshot. Only the displayed count changes;
    // keep the first stack in slot order and never clone or mutate its components or amount.
    static void aggregateItems(List<ItemStack> stored, ObjIntConsumer<ItemStack> emit) {
        int size = stored.size();
        int[] counts = new int[size];
        for (int i = 0; i < size; i++) {
            ItemStack item = stored.get(i);
            if (item == null || item.isEmpty()) continue;
            int first = 0;
            while (first < i && (counts[first] == 0 || !stored.get(first).isSimilar(item))) first++;
            counts[first] += item.getAmount();
        }
        for (int i = 0; i < size; i++) {
            if (counts[i] > 0) emit.accept(stored.get(i), counts[i]);
        }
    }

    private static String tierFallback(int quality) {
        return switch (quality) {
            case 1 -> "难以下咽";
            case 2 -> "劣质";
            case 3 -> "普通";
            case 4 -> "优质";
            case 5 -> "精酿";
            default -> "典藏";
        };
    }
}
