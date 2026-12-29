package ict.minesunshineone.tavern.item;

import net.kaleidoscope.lib.item.Items;
import ict.minesunshineone.tavern.plugin.KaleidoscopeTavernPlugin;
import net.momirealms.craftengine.bukkit.api.BukkitAdaptor;
import net.momirealms.craftengine.bukkit.util.InteractUtils;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.entity.player.InteractionHand;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.*;
import net.momirealms.craftengine.core.world.context.UseOnContext;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.Material;
import org.bukkit.Tag;
import org.bukkit.block.data.Levelled;
import org.bukkit.event.*;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.EquipmentSlot;
import org.bukkit.inventory.meta.PotionMeta;
import org.bukkit.potion.PotionType;

/** Vanilla bottles have no CE item behavior. Mirror CE’s block-first dispatch for them. */
public final class VanillaBottleListener implements Listener {
    private final KaleidoscopeTavernPlugin plugin;
    public VanillaBottleListener(KaleidoscopeTavernPlugin plugin) { this.plugin = plugin; }
    @EventHandler(priority = EventPriority.HIGHEST)
    public void place(PlayerInteractEvent event) {
        if (event.getAction() != Action.RIGHT_CLICK_BLOCK || event.getClickedBlock() == null || event.getHand() == null
                || !event.hasItem() || !Bukkit.isOwnedByCurrentRegion(event.getPlayer()) || event.getPlayer().getGameMode() == GameMode.SPECTATOR
                || event.useItemInHand() == Event.Result.DENY || event.useInteractedBlock() == Event.Result.DENY) return;
        var player = event.getPlayer();
        switch (event.getMaterial()) {
            case POTION, HONEY_BOTTLE, DRAGON_BREATH, EXPERIENCE_BOTTLE -> { }
            default -> { return; }
        }
        var stack = event.getHand() == EquipmentSlot.HAND ? player.getInventory().getItemInMainHand() : player.getInventory().getItemInOffHand();
        String id = Items.id(stack);
        boolean water = id.equals("minecraft:potion") && stack.getItemMeta() instanceof PotionMeta potion && (potion.getBasePotionType() == null || potion.getBasePotionType() == PotionType.WATER);
        String block = VanillaBottleRules.block(id, water);
        if (block == null || !plugin.getConfig().getBoolean("vanilla-bottle-placement." + block, true)) return;
        var adapter = BukkitAdaptor.adapt(player);
        if (adapter == null || adapter.hasInteractionInThisTick() || adapter.isSimulatingInteraction()) return;
        var clicked = event.getClickedBlock();
        if (!Bukkit.isOwnedByCurrentRegion(clicked.getLocation())) return;
        var point = event.getInteractionPoint();
        if (point == null) point = clicked.getLocation().add(.5, .5, .5);
        var hit = new BlockHitResult(new Vec3d(point.getX(), point.getY(), point.getZ()), Direction.valueOf(event.getBlockFace().name()),
                new BlockPos(clicked.getX(), clicked.getY(), clicked.getZ()), false);
        var item = ItemStackUtils.wrap(stack);
        var data = clicked.getBlockData();
        if (!adapter.isSecondaryUseActive() && InteractUtils.isInteractable(player, data, hit, item)) return;
        // CE's general interaction table does not cover pouring water or making mud.
        if (water && ((event.getBlockFace() != org.bukkit.block.BlockFace.DOWN && Tag.CONVERTABLE_TO_MUD.isTagged(data.getMaterial()))
                || (!adapter.isSecondaryUseActive() && (data.getMaterial() == Material.CAULDRON
                || data.getMaterial() == Material.WATER_CAULDRON && data instanceof Levelled fill && fill.getLevel() < fill.getMaximumLevel())))) return;
        var hand = event.getHand() == EquipmentSlot.HAND ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        if (new DrinkItemBehavior(Key.of("kaleidoscope_tavern:" + block), false).useOnBlock(new UseOnContext(adapter, hand, item, hit)).success()) {
            adapter.updateLastSuccessfulInteractionTick(adapter.gameTicks());
            event.setCancelled(true);
        }
    }
}
