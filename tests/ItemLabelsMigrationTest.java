package ict.minesunshineone.tavern.compat;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.Objects;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.ScalarNode;

import static java.nio.charset.StandardCharsets.UTF_8;
import static ict.minesunshineone.tavern.compat.ItemLabels.*;

/** Standalone regression: compile with the plugin classpath and pass the pack directory to main. */
public final class ItemLabelsMigrationTest {
    private static final String MODERN = "$$>=1.21.2", LEGACY = "$$<1.21.2";
    private static final String DRINK = "minecraft:consumable", EQUIP = "minecraft:equippable";

    public static void main(String[] args) throws Exception {
        Path config = Path.of(args[0]).resolve("configuration");
        String items = Files.readString(config.resolve("item/items.yml"));
        String lights = Files.readString(config.resolve("appliance/string_lights.yml"));
        stock(items, DRINK, 6);
        stock(lights, EQUIP, 17);

        String buckets = run(items, """
                items:
                  kaleidoscope_tavern:grape_bucket:
                    data:
                      item_name: Mine
                      lore: [Custom]
                      components:
                        minecraft:consumable: {animation: drink, consume_seconds: 1.6, sound: custom:sip}
                        minecraft:max_stack_size: 8
                        $$>=1.21.2: {minecraft:custom_data: {keep: yes}}
                        $$<1.21.2: {minecraft:food: {nutrition: 9}}
                      use_remainder: {id: custom:cup}
                    settings: {craft_remainder: custom:empty}
                  kaleidoscope_tavern:ice_grape_bucket:
                    data: {item_name: Missing}
                  kaleidoscope_tavern:grasshopper:
                    data:
                      item_name: Mixed
                      components:
                        $$>=1.21.2:
                          minecraft:consumable: {animation: drink, has_consume_particles: true}
                """, 3);
        Node entries = child(load(yaml(), buckets), "items");
        Node item = child(entries, "kaleidoscope_tavern:grape_bucket");
        Node components = at(item, "data", "components");
        equal(null, child(components, DRINK));
        equal(null, at(item, "data", "use_remainder"));
        equal("custom:cup", value(item, "data", MODERN, "use_remainder", "id"));
        equal("custom:empty", value(item, "settings", "craft_remainder"));
        equal("custom:sip", value(components, MODERN, DRINK, "sound"));
        equal("false", value(components, MODERN, DRINK, "has_consume_particles"));
        equal("yes", value(components, MODERN, "minecraft:custom_data", "keep"));
        equal("9", value(components, LEGACY, "minecraft:food", "nutrition"));
        equal("8", value(components, "minecraft:max_stack_size"));
        Node missing = child(entries, "kaleidoscope_tavern:ice_grape_bucket");
        equal("drink", value(missing, "data", "components", MODERN, DRINK, "animation"));
        equal("minecraft:bucket", value(missing, "data", "components", LEGACY, "minecraft:food", "using_converts_to", "id"));
        equal("minecraft:bucket", value(missing, "data", MODERN, "use_remainder", "id"));
        equal("minecraft:bucket", value(missing, "settings", "craft_remainder"));
        Node drink = at(entries, "kaleidoscope_tavern:grasshopper", "data", "components", MODERN, DRINK);
        equal("true", value(drink, "has_consume_particles"));
        equal("minecraft:entity.generic.drink", value(drink, "sound"));

        String lamp = """
                items:
                  kaleidoscope_tavern:string_lights_black:
                    data:
                      item_name: Custom
                      components:
                        minecraft:equippable: {slot: head}
                """;
        run(lamp, lamp, 0); // A legacy unguarded bundle is still a valid input.
        Node moved = at(load(yaml(), run(lights, lamp, 1)), "items", "kaleidoscope_tavern:string_lights_black", "data", "components");
        equal(null, child(moved, EQUIP));
        equal("head", value(moved, MODERN, EQUIP, "slot"));
        run(lights, lamp + "        $$>=1.21.2: {minecraft:equippable: {slot: chest}}\n", 0);
        run(lights, lamp + "        $$>=1.21.2: false\n", 0);
        String noEquip = lamp.substring(0, lamp.indexOf("        minecraft:equippable:"));
        run(lights, noEquip + "        $$>=1.21.2: {minecraft:equippable: {slot: head}}\n", 0);
        run(lights, noEquip + "        $$>=1.21.4: {minecraft:equippable: {slot: head}}\n", 0);
        run(lights, noEquip + "        $$>=1.21.2: {equippable: {slot: head}}\n", 0);
        String sibling = noEquip + "        $$>=1.21.2: {minecraft:custom_data: {custom: 1}}\n";
        String oldBundle = run(lamp, sibling, 1);
        equal("head", value(load(yaml(), oldBundle), "items", "kaleidoscope_tavern:string_lights_black", "data", "components", MODERN, EQUIP, "slot"));
        String added = run(lights, sibling, 1);
        Node branch = at(load(yaml(), added), "items", "kaleidoscope_tavern:string_lights_black", "data", "components", MODERN);
        equal("chest", value(branch, EQUIP, "slot"));
        equal("1", value(branch, "minecraft:custom_data", "custom"));
        run(items, """
                items:
                  kaleidoscope_tavern:grape_bucket:
                    data:
                      item_name: Custom
                      components:
                        minecraft:consumable: {animation: drink, consume_seconds: 1.6, sound: custom:sip}
                        $$>=1.21.2:
                          minecraft:consumable: {animation: drink, consume_seconds: 1.6, sound: custom:other}
                """, 0);
        run(items, """
                items:
                  kaleidoscope_tavern:grape_bucket:
                    data:
                      item_name: Custom
                      use_remainder: {id: custom:cup}
                      $$>=1.21.2: {use_remainder: {id: minecraft:bucket}}
                """, 0);
    }

