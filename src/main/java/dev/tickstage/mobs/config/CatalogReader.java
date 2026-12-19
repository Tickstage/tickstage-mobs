package dev.tickstage.mobs.config;

import dev.tickstage.mobs.ai.Weights;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.EntityType;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.error.YAMLException;
import org.yaml.snakeyaml.nodes.MappingNode;
import org.yaml.snakeyaml.nodes.Node;
import org.yaml.snakeyaml.nodes.ScalarNode;
import org.yaml.snakeyaml.nodes.SequenceNode;
import org.yaml.snakeyaml.nodes.Tag;

/** Strict read-only view of either a YAML section or a list element. */
record CatalogReader(String path, Map<?, ?> values) {
    private static final Set<EntityType> SUPPORTED = Set.of(EntityType.ZOMBIE, EntityType.HUSK,
            EntityType.VINDICATOR, EntityType.SKELETON, EntityType.WITHER_SKELETON);

    static MobCatalog parse(String source) throws InvalidConfigurationException {
        try {
            // Bukkit collapses duplicate keys and removes nulls before validation.
            checkNode(new Yaml().compose(new StringReader(source)), "root");
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.options().pathSeparator('/').parseComments(false);
            yaml.loadFromString(source);
            var root = new CatalogReader("root", yaml.getValues(false));
            root.keys("mobs", "spawns");
            var mobs = new LinkedHashMap<String, MobTemplate>();
            var templates = root.child("mobs");
            if (templates.values.isEmpty()) throw root.bad("mobs", "expected at least one template");
            for (Object key : templates.values.keySet()) {
                String id = key.toString();
                mobs.put(templates.id(id, id), templates.child(id).mob(id));
            }
            var spawns = new LinkedHashMap<String, SpawnPoint>();
            if (root.values.containsKey("spawns")) {
                var points = root.child("spawns");
                for (Object key : points.values.keySet()) {
                    String id = key.toString();
                    spawns.put(points.id(id, id), points.child(id).spawn(id, mobs));
                }
            }
            return new MobCatalog(mobs, spawns);
        } catch (IllegalArgumentException | YAMLException e) {
            throw new InvalidConfigurationException(e.getMessage(), e);
        }
    }

    private static void checkNode(Node node, String path) {
        if (node == null || node.getAnchor() != null) {
            throw new IllegalArgumentException(path + ": expected YAML without anchors");
        }
        if (node instanceof MappingNode map && node.getTag().equals(Tag.MAP)) {
            Set<String> keys = new HashSet<>();
            for (var entry : map.getValue()) {
                if (!(entry.getKeyNode() instanceof ScalarNode key) || !Tag.STR.equals(key.getTag())
                        || key.getValue().isBlank() || key.getValue().contains("/") || key.getValue().equals("==")) {
                    throw new IllegalArgumentException(path + ": expected a text key");
                }
                if (!keys.add(key.getValue())) throw new IllegalArgumentException(path + ": duplicate key " + key.getValue());
                checkNode(entry.getValueNode(), path + "." + key.getValue());
            }
        } else if (node instanceof SequenceNode seq && node.getTag().equals(Tag.SEQ)) {
            int index = 0;
            for (Node item : seq.getValue()) checkNode(item, path + "[" + index++ + "]");
        } else if (!(node instanceof ScalarNode) || !Set.of(Tag.STR, Tag.INT, Tag.FLOAT, Tag.BOOL).contains(node.getTag())) {
            throw new IllegalArgumentException(path + ": unexpected value or null");
        }
    }

    private MobTemplate mob(String id) {
        keys("name", "entity", "health", "speed", "damage", "reach", "attackTicks", "sight", "leash",
                "loseSightTicks", "threatDecay", "switchRatio", "phases", "drops",
                "faction", "keepDistance", "bossBar", "assistRadius", "weights");
        EntityType type = enumeration("entity", EntityType.class);
        if (!SUPPORTED.contains(type)) throw bad("entity", "expected one of " + SUPPORTED);
        double reach = number("reach", 2.5, 0.1, 16);
        double sight = number("sight", 18, reach, 128);
        Weights baseWeights = weights(Weights.DEFAULT);
        var phases = new ArrayList<Phase>();
        var ids = new HashSet<String>();
        if (!values.containsKey("phases")) {
            phases.add(new Phase("default", 1, 1, "", 1, 0, "enemy", baseWeights));
        } else {
            for (var phase : rows("phases")) {
                phase.keys("id", "threshold", "speedMultiplier", "skill", "skillLevel", "skillRange", "target", "weights");
                String name = phase.id("id", phase.text("id", null));
                if (!ids.add(name)) throw phase.bad("id", "duplicate phase " + name);
                double threshold = phase.number("threshold", 1, 0, 1);
                if (phases.isEmpty() ? threshold != 1 : threshold <= 0 || threshold >= phases.getLast().threshold())
                    throw phase.bad("threshold", "start at 1 and strictly decrease above 0");
                boolean hasSkill = phase.values.containsKey("skill");
                if (!hasSkill && (phase.values.containsKey("skillLevel") || phase.values.containsKey("skillRange")
                        || phase.values.containsKey("target")))
                    throw phase.bad("skill", "required for skillLevel, skillRange or target");
                String target = phase.text("target", "enemy");
                if (!Set.of("enemy", "point", "self").contains(target))
                    throw phase.bad("target", "expected enemy, point or self");
                phases.add(new Phase(name, threshold, phase.number("speedMultiplier", 1, 0.05, 5),
                        hasSkill ? phase.id("skill", phase.text("skill", null)) : "",
                        phase.integer("skillLevel", 1, 1, 1000),
                        hasSkill ? phase.number("skillRange", Math.min(12, sight), 0.1, Math.min(64, sight)) : 0,
                        target, phase.weights(baseWeights)));
            }
            if (phases.isEmpty()) throw bad("phases", "expected at least one phase");
        }
        var drops = new ArrayList<Drop>();
        for (var row : rows("drops")) {
            row.keys("material", "amount", "chance");
            Material item = row.enumeration("material", Material.class);
            if (item.name().startsWith("LEGACY_") || item == Material.AIR || item == Material.CAVE_AIR || item == Material.VOID_AIR)
                throw row.bad("material", "expected an item");
            drops.add(new Drop(item, row.integer("amount", 1, 1, 64), row.number("chance", 1, 0, 1)));
        }
        return new MobTemplate(id, text("name", id), type, number("health", 20, 0.1, 1024),
                number("speed", 1, 0.05, 5), number("damage", 4, 0, 2048), reach,
                integer("attackTicks", 20, 1, 72000), sight, number("leash", Math.max(32, sight), sight, 256),
                integer("loseSightTicks", 60, 0, 72000), number("threatDecay", 0.05, 0, 1),
                number("switchRatio", 1.25, 1, 100), phases, drops,
                id("faction", text("faction", "neutral")), number("keepDistance", 0, 0, sight),
                flag("bossBar"), integer("assistRadius", 0, 0, 128));
    }

