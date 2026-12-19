package dev.tickstage.mobs.config;

import dev.tickstage.mobs.ai.BehaviorTree;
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

record CatalogReader(String path, Map<?, ?> values) {
    private static final Set<EntityType> SUPPORTED = Set.of(EntityType.ZOMBIE, EntityType.HUSK,
            EntityType.VINDICATOR, EntityType.SKELETON, EntityType.WITHER_SKELETON,
            EntityType.BLAZE, EntityType.GUARDIAN, EntityType.DROWNED);

    static MobCatalog parse(String source) throws InvalidConfigurationException {
        try {
            checkNode(new Yaml().compose(new StringReader(source)), "root");
            YamlConfiguration yaml = new YamlConfiguration();
            yaml.options().pathSeparator('/').parseComments(false);
            yaml.loadFromString(source);
            var root = new CatalogReader("root", yaml.getValues(false));
            root.keys("mobs", "spawns", "natural", "lootTables", "budget");
            var lootTables = root.lootTables();
            var mobs = new LinkedHashMap<String, MobTemplate>();
            var templates = root.child("mobs");
            if (templates.values.isEmpty()) throw root.bad("mobs", "expected at least one template");
            for (Object key : templates.values.keySet()) {
                String id = key.toString();
                mobs.put(templates.id(id, id), templates.resolve(id).mob(id, lootTables));
            }
            for (var mob : mobs.values()) for (var phase : mob.phases()) {
                if (phase.guard().isEmpty()) continue;
                var guard = mobs.get(phase.guard());
                if (guard == null || guard.phases().stream().anyMatch(g -> !g.guard().isEmpty()))
                    throw templates.bad(mob.id() + ".phases", "unknown or nested guard " + phase.guard());
            }
            var spawns = new LinkedHashMap<String, SpawnPoint>();
            if (root.values.containsKey("spawns")) {
                var points = root.child("spawns");
                for (Object key : points.values.keySet()) {
                    String id = key.toString();
                    spawns.put(points.id(id, id), points.child(id).spawn(id, mobs));
                }
            }
            var natural = new LinkedHashMap<String, NaturalRule>();
            if (root.values.containsKey("natural")) {
                var rules = root.child("natural");
                record Source(String world, EntityType type) {}
                var sources = new LinkedHashMap<Source, String>();
                for (Object key : rules.values.keySet()) {
                    String id = rules.id(key.toString(), key.toString());
                    var row = rules.child(id);
                    var rule = row.naturalRule(id, mobs);
                    String other = sources.putIfAbsent(new Source(rule.world(), rule.source()), id);
                    if (other != null) throw row.bad("source", "same world and source as " + other);
                    natural.put(id, rule);
                }
            }
            return new MobCatalog(mobs, spawns, natural, lootTables, root.budget());
        } catch (IllegalArgumentException | YAMLException e) {
            throw new InvalidConfigurationException(e.getMessage(), e);
        }
    }

