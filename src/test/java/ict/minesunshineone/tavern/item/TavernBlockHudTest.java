package ict.minesunshineone.tavern.item;

import ict.minesunshineone.tavern.block.entity.BarrelPartController;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.kaleidoscope.lib.hud.BlockHudSnapshot;
import net.momirealms.craftengine.core.block.entity.BlockEntityController;
import org.bukkit.inventory.ItemStack;

/** Standalone JVM contracts; no Bukkit server or real inventories needed. */
public final class TavernBlockHudTest {
    public static void main(String[] args) {
        fluids();
        storage();
        controllers();
    }

    private static void fluids() {
        checkFluid("minecraft:water", "@tr:block.minecraft.water|水", 0xFF3F76E4);
        checkFluid("minecraft:lava", "@tr:block.minecraft.lava|熔岩", 0xFFE05A2B);
        checkFluid("minecraft:milk", "@tr:item.minecraft.milk_bucket|奶", 0xFFF4F4F0);
        checkJuice("grape_juice", "Grape Juice", 0xFF9B4FD6);
        checkJuice("ice_grape_juice", "Ice Grape Juice", 0xFF5CA8E8);
        checkJuice("gold_grape_juice", "Gold Grape Juice", 0xFFE8B838);
        checkJuice("green_grape_juice", "Green Grape Juice", 0xFF6CC452);
        checkJuice("sweet_berries_juice", "Sweet Berries Juice", 0xFFD43B4A);
        checkJuice("glow_berries_juice", "Glow Berries Juice", 0xFFF2B63D);
        checkJuice("watermelon_juice", "Watermelon Juice", 0xFFE85A6A);
        checkFluid("example:berry/blend", "@tr:block.example.berry/blend|Berry Blend", 42);
        checkFluid("water", "@tr:block.minecraft.water|Water", 42);
        checkFluid(":juice", "@tr:block..juice|Juice", 42);
        checkFluid("", "Pressing", 42);
        checkFluid(null, "Pressing", 42);
        var builder = BlockHudSnapshot.builder("barrel");
        TavernHudSupport.fluid("minecraft:water", "Fluid", 0).bar(builder, 1000, 4000);
        var bar = builder.build().bars().getFirst();
        check(bar.progress() == 0.25f && bar.valueText().equals("1000 / 4000 mB")
                && bar.fillColor() == 0xFF3F76E4 && bar.label().equals("@tr:block.minecraft.water|水"), "fluid bar");
    }

    private static void checkJuice(String id, String fallback, int color) {
        checkFluid("kaleidoscope_tavern:" + id, "@tr:block.kaleidoscope_tavern." + id + "|" + fallback, color);
    }

    private static void checkFluid(String id, String label, int color) {
        var fluid = TavernHudSupport.fluid(id, "Pressing", 42);
        check(fluid.color() == color && fluid.label().equals(label), "fluid " + id);
    }

    private static void storage() {
        var first = new Stack(1, 64);
        var other = new Stack(2, 3);
        var snapshot = Arrays.<ItemStack>asList(null, first, other, new Stack(1, 2), new Stack(2, 0), new Stack(2, 4));
        List<ItemStack> items = new ArrayList<>();
        List<Integer> counts = new ArrayList<>();
        TavernBlockHud.aggregateItems(snapshot, (stack, count) -> {
            items.add(stack);
            counts.add(count);
        });
        check(items.size() == 2 && items.get(0) == first && items.get(1) == other, "first seen order");
        check(counts.equals(List.of(66, 7)), "display totals without stack size limit");
        TavernBlockHud.aggregateItems(List.of(), (stack, count) -> { throw new AssertionError("empty storage"); });
    }

    private static void controllers() {
        var unrelated = new BlockEntityController(null) { };
        var first = new BarrelPartController(null, null);
        var second = new BarrelPartController(null, null);
        check(TavernBlockHud.hudController(first) == first, "single controller");
        var dual = BlockEntityController.createFromList(null, List.of(unrelated, first));
        check(TavernBlockHud.hudController(dual) == first, "second slot of a dual controller");
        var composite = BlockEntityController.createFromList(null, List.of(unrelated, first, second));
        check(TavernBlockHud.hudController(composite) == first, "first matching composite slot");
    }

    private static final class Stack extends ItemStack {
        private final int variant;
        private final int amount;

        Stack(int variant, int amount) {
            this.variant = variant;
            this.amount = amount;
        }

        @Override public boolean isEmpty() { return amount == 0; }
        @Override public int getAmount() { return amount; }
        @Override public boolean isSimilar(ItemStack other) { return other instanceof Stack stack && stack.variant == variant; }
        @Override public void setAmount(int amount) { throw new AssertionError("snapshot mutation"); }
        @Override public ItemStack clone() { throw new AssertionError("redundant clone"); }
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
