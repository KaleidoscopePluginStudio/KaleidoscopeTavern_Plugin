package ict.minesunshineone.tavern.block.entity.render;

import net.kaleidoscope.lib.compat.PacketTransport;
import ict.minesunshineone.tavern.block.BlockCompatBridge;
import ict.minesunshineone.tavern.block.entity.BoardTextData;
import ict.minesunshineone.tavern.block.entity.BoardTextLayout;
import net.momirealms.craftengine.bukkit.entity.furniture.element.*;
import net.momirealms.craftengine.bukkit.util.EntityUtils;
import net.momirealms.craftengine.core.entity.culling.ViewRangeCullable;
import net.momirealms.craftengine.core.entity.furniture.Furniture;
import net.momirealms.craftengine.core.entity.furniture.element.FurnitureElement;
import net.momirealms.craftengine.core.entity.player.Player;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;

/** CE owns the text entity/metadata; owner edits replace one cached immutable configuration. */
public final class BoardTextElement implements FurnitureElement,ViewRangeCullable {
    private static final class Colors {
        static final int[] VALUES=BlockCompatBridge.INSTANCE.dyeTextColors();
    }
    private final Furniture furniture;
    private volatile TextDisplayFurnitureElement element;
    public BoardTextElement(Furniture furniture){this.furniture=furniture;}

    public void rebuild(BoardTextData data, boolean sandwich, boolean large) {
        var variant = furniture.currentVariant();
        boolean wall = !sandwich && variant != null && variant.name().startsWith("wall");
        var config = displayConfig(data, sandwich, large, Colors.VALUES[data.color()], wall);
        var next = (TextDisplayFurnitureElementConfig) TextDisplayFurnitureElementConfig.FACTORY.create(ConfigSection.ofRoot(config));
        var previous = element;
        var pos = next.getPos(furniture);
        element = previous == null ? next.create(furniture, pos) : next.transform(furniture, previous, pos);
    }

    static Map<String, Object> displayConfig(BoardTextData data, boolean sandwich, boolean large, int rgb, boolean wall) {
        var layout = BoardTextLayout.of(data.text(), sandwich, large);
        if (!data.glowing()) rgb = BoardTextData.darken(rgb);
        var config = new LinkedHashMap<String, Object>();
        String visible = sandwich ? layout.sandwichPanel() : layout.text();
        config.put("text", data.visibleText(visible).miniMessage(rgb, sandwich));
        config.put("alignment", data.alignment().name());
        config.put("scale", layout.pixel() / .025f);
        if (sandwich) {
            // NONE + Y(180) + body translation (0,.5,0): model north is local +Z, and X tilt reverses.
            // Keep both entities at the same CE origin; yaw/pitch then act on both local transforms once.
            var rotation = new Quaternionf().rotationX((float) Math.toRadians(-22.5));
            // Bottom centre of the panel, 0.002 outside the north face (6.71986 - 5.84486).
            // TextDisplay's background is offset right by half a font pixel.
            var offset = new Vector3f(-layout.pixel() / 2, -6.5f / 16, .875f / 16 + .002f)
                    .rotate(rotation).add(0, 13.7724f / 16, (8 - 6.71986f) / 16);
            config.put("rotation", rotation);
            config.put("translation", List.of(offset.x, offset.y, offset.z));
            // Rows are already bounded; do not let the client wrap the padded panel again.
            config.put("line_width", 1024);
        } else {
            config.put("line_width", layout.width());
            // Ground is anchored at the floor centre; wall is anchored at the backing face, half a block up.
            config.put("position", List.of(0, layout.chalkboardBottom() - (wall ? .5 : 0), wall ? .08 : -.42));
        }
        config.put("background_color", "#00000000");
        config.put("has_shadow", false);
        config.put("use_default_background_color", false);
        if (data.glowing()) config.put("brightness", Map.of("block_light", 15, "sky_light", 15));
        return config;
    }

    @Override public void gatherInteractableEntityId(java.util.function.IntConsumer collector){ }
    @Override public void show(Player player){var frame=element;if(frame!=null)frame.show(player);}
    @Override public void hide(Player player){var frame=element;if(frame!=null)frame.hide(player);}
    @Override public void update(Player player){var frame=element;if(frame==null)return;var pos=frame.position;PacketTransport.send(player, EntityUtils.createUpdatePosPacket(frame.entityId,pos.x,pos.y,pos.z,pos.yRot,pos.xRot,false));frame.update(player);}
    @Override public void setCulled(Player player,boolean culled){var frame=element;if(frame!=null)frame.setCulled(player,culled);}
}