    private DecisionLimits budget() {
        if (!values.containsKey("budget")) return DecisionLimits.DEFAULT;
        var row = child("budget");
        row.keys("maxDecisions", "maxMicros");
        return new DecisionLimits(row.integer("maxDecisions", DecisionLimits.DEFAULT.maxDecisions(), 1, 512),
                row.integer("maxMicros", DecisionLimits.DEFAULT.maxMicros(), 0, 50000));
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

    private CatalogReader resolve(String id) {
        var row = child(id);
        if (!row.values.containsKey("extends")) return row;
        var merged = new LinkedHashMap<Object, Object>();
        var seen = new HashSet<String>();
        seen.add(id);
        while (true) {
            row.values.forEach(merged::putIfAbsent);
            if (!row.values.containsKey("extends")) break;
            String parent = row.id("extends", row.text("extends", null));
            if (!values.containsKey(parent)) throw row.bad("extends", "unknown template " + parent);
            if (!seen.add(parent)) throw row.bad("extends", "inheritance cycle through " + parent);
            if (seen.size() > 16) throw row.bad("extends", "maximum inheritance depth is 16 for " + id);
            row = child(parent);
        }
        merged.remove("extends");
        return new CatalogReader(path + "." + id, merged);
    }

    private Map<String, List<Reward>> lootTables() {
        if (!values.containsKey("lootTables")) return Map.of();
        var section = child("lootTables");
        var tables = new LinkedHashMap<String, List<Reward>>();
        for (Object key : section.values.keySet()) {
            String table = section.id(key.toString(), key.toString());
            var entries = section.rows(table);
            if (entries.isEmpty() || entries.size() > 64) throw section.bad(table, "expected 1 to 64 rewards");
            var rewards = new ArrayList<Reward>();
            var ids = new HashSet<String>();
            for (var row : entries) {
                row.keys("id", "material", "amount", "chance", "pity");
                String id = row.id("id", row.text("id", null));
                if (!ids.add(id)) throw row.bad("id", "duplicate reward " + id);
                var drop = row.drop();
                rewards.add(new Reward(id, drop.material(), drop.amount(), drop.chance(),
                        row.integer("pity", 0, 0, 10000)));
            }
            tables.put(table, List.copyOf(rewards));
        }
        return tables;
    }

    private PersonalRewards rewards(Map<String, List<Reward>> tables) {
        if (!values.containsKey("rewards")) return null;
        var row = child("rewards");
        row.keys("table", "minShare", "radius", "money", "customItem", "customAmount");
        String table = row.text("table", null);
        var entries = tables.get(table);
        if (entries == null) throw row.bad("table", "unknown loot table " + table);
        double money = row.number("money", 0, 0, 1_000_000_000);
        if (row.values.containsKey("money") && money == 0) throw row.bad("money", "must be positive");
        String item = row.optionalId("customItem");
        if (!item.isEmpty() && !item.contains(":")) throw row.bad("customItem", "expected namespace:item");
        if (item.isEmpty() && row.values.containsKey("customAmount")) throw row.bad("customAmount", "requires customItem");
        return new PersonalRewards(table, row.number("minShare", 0, 0, 1), row.number("radius", 48, 1, 256),
                entries, money, item, row.integer("customAmount", 1, 1, 64));
    }

    private Drop drop() {
        Material item = enumeration("material", Material.class);
        if (item.name().startsWith("LEGACY_") || item == Material.AIR || item == Material.CAVE_AIR || item == Material.VOID_AIR)
            throw bad("material", "expected an item");
        return new Drop(item, integer("amount", 1, 1, 64), number("chance", 1, 0, 1));
    }

    private record Preset(double keepDistance, int attackTicks, int loseSightTicks, double threatDecay,
                          double switchRatio, Weights weights) {}

    private Preset preset() {
        if (!values.containsKey("ai")) return new Preset(0, 20, 60, 0.05, 1.25, Weights.DEFAULT);
        return switch (text("ai", null)) {
            case "melee" -> new Preset(0, 16, 60, 0.05, 1.25, new Weights(1.4, 1, 1.2, 1, 1));
            case "ranged" -> new Preset(6, 20, 60, 0.05, 1.25, new Weights(1, 1.2, 1, 1.5, 1));
            case "caster" -> new Preset(4, 20, 80, 0.05, 1.25, new Weights(1, 1.6, 1, 1.2, 1));
            case "guard" -> new Preset(0, 20, 100, 0.02, 1.6, new Weights(1.2, 1, 1, 1, 1));
            default -> throw bad("ai", "expected melee, ranged, caster or guard");
        };
    }

    private MobTemplate mob(String id, Map<String, List<Reward>> lootTables) {
        keys("name", "entity", "ai", "health", "speed", "damage", "reach", "attackTicks", "sight", "leash",
                "loseSightTicks", "threatDecay", "switchRatio", "phases", "drops",
                "faction", "keepDistance", "bossBar", "assistRadius", "weights", "movement", "behavior", "growth", "squad",
                "rewards", "model", "rules", "boss", "cadence", "integrations", "awareness", "combat");
        EntityType type = enumeration("entity", EntityType.class);
        if (!SUPPORTED.contains(type)) throw bad("entity", "expected one of " + SUPPORTED);
        double reach = number("reach", 2.5, 0.1, 16);
        double sight = number("sight", 18, reach, 128);
        double leash = number("leash", Math.max(32, sight), sight, 256);
        Preset ai = preset();
        Weights baseWeights = weights(ai.weights());
        var phases = new ArrayList<Phase>();
        var ids = new HashSet<String>();
        if (!values.containsKey("phases")) {
            phases.add(new Phase("default", 1, 1, "", 1, 0, "enemy", baseWeights));
        } else {
            for (var phase : rows("phases")) {
                phase.keys("id", "threshold", "speedMultiplier", "skill", "skillLevel", "skillRange", "target", "weights", "skills", "scale", "staggerTicks", "guard", "breakDamage", "breakImmunityTicks");
                String name = phase.id("id", phase.text("id", null));
                if (!ids.add(name)) throw phase.bad("id", "duplicate phase " + name);
                double threshold = phase.number("threshold", 1, 0, 1);
                if (phases.isEmpty() ? threshold != 1 : threshold <= 0 || threshold >= phases.getLast().threshold())
                    throw phase.bad("threshold", "start at 1 and strictly decrease above 0");
                phases.add(phase.phase(name, threshold, sight, baseWeights));
            }
            if (phases.isEmpty()) throw bad("phases", "expected at least one phase");
        }
        var drops = new ArrayList<Drop>();
        for (var row : rows("drops")) {
            row.keys("material", "amount", "chance");
            drops.add(row.drop());
        }
        double keepDistance = number("keepDistance", Math.min(ai.keepDistance(), sight), 0, sight);
        String faction = id("faction", text("faction", "neutral"));
        return new MobTemplate(id, text("name", id), type, number("health", 20, 0.1, 1024),
                number("speed", 1, 0.05, 5), number("damage", 4, 0, 2048), reach,
                integer("attackTicks", ai.attackTicks(), 1, 72000), sight, leash,
                integer("loseSightTicks", ai.loseSightTicks(), 0, 72000), number("threatDecay", ai.threatDecay(), 0, 1),
                number("switchRatio", ai.switchRatio(), 1, 100), phases, drops,
                faction, keepDistance,
                flag("bossBar"), integer("assistRadius", 0, 0, 128), movement(type, sight, keepDistance),
                values.containsKey("behavior") ? new TreeReader().node(child("behavior"), 1, false) : null,
                growth(), squad(), rewards(lootTables), model(), rules(), boss(), cadence(sight, leash), integrations(),
                awareness(faction, sight, leash), combat());
    }

    private CombatSpec combat() {
        if (!values.containsKey("combat")) return CombatSpec.DEFAULT;
        var row = child("combat");
        row.keys("windupTicks", "recoveryTicks", "spawnEffect", "deathEffect");
        return new CombatSpec(row.integer("windupTicks", 0, 0, 200), row.integer("recoveryTicks", 0, 0, 200),
                row.flag("spawnEffect"), row.flag("deathEffect"));
    }

    private Awareness awareness(String faction, double sight, double leash) {
        if (!values.containsKey("awareness")) return Awareness.DEFAULT;
        var row = child("awareness");
        row.keys("players", "enemies", "fov", "hearing", "patrol", "pauseTicks");
        var enemies = new ArrayList<String>();
        if (row.values.containsKey("enemies")) {
            if (!(row.values.get("enemies") instanceof List<?> ids) || ids.isEmpty() || ids.size() > 16)
                throw row.bad("enemies", "expected 1 to 16 enemy factions");
            for (Object raw : ids) {
                String key = "enemies[" + enemies.size() + "]";
                if (!(raw instanceof String enemy)) throw row.bad(key, "expected faction id");
                row.id(key, enemy);
                if (enemy.equals(faction)) throw row.bad(key, "cannot target own faction " + enemy);
                if (enemies.contains(enemy)) throw row.bad(key, "duplicate faction " + enemy);
                enemies.add(enemy);
            }
        }
        var patrol = new ArrayList<Waypoint>();
        if (row.values.containsKey("patrol")) {
            for (var point : row.boundedRows("patrol", 16)) {
                point.keys("x", "z");
                double x = point.number("x", null, -128, 128);
                double z = point.number("z", null, -128, 128);
                if (Math.hypot(x, z) > leash) throw row.bad("patrol[" + patrol.size() + "]", "outside leash radius");
                patrol.add(new Waypoint(x, z));
            }
        }
        return new Awareness(!row.values.containsKey("players") || row.flag("players"), enemies,
                row.number("fov", 360, 1, 360), row.number("hearing", 0, 0, sight),
                patrol, row.integer("pauseTicks", 20, 0, 1200));
    }

    private Integrations integrations() {
        if (!values.containsKey("integrations")) return Integrations.DEFAULT;
        var row = child("integrations");
        row.keys("region", "attributes");
        return new Integrations(row.optionalId("region"), row.optionalId("attributes"));
    }

    private String optionalId(String key) {
        return values.containsKey(key) ? id(key, text(key, null)) : "";
    }

    private CadenceSpec cadence(double sight, double leash) {
        var defaults = CadenceSpec.defaults(leash);
        if (!values.containsKey("cadence")) return defaults;
        var row = child("cadence");
        row.keys("idleTicks", "sleepTicks", "sleepRadius");
        int idle = row.integer("idleTicks", defaults.idleTicks(), 5, 100);
        return new CadenceSpec(idle, row.integer("sleepTicks", Math.max(defaults.sleepTicks(), idle), idle, 400),
                row.number("sleepRadius", leash, sight, 256));
    }

    private BossSpec boss() {
        if (!values.containsKey("boss")) return null;
        var row = child("boss");
        row.keys("pool", "shield", "enrageTicks", "enrageDamage", "enrageSpeed", "wipeTicks");
        String pool = row.values.containsKey("pool") ? row.id("pool", row.text("pool", null)) : "";
        return new BossSpec(pool, row.number("shield", 0, 0, 1024), row.integer("enrageTicks", 0, 0, 72000),
                row.number("enrageDamage", 1.5, 1, 10), row.number("enrageSpeed", 1.2, 1, 3),
                row.integer("wipeTicks", 100, 5, 72000));
    }

    private ModelSpec model() {
        if (!values.containsKey("model")) return null;
        var row = child("model");
        row.keys("id", "animations", "yawOffset");
        String id = row.text("id", null);
        if (!id.matches("[a-z0-9_][a-z0-9_.-]{0,95}")) throw row.bad("id", "invalid model id");
        var animations = new LinkedHashMap<String, String>();
        if (row.values.containsKey("animations")) {
            var names = row.child("animations");
            names.keys("idle", "walk", "melee", "cast", "hurt", "phaseChange", "spawn", "windup");
            for (Object key : names.values.keySet()) {
                String action = key.toString();
                String name = names.text(action, null);
                if (!name.matches("[a-zA-Z0-9_.-]{1,96}")) throw names.bad(action, "invalid animation name");
                animations.put(action, name);
            }
        }
        return new ModelSpec(id, animations, row.number("yawOffset", 0, -180, 180));
    }

    private Squad squad() {
        if (!values.containsKey("squad")) return null;
        var row = child("squad");
        row.keys("id", "role", "radius", "ttlTicks");
        String id = row.id("id", row.text("id", null));
        String role = row.text("role", "assault");
        if (!Set.of("leader", "assault", "flank", "guard").contains(role))
            throw row.bad("role", "expected leader, assault, flank or guard");
        return new Squad(id, role, row.number("radius", 24, 1, 128), row.integer("ttlTicks", 30, 5, 200));
    }

    private Growth growth() {
        if (!values.containsKey("growth")) return Growth.DEFAULT;
        var row = child("growth");
        row.keys("minLevel", "maxLevel", "healthPerLevel", "damagePerLevel", "eliteChance", "eliteHealth", "eliteDamage");
        int min = row.integer("minLevel", 1, 1, 1000);
        return new Growth(min, row.integer("maxLevel", min, min, 1000),
                row.number("healthPerLevel", 0, 0, 100), row.number("damagePerLevel", 0, 0, 100),
                row.number("eliteChance", 0, 0, 1), row.number("eliteHealth", 1, 1, 10),
                row.number("eliteDamage", 1, 1, 10));
    }

    private static final Set<String> EVENTS = Set.of("engage", "damaged", "phaseChange", "targetChange", "released");
    private static final Set<String> FIELDS = Set.of("health", "distance", "combatTicks");
    private static final Set<String> OPERATORS = Set.of("lt", "le", "eq", "ne", "ge", "gt");
    private static final Set<String> WRITE_OPS = Set.of("set", "add", "multiply");

    private static boolean variable(String path) {
        return path.matches("(mob|combat|phase)\\.[a-z][a-z0-9_.-]{0,47}");
    }

    private String choice(String key, Set<String> options) {
        String value = text(key, null);
        if (!options.contains(value)) throw bad(key, "unknown value " + value);
        return value;
    }

    private BehaviorTree.Condition condition() {
        keys("field", "op", "value");
        String field = text("field", null);
        if (!FIELDS.contains(field) && !variable(field)) throw bad("field", "unknown observation or invalid variable name");
        return new BehaviorTree.Condition(field, choice("op", OPERATORS),
                number("value", null, -Double.MAX_VALUE, Double.MAX_VALUE));
    }

    private List<CatalogReader> boundedRows(String key, int max) {
        var entries = rows(key);
        if (entries.isEmpty() || entries.size() > max) throw bad(key, "expected 1 to " + max + " entries");
        return entries;
    }

    private List<EventRule> rules() {
        if (!values.containsKey("rules")) return List.of();
        var result = new ArrayList<EventRule>();
        for (var row : boundedRows("rules", 32)) {
            row.keys("event", "conditions", "actions", "cooldownTicks");
            String event = row.text("event", null);
            if (!event.equals("pulse") && !EVENTS.contains(event)) throw row.bad("event", "unknown event " + event);
            var conditions = new ArrayList<BehaviorTree.Condition>();
            if (row.values.containsKey("conditions")) {
                for (var test : row.boundedRows("conditions", 8)) conditions.add(test.condition());
            }
            var actions = new ArrayList<EventRule.Write>();
            for (var action : row.boundedRows("actions", 8)) {
                action.keys("op", "key", "value");
                String key = action.text("key", null);
                if (!variable(key)) throw action.bad("key", "expected a mob, combat or phase variable");
                actions.add(new EventRule.Write(action.choice("op", WRITE_OPS), key,
                        action.number("value", null, -Double.MAX_VALUE, Double.MAX_VALUE)));
            }
            result.add(new EventRule(event, conditions, actions, row.integer("cooldownTicks", 0, 0, 72000)));
        }
        return result;
    }

    private static final class TreeReader {
        private static final Set<String> ACTIONS = Set.of("melee", "cast", "approach", "retreat", "wait");
        private int count;

        BehaviorTree node(CatalogReader row, int depth, boolean guard) {
            if (depth > 8) throw new IllegalArgumentException(row.path + ": maximum behavior depth is 8");
            if (++count > 64) throw new IllegalArgumentException(row.path + ": maximum behavior size is 64 nodes");
            if (row.values.size() != 1) throw new IllegalArgumentException(row.path + ": expected exactly one node key");
            String key = row.values.keySet().iterator().next().toString();
            if (guard) return switch (key) {
                case "condition" -> row.child(key).condition();
                case "event" -> new BehaviorTree.Event(row.choice(key, EVENTS));
                default -> throw row.bad(key, "expected condition or event before the final sequence node");
            };
            return switch (key) {
                case "action" -> new BehaviorTree.Action(row.choice(key, ACTIONS));
                case "routine" -> routine(row.child(key));
                case "selector", "sequence" -> {
                    boolean sequence = key.equals("sequence");
                    var entries = row.rows(key);
                    if (entries.isEmpty()) throw row.bad(key, "expected at least one node");
                    var children = new ArrayList<BehaviorTree>();
                    for (int i = 0; i < entries.size(); i++) {
                        children.add(node(entries.get(i), depth + 1, sequence && i < entries.size() - 1));
                    }
                    yield sequence ? new BehaviorTree.Sequence(children) : new BehaviorTree.Selector(children);
                }
                default -> throw row.bad(key, "expected action, routine, selector or sequence");
            };
        }

        private BehaviorTree.Routine routine(CatalogReader row) {
            row.keys("interruptOnDamage", "parallel");
            var tracks = new ArrayList<BehaviorTree.Track>();
            for (var track : row.boundedRows("parallel", 4)) {
                track.keys("repeat", "steps");
                var steps = new ArrayList<BehaviorTree.Step>();
                for (var step : track.boundedRows("steps", 16)) {
                    step.keys("delayTicks", "action");
                    steps.add(new BehaviorTree.Step(step.integer("delayTicks", 0, 0, 1200), step.choice("action", ACTIONS)));
                }
                tracks.add(new BehaviorTree.Track(track.integer("repeat", 1, 1, 16), steps));
            }
            return new BehaviorTree.Routine(tracks, !row.values.containsKey("interruptOnDamage") || row.flag("interruptOnDamage"));
        }
    }

    private Movement movement(EntityType type, double sight, double keepDistance) {
        var row = values.containsKey("movement") ? child("movement") : new CatalogReader(path + ".movement", Map.of());
        row.keys("strafeRadius", "switchTicks", "investigate", "repathTicks", "mode", "hoverHeight");
        String mode = row.text("mode", "ground");
        boolean compatible = switch (type) {
            case BLAZE -> mode.equals("fly");
            case GUARDIAN, DROWNED -> mode.equals("swim");
            default -> mode.equals("ground") || mode.equals("fly");
        };
        if (!compatible) throw row.bad("mode", "incompatible movement " + mode + " for " + type);
        if (!mode.equals("fly") && row.values.containsKey("hoverHeight"))
            throw row.bad("hoverHeight", "requires fly mode");
        double radius = row.number("strafeRadius", 0, 0, sight);
        if (radius > 0 && radius < Math.max(2, keepDistance))
            throw row.bad("strafeRadius", "must be 0 or at least max(2, keepDistance)");
        return new Movement(radius, row.integer("switchTicks", Movement.DEFAULT.switchTicks(), 10, 1200),
                row.flag("investigate"), row.integer("repathTicks", Movement.DEFAULT.repathTicks(), 5, 100),
                mode, row.number("hoverHeight", 0, 0, 8));
    }

    private Phase phase(String name, double threshold, double sight, Weights baseWeights) {
        double speed = number("speedMultiplier", 1, 0.05, 5);
        double scale = number("scale", 1, 0.25, 4);
        int stagger = values.containsKey("staggerTicks") ? integer("staggerTicks", 0, 1, 1200) : 0;
        if (stagger == 0 && (values.containsKey("breakDamage") || values.containsKey("breakImmunityTicks")))
            throw bad("staggerTicks", "required by break settings");
        double damage = values.containsKey("breakDamage") ? number("breakDamage", null, Double.MIN_VALUE, Double.MAX_VALUE) : 0;
        int immunity = integer("breakImmunityTicks", 0, 0, 1200);
        String guard = optionalId("guard");
        Weights merged = weights(baseWeights);
        boolean hasSkill = values.containsKey("skill");
        boolean hasOptions = values.containsKey("skillLevel") || values.containsKey("skillRange")
                || values.containsKey("target");
        if (values.containsKey("skills")) {
            if (hasSkill || hasOptions) throw bad("skills", "cannot combine with skill, skillLevel, skillRange or target");
            return new Phase(name, threshold, speed, "", 1, 0, "enemy", merged, skills(sight), scale, stagger, guard, damage, immunity);
        }
        if (!hasSkill && hasOptions) throw bad("skill", "required for skillLevel, skillRange or target");
        if (!hasSkill && stagger > 0) throw bad("staggerTicks", "requires skill or skills");
        String skill = hasSkill ? id("skill", text("skill", null)) : "";
        int level = integer("skillLevel", 1, 1, 1000);
        double reach = hasSkill ? range("skillRange", sight) : 0;
        String target = target();
        List<SkillRule> rules = hasSkill ? List.of(new SkillRule(skill, level, target, 0, reach, 0, 0, 0, 1, "", 0)) : List.of();
        return new Phase(name, threshold, speed, skill, level, reach, target, merged, rules, scale, stagger, guard, damage, immunity);
    }

    private List<SkillRule> skills(double sight) {
        var entries = rows("skills");
        if (entries.isEmpty() || entries.size() > 16) throw bad("skills", "expected 1 to 16 rules");
        var rules = new LinkedHashMap<String, SkillRule>();
        for (var row : entries) {
            var rule = row.skill(sight);
            if (rules.putIfAbsent(rule.id(), rule) != null) throw row.bad("id", "duplicate skill " + rule.id());
        }
        for (var row : entries) {
            var rule = rules.get(row.text("id", null));
            if (!rule.after().isEmpty() && !rules.containsKey(rule.after()))
                throw row.bad("after", "unknown predecessor " + rule.after());
        }
        for (var row : entries) {
            String start = row.text("id", null);
            String id = start;
            for (int step = 0; !id.isEmpty() && step < rules.size(); step++) {
                id = rules.get(id).after();
                if (start.equals(id)) throw row.bad("after", "cycle through " + id);
            }
        }
        return List.copyOf(rules.values());
    }

    private SkillRule skill(double sight) {
        keys("id", "level", "target", "minRange", "range", "priority", "intervalTicks", "minHealth", "maxHealth",
                "after", "windowTicks");
        double range = range("range", sight);
        double minHealth = number("minHealth", 0, 0, 1);
        String after = values.containsKey("after") ? id("after", text("after", null)) : "";
        if (after.isEmpty() && values.containsKey("windowTicks"))
            throw bad("windowTicks", "requires after");
        return new SkillRule(id("id", text("id", null)), integer("level", 1, 1, 1000), target(),
                number("minRange", 0, 0, range), range, integer("priority", 0, 0, 100),
                integer("intervalTicks", 0, 0, 72000), minHealth, number("maxHealth", 1, minHealth, 1),
                after, after.isEmpty() ? 0 : integer("windowTicks", 0, 1, 72000));
    }

    private double range(String key, double sight) {
        return number(key, Math.min(12, sight), 0.1, Math.min(64, sight));
    }

    private String target() {
        String target = text("target", "enemy");
        if (!Set.of("enemy", "point", "self", "aim").contains(target))
            throw bad("target", "expected enemy, point, self or aim");
        return target;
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
        keys("mob", "world", "x", "y", "z", "respawnTicks", "limit", "activationRange", "radius", "waveSize",
                "conditions", "searchHeight");
        String mob = text("mob", null);
        if (!mobs.containsKey(mob)) throw bad("mob", "unknown template " + mob);
        int limit = integer("limit", 1, 1, 128);
        return new SpawnPoint(id, mob, text("world", null),
                number("x", null, -29999984, 29999984), number("y", null, -2048, 2048),
                number("z", null, -29999984, 29999984), integer("respawnTicks", 200, 1, 1728000),
                limit, number("activationRange", 32, 1, 128), number("radius", 0, 0, 64),
                integer("waveSize", 1, 1, limit), spawnConditions(), integer("searchHeight", 0, 0, 8));
    }

    private SpawnConditions spawnConditions() {
        if (!values.containsKey("conditions")) return SpawnConditions.DEFAULT;
        var row = child("conditions");
        row.keys("time", "weather", "minLight", "maxLight", "minPlayers", "biome");
        String time = row.text("time", "any");
        if (!Set.of("any", "day", "night").contains(time)) throw row.bad("time", "expected any, day or night");
        String weather = row.text("weather", "any");
        if (!Set.of("any", "clear", "rain", "thunder").contains(weather))
            throw row.bad("weather", "expected any, clear, rain or thunder");
        int low = row.integer("minLight", 0, 0, 15);
        String biome = row.optionalId("biome");
        if (!biome.isEmpty() && !biome.contains(":")) throw row.bad("biome", "expected namespace:biome");
        return new SpawnConditions(time, weather, low, row.integer("maxLight", 15, low, 15),
                row.integer("minPlayers", 1, 1, 128), biome);
    }

    private NaturalRule naturalRule(String id, Map<String, MobTemplate> mobs) {
        keys("world", "source", "mob", "chance", "limit");
        String world = text("world", null);
        EntityType source = enumeration("source", EntityType.class);
        if (!SUPPORTED.contains(source)) throw bad("source", "expected one of " + SUPPORTED);
        String mob = text("mob", null);
        if (!mobs.containsKey(mob)) throw bad("mob", "unknown template " + mob);
        return new NaturalRule(id, world, source, mob, number("chance", 1, 0, 1), integer("limit", 16, 1, 128));
    }

    private CatalogReader child(String key) {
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
