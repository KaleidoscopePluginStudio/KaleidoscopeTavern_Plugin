package ict.minesunshineone.tavern.block.entity.render;

import java.util.ArrayList;
import java.util.List;
import net.kaleidoscope.lib.block.ItemDisplaySlots;
import net.momirealms.craftengine.bukkit.util.ItemStackUtils;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Direction;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class PressingTubContents {
    private static final int MAX_INGREDIENT_DISPLAYS = 12;
    public final ItemDisplaySlots display;
    private final long seed;

    public PressingTubContents(Plugin plugin, BlockPos pos) {
        this.display = ItemDisplaySlots.builder(plugin, pos, MAX_INGREDIENT_DISPLAYS + 1)
                .viewRange(0.4f)
                .cullingBounds(1.2f, 1.2f)
                .build();
        this.seed = pos.asLong();
    }

    /** Maps stack count (0..64) to tiered representative display count (0..12) to avoid 65-entity storms. */
    static int representativeCount(int amount) {
        if (amount <= 0) {
            return 0;
        }
        if (amount == 1) {
            return 1;
        }
        if (amount <= 4) {
            return 2;
        }
        if (amount <= 8) {
            return 4;
        }
        if (amount <= 16) {
            return 6;
        }
        if (amount <= 32) {
            return 8;
        }
        if (amount <= 48) {
            return 10;
        }
        return MAX_INGREDIENT_DISPLAYS;
    }

    public void rebuild(ItemStack stack, String fluid, int amount, Direction facing, boolean tilted) {
        List<ItemDisplaySlots.Draw> frame = new ArrayList<>(MAX_INGREDIENT_DISPLAYS + 1);
        Item plane = amount > 0 ? Item.byId(Key.of("show:kaleidoscope_tavern/pressing_fluid/" + fluid.replace(':', '/'))) : null;
        frame.add(plane == null ? null : new ItemDisplaySlots.Draw(
                new ItemDisplaySlots.Appearance(plane, new Vector3f(1), new Quaternionf(), (byte) 0, -1),
                new Vector3f(0, PressingTubLayout.fluidHeight(amount) - 0.5f, 0)));
        Matrix4f transform = new Matrix4f();
        if (tilted) {
            int direction = switch (facing) {
                case NORTH -> 2;
                case WEST -> 1;
                case EAST -> 3;
                default -> 0;
            };
            boolean xAxis = facing == Direction.EAST || facing == Direction.WEST;
            transform.translate(0.5f, 0, 0.5f)
                    .rotateY((float) Math.toRadians(-(180 - direction * 90)))
                    .translate(-0.5f, 0, -0.5f)
                    .rotateX((float) (xAxis ? Math.PI / 4 : -Math.PI / 4))
                    .translate(0, xAxis ? 0.5f : -0.25f, xAxis ? -0.5f : 0.25f);
        }
        if (stack != null && !stack.isEmpty()) {
            Item item = ItemStackUtils.wrap(stack.asOne());
            int actualCount = Math.min(64, stack.getAmount());
            int visibleCount = representativeCount(actualCount);
            float scale = actualCount >= 16 ? 0.6f : 0.5f;
            for (int index = 0; index < visibleCount; index++) {
                int sampleIndex = visibleCount == 1 ? 0 : (index * (actualCount - 1)) / (visibleCount - 1);
                PressingTubLayout.Pose pose = PressingTubLayout.ingredient(this.seed, sampleIndex, actualCount);
                Vector3f position = transform.transformPosition(new Vector3f(pose.x(), pose.y(), pose.z())).sub(0.5f, 0.5f, 0.5f);
                Quaternionf rotation = transform.getNormalizedRotation(new Quaternionf())
                        .rotateX((float) -Math.PI / 2)
                        .rotateY(pose.yRotation())
                        .rotateZ(pose.zRotation());
                frame.add(new ItemDisplaySlots.Draw(
                        new ItemDisplaySlots.Appearance(item, new Vector3f(scale), rotation, (byte) 8, -1),
                        position));
            }
        }
        this.display.publish(frame);
    }
}
