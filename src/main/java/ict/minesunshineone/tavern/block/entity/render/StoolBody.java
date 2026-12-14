package ict.minesunshineone.tavern.block.entity.render;

import ict.minesunshineone.tavern.block.entity.StoolBodyRules;
import java.util.List;
import net.kaleidoscope.lib.block.ItemDisplaySlots;
import net.momirealms.craftengine.core.item.Item;
import net.momirealms.craftengine.core.util.Key;
import net.momirealms.craftengine.core.world.BlockPos;
import org.bukkit.plugin.Plugin;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** CE tracks one whole stool at rest. Only a passenger needs a separately rotating upper half. */
public final class StoolBody {
    public final ItemDisplaySlots display;
    private final Key model, idleModel, baseModel;
    private long version = Long.MIN_VALUE;
    private float angle = Float.NaN, baseAngle = Float.NaN;
    private boolean split;
    private Item body;
    private ItemDisplaySlots.Draw base;

    public StoolBody(Plugin plugin, BlockPos pos, Key model) {
        this(plugin, pos, model, null, null);
    }

    public StoolBody(Plugin plugin, BlockPos pos, Key model, Key idleModel, Key baseModel) {
        this.model = model;
        this.idleModel = idleModel;
        this.baseModel = baseModel;
        display = new ItemDisplaySlots(plugin, pos, 1, 1);
    }

    public void update(float yaw, long generation) {
        update(yaw, yaw, false, generation);
    }

    public void update(float facingYaw, float riderYaw, boolean occupied, long generation) {
        float next = StoolBodyRules.rotation(riderYaw);
        boolean separate = idleModel != null && occupied;
        boolean rebuild = version != generation || baseAngle != facingYaw || split != separate;
        if (!rebuild && next == angle) return;
        if (rebuild) {
            // Legacy packs still own their constant CE base; never draw it twice.
            base = null;
            if (idleModel != null && !separate) base = draw(Item.byId(idleModel), -facingYaw);
            // If a custom pack omits the whole model, keep rendering both original parts.
            if (base == null) {
                if (baseModel != null) base = draw(Item.byId(baseModel), -facingYaw);
                body = Item.byId(model);
            } else {
                body = null;
            }
        }
        var upper = draw(body, next);
        if (base != null && upper != null) display.publish(List.of(base, upper));
        else if (base != null || upper != null) display.publish(List.of(base != null ? base : upper));
        else display.publish(List.of());
        version = generation;
        angle = next;
        baseAngle = facingYaw;
        split = separate;
    }

    private static ItemDisplaySlots.Draw draw(Item item, float angle) {
        if (item == null || item.isEmpty()) return null;
        var rotation = new Quaternionf().rotateY((float) Math.toRadians(angle));
        return new ItemDisplaySlots.Draw(new ItemDisplaySlots.Appearance(
                item, new Vector3f(1), rotation, (byte) 0, -1), new Vector3f());
    }
}
