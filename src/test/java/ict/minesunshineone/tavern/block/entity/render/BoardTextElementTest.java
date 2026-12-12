package ict.minesunshineone.tavern.block.entity.render;

import ict.minesunshineone.tavern.block.entity.BoardTextData;
import ict.minesunshineone.tavern.block.entity.BoardTextLayout;
import net.momirealms.craftengine.core.entity.furniture.FurniturePlacement;
import net.momirealms.craftengine.core.plugin.config.ConfigSection;
import net.momirealms.craftengine.core.world.WorldPosition;
import net.momirealms.craftengine.libraries.adventure.text.TextComponent;
import net.momirealms.craftengine.libraries.message.MiniMessage;
import net.momirealms.craftengine.libraries.nbt.CompoundTag;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Standalone regression with the plugin compile classpath; no Bukkit runtime or world required. */
public final class BoardTextElementTest {
    public static void main(String[] args) {
        String longText = "67".repeat(160);
        check(layout(longText).text().equals("6767676\n7676767\n".repeat(4).stripTrailing()));
        check(layout("i".repeat(15) + "W").text().equals("i".repeat(15) + "\nW"));
        check(layout("1234567!!1").text().equals("1234567!!\n1"));
        check(layout("one two three").text().equals("one two\nthree"));
        check(layout("花".repeat(5) + "🌷").text().equals("花".repeat(5) + "\n🌷"));
        check(layout("a\r\n\rb\n").text().equals("a\n\nb\n"));
        check(layout("a\n".repeat(8) + "hidden").text().equals("a\n".repeat(7) + "a"));
        check(layout("").sandwichPanel().isEmpty());
        check(BoardTextElement.displayConfig(BoardTextData.EMPTY, true, false, 0).get("background_color").equals("#00000000"));
        check(BoardTextLayout.of("x", false, false).width() == 63);
        check(BoardTextLayout.of("x", false, true).width() == 232);

        for (var alignment : BoardTextData.Alignment.values()) {
            for (String raw : new String[]{"A", "花牌\n\n<b>", longText}) {
                var data = new BoardTextData(raw, 3, alignment, true, true);
                var saved = new CompoundTag();
                data.save(saved);
                var config = BoardTextElement.displayConfig(data, true, false, 0xffffff);
                check(config.equals(BoardTextElement.displayConfig(BoardTextData.read(saved), true, false, 0xffffff)));
                check(data.text().equals(raw) && config.get("alignment").equals(alignment.name()));
                var component = (TextComponent) MiniMessage.miniMessage().deserialize((String) config.get("text"));
                check(component.content().equals(layout(raw).sandwichPanel()));
                String[] rows = component.content().split("\n", -1);
                check(rows.length == 12 && rows[0].length() == 17 && rows[11].isBlank());
                check(config.get("background_color").equals("#ff2b4944"));
                check(!config.containsKey("position") && (int) config.get("line_width") >= 85);
                verifyFace(ConfigSection.ofRoot(config));
            }
        }
    }

    private static BoardTextLayout layout(String text) {
        return BoardTextLayout.of(text, true, false);
    }

    private static void verifyFace(ConfigSection config) {
        var pivot = new Vector3f(8, 13.7724f, 6.71986f);
        for (int i = 0; i < 16; i++) {
            float yaw = i * 22.5f;
            var placement = new FurniturePlacement(new WorldPosition(null, 0, 0, 0, 0, yaw));
            var pos = placement.elementPosition(config.getVector3f("position", new Vector3f()), config.getFloat("pitch"), config.getFloat("yaw"));
            // Invert the actual NONE item model, then project the TextDisplay back into model pixels.
            var model = new Matrix4f().rotateY((float) Math.toRadians(-yaw)).translate(0, .5f, 0)
                    .rotateY((float) Math.PI).translate(-.5f, -.5f, -.5f).scale(1f / 16)
                    .translate(pivot).rotateX((float) Math.toRadians(22.5)).translate(new Vector3f(pivot).negate());
            var panel = model.invert().translate((float) pos.x, (float) pos.y, (float) pos.z)
                    .rotateY((float) Math.toRadians(-pos.yRot)).rotateX((float) Math.toRadians(pos.xRot))
                    .translate(config.getVector3f("translation")).rotate(config.getNonNullQuaternion("rotation"))
                    .scale(config.getVector3f("scale")).scale(.025f);
            check(panel.transformDirection(new Vector3f(0, 0, 1)).normalize().z < -.99999f);
            check(panel.transformDirection(new Vector3f(1, 0, 0)).normalize().x < -.99999f);
            // The 55 x 79 content pixels must stay inside the common transparent flower window.
            var topLeft = panel.transformPosition(new Vector3f(-26.5f, 99, 0));
            var bottomRight = panel.transformPosition(new Vector3f(28.5f, 20, 0));
            check(topLeft.x < 11 && topLeft.y < 17.7724f && bottomRight.x > 5 && bottomRight.y > 8.7724f);
            for (float x : new float[]{-42.5f, 43.5f}) {
                for (float y : new float[]{0, 120}) {
                    var point = panel.transformPosition(new Vector3f(x, y, 0));
                    check(point.z > 5.34486f && point.z < 5.84486f && Math.abs(point.z - 5.81286f) < .0001f);
                    check(point.x > 2 && point.x < 14 && point.y > 5.7724f && point.y < 21.7724f);
                }
            }
        }
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }
}