    private Weights weights(Weights base) {
        if (!values.containsKey("weights")) return base;
        var row = child("weights");
        row.keys("melee", "cast", "approach", "retreat", "wait");
        return new Weights(row.number("melee", base.melee(), 0, 10),
                row.number("cast", base.cast(), 0, 10),
                row.number("approach", base.approach(), 0, 10),
                row.number("retreat", base.retreat(), 0, 10),
                row.number("wait", base.waitWeight(), 0, 10));
    }

    private SpawnPoint spawn(String id, Map<String, MobTemplate> mobs) {
        keys("mob", "world", "x", "y", "z", "respawnTicks", "limit", "activationRange");
        String mob = text("mob", null);
        if (!mobs.containsKey(mob)) throw bad("mob", "unknown template " + mob);
        return new SpawnPoint(id, mob, text("world", null),
                number("x", null, -29999984, 29999984), number("y", null, -2048, 2048),
                number("z", null, -29999984, 29999984), integer("respawnTicks", 200, 1, 1728000),
                integer("limit", 1, 1, 128), number("activationRange", 32, 1, 128));
    }

    private CatalogReader child(String key) {
        // Bukkit returns configuration sections outside lists and maps inside lists.
        Object value = values.get(key);
        if (value instanceof ConfigurationSection section) value = section.getValues(false);
        if (value instanceof Map<?, ?> map) return new CatalogReader(path + "." + key, map);
        throw bad(key, "expected a mapping");
    }

    private List<CatalogReader> rows(String key) {
        var result = new ArrayList<CatalogReader>();
        if (!values.containsKey(key)) return result;
        if (!(values.get(key) instanceof List<?> list)) throw bad(key, "expected a list");
        for (Object obj : list) {
            String label = key + "[" + result.size() + "]";
            if (!(obj instanceof Map<?, ?> row)) throw bad(label, "expected a mapping");
            result.add(new CatalogReader(path + "." + label, row));
        }
        return result;
    }

    private void keys(String... allowed) {
        var fields = Set.of(allowed);
        for (Object key : values.keySet()) {
            if (!fields.contains(key)) throw bad(key.toString(), "unknown field");
        }
    }

    private String text(String key, String fallback) {
        Object raw = values.containsKey(key) ? values.get(key) : fallback;
        if (raw instanceof String value && !value.isBlank()) return value;
        throw bad(key, "expected nonempty text");
    }

    private boolean flag(String key) {
        if (!values.containsKey(key)) return false;
        if (values.get(key) instanceof Boolean value) return value;
        throw bad(key, "expected true or false");
    }

    private String id(String key, String value) {
        if (value.length() > 96 || !value.matches("[a-z][a-z0-9_.-]*(?::[a-z][a-z0-9_.-]*)?"))
            throw bad(key, "invalid id " + value);
        return value;
    }

    private <T extends Enum<T>> T enumeration(String key, Class<T> type) {
        String value = text(key, null);
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException e) {
            throw bad(key, "unknown " + type.getSimpleName() + " " + value);
        }
    }

    private double number(String key, Number fallback, double min, double max) {
        Object raw = values.containsKey(key) ? values.get(key) : fallback;
        if (raw instanceof Number n && n.doubleValue() >= min && n.doubleValue() <= max) return n.doubleValue();
        throw bad(key, "expected a number in [" + min + ", " + max + "]");
    }

    private int integer(String key, int fallback, int min, int max) {
        double value = number(key, fallback, min, max);
        if (value != (int) value) throw bad(key, "expected an integer");
        return (int) value;
    }

    private IllegalArgumentException bad(String key, String message) {
        return new IllegalArgumentException(path + "." + key + ": " + message);
    }
}
