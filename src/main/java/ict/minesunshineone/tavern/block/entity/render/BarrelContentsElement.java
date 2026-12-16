package ict.minesunshineone.tavern.block.entity.render;

import net.kaleidoscope.lib.block.ItemDisplaySlots;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;

public final class BarrelContentsElement {
    private record Ingredient(Item item, int count, int slot) { }
    public final ItemDisplaySlots display;
    private final long seed;
    private List<Ingredient> ingredients = List.of();
    private Item fluid;
    private int amount, capacity;
    private boolean visible;
    public BarrelContentsElement(Plugin plugin, BlockPos pos) {
        display = ItemDisplaySlots.builder(plugin, pos, 13)
                .interpolationTicks(5)
                .viewRange(0.45f)
                .cullingBounds(3.2f, 3.2f)
                .build();
        seed = pos.asLong();
    }
    public boolean rebuild(List<ItemStack> inputs, String fluidId, int amount, boolean visible) {
        return rebuild(inputs, fluidId, amount, 4000, visible);
    }
    public boolean rebuild(List<ItemStack> inputs, String fluidId, int amount, int capacity, boolean visible) {
        this.capacity = capacity;
        this.visible = visible;
        List<Ingredient> next = new ArrayList<>();
        for (int index = 0; index < inputs.size(); index++) {
            ItemStack input = inputs.get(index);
            if (!input.isEmpty()) next.add(new Ingredient(ItemStackUtils.wrap(input.asOne()), input.getAmount(), index));
        }
        ingredients = List.copyOf(next);
        this.amount = amount;
        fluid = amount > 0 ? Item.byId(Key.of("show:kaleidoscope_tavern/fluid/" + fluidId.replace(':', '/'))) : null;
        return amount == 0 || fluid != null;
    }
    public boolean animates() { return visible && !ingredients.isEmpty(); }
    public void animate(float time) {
        if (!visible) { display.publish(List.of()); return; }
        List<ItemDisplaySlots.Draw> frame = new ArrayList<>();
        frame.add(fluid == null ? null : new ItemDisplaySlots.Draw(new ItemDisplaySlots.Appearance(fluid, new Vector3f(1), new Quaternionf(), (byte) 0, -1),
                new Vector3f(0, BarrelContentsLayout.fluidHeight(amount, capacity), 0)));
        int globalIndex = 0;
        for (Ingredient ingredient : ingredients) {
            for (int count = 0; count < BarrelContentsLayout.copies(ingredient.count); count++) {
                BarrelContentsLayout.Pose pose = BarrelContentsLayout.pose(seed, globalIndex++, ingredient.slot, time);
                Quaternionf rotation = new Quaternionf().rotateX((float) -Math.PI / 2).rotateY(pose.yRotation()).rotateZ(pose.zRotation());
                frame.add(new ItemDisplaySlots.Draw(new ItemDisplaySlots.Appearance(ingredient.item, new Vector3f(0.5f), rotation, (byte) 8, -1), new Vector3f(pose.x(), pose.y(), pose.z())));
            }
        }
        display.publish(frame);
    }
}