    private static void stock(String template, String key, int count) throws Exception {
        run(template, template, 0);
        var yaml = yaml();
        Node old = load(yaml, template), source = load(yaml, template);
        // Reproduce the former first install, including distinct nodes (not YAML aliases).
        int injected = 0;
        for (var entry : ((MappingNode) child(old, "items")).getValue()) {
            String id = ((ScalarNode) entry.getKeyNode()).getValue();
            if (key.equals(DRINK) && !id.endsWith("_bucket")) continue;
            Node extra = at(source, "items", id, "data", "components", MODERN, key);
            if (extra == null) continue;
            put((MappingNode) at(entry.getValueNode(), "data", "components"), key, extra);
            injected++;
        }
        equal(count, injected);
        var writer = new StringWriter();
        yaml.serialize(old, writer);
        equal(template, run(template, writer.toString(), count));
    }

    private static String run(String template, String input, int count) throws Exception {
        var archive = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(archive)) {
            zip.putNextEntry(new ZipEntry("configuration/test.yml"));
            zip.write(template.getBytes(UTF_8));
        }
        Path root = Files.createTempDirectory("item-labels-test-");
        try {
            Path file = Files.createDirectory(root.resolve("configuration")).resolve("test.yml");
            Files.writeString(file, input);
            equal(count, migrate(root, new ByteArrayInputStream(archive.toByteArray())));
            String output = Files.readString(file);
            if (count == 0) equal(input, output);
            equal(0, migrate(root, new ByteArrayInputStream(archive.toByteArray())));
            equal(output, Files.readString(file));
            try (var backups = Files.newDirectoryStream(file.getParent(), "*.bak")) {
                var it = backups.iterator();
                if (count > 0) equal(input, Files.readString(it.next()));
                equal(false, it.hasNext());
            }
            return output;
        } finally {
            try (var files = Files.walk(root)) {
                for (Path path : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
    }

    private static Node at(Node node, String... keys) throws Exception {
        for (String key : keys) node = child(node, key);
        return node;
    }
    private static String value(Node node, String... keys) throws Exception {
        return ((ScalarNode) at(node, keys)).getValue();
    }
    private static void equal(Object expected, Object actual) {
        if (!Objects.equals(expected, actual)) throw new AssertionError("Expected " + expected + ", got " + actual);
    }
}
