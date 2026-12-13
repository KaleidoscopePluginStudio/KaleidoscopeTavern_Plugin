package ict.minesunshineone.tavern.item;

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
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.kaleidoscope.lib.effect.EffectHud;
import net.kaleidoscope.lib.hud.BlockHudProvider;
import net.kaleidoscope.lib.hud.BlockHudAccess;
import net.kaleidoscope.lib.hud.BlockHudSnapshot;
import net.momirealms.craftengine.bukkit.api.CraftEngineBlocks;
import net.momirealms.craftengine.core.block.ImmutableBlockState;
import net.momirealms.craftengine.core.block.entity.BlockEntity;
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
        World world = block.getWorld();
        BlockHudAccess access = BlockHudAccess.target(player, block);
        if (access == null) return null;
        BlockPos pos = new BlockPos(block.getX(), block.getY(), block.getZ());
        BlockEntity entity = access.entity();
        if (entity == null) {
            ImmutableBlockState state = CraftEngineBlocks.getCustomBlockState(block);
            if (state != null && state.behavior().getFirst(BarrelBehavior.class) != null) {
                BarrelController barrel = resolveBarrelRoot(player, world, pos, state);
                if (barrel != null) {
                    return buildBarrel(player, barrel);
                }
            }
            return null;
        }

        BarrelController barrel = entity.controller.get(BarrelController.class, 0);
        if (barrel != null) {
            return buildBarrel(player, barrel);
        }
        if (entity.controller.get(BarrelPartController.class, 0) != null) {
            BarrelController root = resolveBarrelRoot(player, world, pos, entity.blockState);
            return root == null ? null : buildBarrel(player, root);
        }
        PressingTubController tub = entity.controller.get(PressingTubController.class, 0);
        if (tub != null) {
            return buildPressingTub(player, tub);
        }
        ShakerController shaker = entity.controller.get(ShakerController.class, 0);
        if (shaker != null) {
            return buildShaker(player, shaker);
        }
        TapController tap = entity.controller.get(TapController.class, 0);
        if (tap != null) {
            return buildTap(player, world, entity, tap);
        }
        BarCabinetController barCabinet = entity.controller.get(BarCabinetController.class, 0);
        if (barCabinet != null) {
            return buildStorage(player, entity.blockState, "酒柜", barCabinet.storedItems(), barCabinet.capacity());
        }
        BottleStorageController bottleStorage = entity.controller.get(BottleStorageController.class, 0);
        if (bottleStorage != null) {
            String fallback = switch (bottleStorage.kind()) {
                case CELLAR -> "窖藏酒柜";
                case TILTED -> "倾斜酒架";
                case CIRCULAR -> "圆周酒架";
                case HOLDER -> "单体酒架";
            };
            return buildStorage(player, entity.blockState, fallback, bottleStorage.storedItems(), bottleStorage.capacity());
        }
        GlasswareHolderController glasswareHolder = entity.controller.get(GlasswareHolderController.class, 0);
        if (glasswareHolder != null) {
            return buildStorage(player, entity.blockState, "酒杯架", glasswareHolder.storedItems(), glasswareHolder.capacity());
        }
        return null;
    }

    private static BarrelController resolveBarrelRoot(Player player, World world, BlockPos pos, ImmutableBlockState state) {
        if (state == null) {
            return null;
        }
        BlockPos root = BarrelBehavior.origin(world, pos, state);
        BlockEntity rootEntity = BlockHudAccess.secondary(player, world, root);
        return rootEntity == null || !BarrelBehavior.root(rootEntity.blockState) ? null
                : rootEntity.controller.get(BarrelController.class, 0);
    }

    private BlockHudSnapshot buildBarrel(Player player, BarrelController barrel) {
        boolean zh = isChinese(player);
        BlockHudSnapshot.Builder builder = BlockHudSnapshot.builder(
                        BlockHudSnapshot.tr("block.kaleidoscope_tavern.barrel", "酒桶"))
                .accentColor(BARREL_ACCENT);

        if (barrel.isBrewing()) {
            int quality = Math.max(1, Math.min(6, barrel.quality()));
            String tierText = BlockHudSnapshot.tr("message.kaleidoscope_tavern.barrel.brew_level." + quality, tierFallback(quality));
            builder.subtitle(tierText);
            List<ItemStack> results = barrel.results();
            if (!results.isEmpty()) {
                ItemStack out = results.getFirst();
                builder.item(player, out, out.getAmount());
            }
            if (quality >= 6) {
                builder.bar(
                        BlockHudSnapshot.tr("jade.plugin_kaleidoscope_tavern.barrel.max_level", "最大品质"),
                        1.0f,
                        GOLD_COLOR,
                        "Lv.6 / 6");
                builder.line(
                        BlockHudSnapshot.tr("jade.plugin_kaleidoscope_tavern.barrel.max_level", "最大品质"),
                        GOLD_COLOR);
            } else {
                int stageTotal = Math.max(1, barrel.unitTime() * quality);
                int remaining = Math.max(0, barrel.remainingTicks());
                float progress = 1.0f - Math.min(1.0f, (float) remaining / stageTotal);
                builder.bar(
                        (zh ? "酿造品质 Lv." : "Level ") + quality + " / 6",
                        progress,
                        BARREL_ACCENT,
                        DrinkTooltipText.duration(remaining));
            }
            return builder.build();
        }

        builder.subtitle(BlockHudSnapshot.tr("message.kaleidoscope_tavern.barrel.not_brewing", "酿造尚未开始！"));
        int fluidAmount = barrel.fluidAmount();
        String fluidId = barrel.fluid();
        String fluidLabel = fluidAmount > 0 && !fluidId.isEmpty()
                ? fluidLabel(fluidId)
                : (zh ? "液体" : "Fluid");
        builder.bar(
                fluidLabel,
                (float) fluidAmount / BarrelController.CAPACITY,
                fluidAmount > 0 ? fluidColor(fluidId) : BARREL_ACCENT,
                fluidAmount + " / " + BarrelController.CAPACITY + " mB");

        for (ItemStack input : barrel.contents()) {
            builder.item(player, input, input.getAmount());
        }

        String lidState = barrel.isOpen()
                ? (zh ? "开盖 · 可投料" : "Open · Ready for ingredients")
                : (zh ? "关盖" : "Closed");
        builder.line(lidState, MUTED_COLOR);
        return builder.build();
    }

    private BlockHudSnapshot buildPressingTub(Player player, PressingTubController tub) {
        boolean zh = isChinese(player);
        String fluidId = tub.fluid();
        int fluidAmount = tub.fluidAmount();
        int accent = fluidAmount > 0 ? fluidColor(fluidId) : 0xFF9C5BD4;

        BlockHudSnapshot.Builder builder = BlockHudSnapshot.builder(
                        BlockHudSnapshot.tr("block.kaleidoscope_tavern.pressing_tub", "果盆"))
                .accentColor(accent);

        List<ItemStack> inputs = tub.contents();
        for (ItemStack item : inputs) {
            builder.item(player, item, item.getAmount());
        }

        String barLabel = fluidAmount > 0 && !fluidId.isEmpty()
                ? fluidLabel(fluidId)
                : (zh ? "压榨进度" : "Pressing");
        builder.bar(barLabel, fluidAmount / 1000.0f, accent, fluidAmount + " / 1000 mB");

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
            builder.item(player, pending, pending.getAmount());
            return builder.build();
        }

        List<ItemStack> ingredients = shaker.contents();
        for (ItemStack ingredient : ingredients) {
            int color = this.plugin.resolveShakerIngredientColor(ingredient);
            if (color >= 0) {
                builder.spriteItem(RHOMBUS_SPRITE, 0xFF000000 | (color & 0xFFFFFF), 0);
            } else {
                builder.gridItem(player, ingredient, ingredient.getAmount());
            }
        }

        if (ingredients.isEmpty()) {
            builder.subtitle(zh ? "空" : "Empty");
        } else if (ingredients.size() >= 3) {
            builder.subtitle(zh ? "已装满 · 拿起长按右键摇制" : "Full · Pick up and hold right-click");
        }
        builder.bar(
                zh ? "原料" : "Ingredients",
                ingredients.size() / 3.0f,
                ingredients.size() >= 3 ? READY_COLOR : 0xFF7AD7F0,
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
        boolean zh = isChinese(player);
        BlockHudSnapshot.Builder builder = BlockHudSnapshot.builder(
                        BlockHudSnapshot.tr("block.kaleidoscope_tavern.tap", "龙头"))
                .accentColor(TAP_ACCENT);

        if (barrel != null) {
            if (barrel.isBrewing()) {
                int quality = Math.max(1, Math.min(6, barrel.quality()));
                builder.subtitle(BlockHudSnapshot.tr("message.kaleidoscope_tavern.barrel.brew_level." + quality, tierFallback(quality)));
                List<ItemStack> results = barrel.results();
                if (!results.isEmpty()) {
                    ItemStack out = results.getFirst();
                    builder.item(player, out, out.getAmount());
                }
            } else {
                builder.subtitle(BlockHudSnapshot.tr("message.kaleidoscope_tavern.barrel.not_brewing", "酿造尚未开始！"));
            }
        }

        for (ItemStack pending : tap.results()) {
            builder.item(player, pending, pending.getAmount());
        }

        if (tap.isOpen()) {
            int elapsed = Math.max(0, Math.min(TapController.EXTRACTION_TICKS, tap.elapsedTicks()));
            builder.bar(
                    zh ? "取液中" : "Extracting",
                    (float) elapsed / TapController.EXTRACTION_TICKS,
                    0xFF56C8E8,
                    elapsed + " / " + TapController.EXTRACTION_TICKS);
        } else if (barrel == null && tap.results().isEmpty()) {
            builder.subtitle(zh ? "关闭" : "Closed");
        }
        return builder.build();
    }

    private BlockHudSnapshot buildStorage(Player player, ImmutableBlockState state, String fallbackName,
                                          List<ItemStack> stored, int capacity) {
        boolean zh = isChinese(player);
        Key id = state.owner().value().id();
        String title = BlockHudSnapshot.tr("block." + id.namespace() + "." + id.value(), fallbackName);
        BlockHudSnapshot.Builder builder = BlockHudSnapshot.builder(title)
                .accentColor(RACK_ACCENT)
                .bottomCounter(stored.size() + " / " + capacity);

        if (stored.isEmpty()) {
            builder.subtitle(zh ? "空" : "Empty");
            return builder.build();
        }

        List<ItemStack> merged = aggregateItems(stored);
        for (ItemStack stack : merged) {
            builder.item(player, stack, stack.getAmount());
        }
        return builder.build();
    }

    private static List<ItemStack> aggregateItems(List<ItemStack> items) {
        List<ItemStack> merged = new ArrayList<>();
        for (ItemStack item : items) {
            if (item == null || item.isEmpty()) {
                continue;
            }
            boolean found = false;
            for (ItemStack existing : merged) {
                if (existing.isSimilar(item)) {
                    existing.setAmount(existing.getAmount() + item.getAmount());
                    found = true;
                    break;
                }
            }
            if (!found) {
                merged.add(item.clone());
            }
        }
        return merged;
    }

    private static String fluidLabel(String fluidId) {
        if (fluidId == null || fluidId.isEmpty()) {
            return "";
        }
        return switch (fluidId) {
            case "minecraft:water" -> BlockHudSnapshot.tr("block.minecraft.water", "水");
            case "minecraft:lava" -> BlockHudSnapshot.tr("block.minecraft.lava", "熔岩");
            case "minecraft:milk" -> BlockHudSnapshot.tr("item.minecraft.milk_bucket", "奶");
            default -> {
                int colon = fluidId.indexOf(':');
                String ns = colon >= 0 ? fluidId.substring(0, colon) : "minecraft";
                String path = colon >= 0 ? fluidId.substring(colon + 1) : fluidId;
                yield BlockHudSnapshot.tr("block." + ns + "." + path, EffectHud.humanize(path));
            }
        };
    }

    private static int fluidColor(String fluidId) {
        if (fluidId == null || fluidId.isEmpty()) {
            return BARREL_ACCENT;
        }
        return switch (fluidId) {
            case "kaleidoscope_tavern:grape_juice" -> 0xFF9B4FD6;
            case "kaleidoscope_tavern:ice_grape_juice" -> 0xFF5CA8E8;
            case "kaleidoscope_tavern:gold_grape_juice" -> 0xFFE8B838;
            case "kaleidoscope_tavern:green_grape_juice" -> 0xFF6CC452;
            case "kaleidoscope_tavern:sweet_berries_juice" -> 0xFFD43B4A;
            case "kaleidoscope_tavern:glow_berries_juice" -> 0xFFF2B63D;
            case "kaleidoscope_tavern:watermelon_juice" -> 0xFFE85A6A;
            case "minecraft:water" -> 0xFF3F76E4;
            case "minecraft:lava" -> 0xFFE05A2B;
            case "minecraft:milk" -> 0xFFF4F4F0;
            default -> BARREL_ACCENT;
        };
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

    private static boolean isChinese(Player player) {
        Locale locale = player == null ? null : player.locale();
        return locale == null || "zh".equalsIgnoreCase(locale.getLanguage());
    }
}
