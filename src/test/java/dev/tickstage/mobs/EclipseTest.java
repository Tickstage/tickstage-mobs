package dev.tickstage.mobs;

import dev.tickstage.mobs.config.*;
import java.nio.file.*;
import java.util.*;
import org.bukkit.configuration.InvalidConfigurationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class EclipseTest {
    private void trigger(EventRules rules, long tick, java.util.function.Function<EventRule.Trigger, String> dispatch) {
        rules.run(tick, new Memory(), field -> Double.NaN, (trigger, attacker) -> dispatch.apply(trigger));
    }

    @Test void installAndTrigger(@TempDir Path dir) throws Exception {
        var main = Files.writeString(dir.resolve("mobs.yml"), "mobs: {basic: {entity: HUSK}}");
        var sub = Files.createDirectory(dir.resolve("mobs"));
        Files.copy(Path.of("content/eclipse/mobs.yml"), sub.resolve("eclipse.yml"));
        Files.writeString(sub.resolve("arena.yml"), "spawns: {gate: {mob: 'eclipse:heliarch', world: arena, x: 0, y: 70, z: 0}}");
        var catalog = CatalogFiles.load(main.toFile());
        assertEquals(3, catalog.mobs().size());
        assertEquals(1, catalog.spawns().size());
        var spec = catalog.mobs().get("eclipse:heliarch");
        assertEquals(2, spec.rewards().entries().size());
        assertEquals(6, spec.boss().equipment().size());
        assertEquals(.76, spec.boss().knockbackResistance());
        var combat = spec.combat();
        assertEquals(.35, combat.multiplier("incoming", "player", key -> key.equals("summonDistance.eclipse:anchor") ? 10 : fail()));
        assertEquals(1, combat.multiplier("incoming", "player", key -> 10.01));
        assertEquals(1, combat.multiplier("incoming", "mob", key -> fail()));
        assertEquals(1, combat.multiplier("melee", "player", key -> -1));
        assertEquals(1.5, combat.multiplier("melee", "player", key -> key.equals("targetStacks.eclipse:erosion") ? 1 : fail()));
        assertEquals(2.5, combat.multiplier("melee", "player", key -> 5));
        var link = combat.cues().stream().filter(cue -> cue.event().equals("link")).findFirst().orElseThrow();
        assertEquals("eclipse:anchor", link.id());
        assertEquals(10, link.range());
        assertEquals(0x69f4ff, link.color());
        assertEquals(7, combat.cues().stream().filter(cue -> cue.event().equals("cast")).count());
        assertEquals(3, combat.cues().stream().filter(cue -> cue.event().equals("phase")).count());
        assertEquals(List.of("eclipse_crown_dawn","eclipse_crown_transit","eclipse_crown_totality"),
                spec.phases().stream().map(Phase::fx).toList());
        var rules = new EventRules(spec.rules());
        var offsets = new ArrayList<String>();
        var pulses = new ArrayList<Long>();
        for (long tick = 101; tick < 111; tick++) {
            long now = tick;
            trigger(rules, now, t -> {
                if (t.target().equals("self")) pulses.add(now);
                else offsets.add(t.x() + "/" + t.z());
                return "ACCEPTED";
            });
        }
        assertEquals(List.of("11.0/0.0","-11.0/0.0","0.0/11.0","0.0/-11.0"), offsets);
        assertEquals(List.of(101L,103L,105L,107L,109L), pulses);
        rules.reset();
        trigger(rules, 111, t -> { offsets.add(t.skill()); return "ACCEPTED"; });
        assertEquals(9, offsets.size());
        Files.writeString(sub.resolve("copy.yml"), "lootTables: {eclipse:observatory: []}");
        assertThrows(InvalidConfigurationException.class, () -> CatalogFiles.load(main.toFile()));
    }

    @Test void malformedEffectsNeverPublish() {
        for (String invalid : List.of("rules: [{event: pulse, trigger: {skill: test, target: self}}]",
                "rules: [{event: engage, trigger: {skill: test, target: self, x: 1}}]",
                "rules: [{event: phaseChange, trigger: {skill: test, target: attacker}}]",
                "boss: {meleePerStack: 1}", "boss: {guardReduction: 2}",
                "phases: [{id: open, fx: 'foo:bar'}]"))
            assertThrows(InvalidConfigurationException.class, () -> MobCatalog.parse("mobs: {a: {entity: HUSK, " + invalid + "}}"));
    }

    @Test void replaysOnlyEngageTriggersWhoseSkillChanged() {
        var rules = new EventRules(List.of(
                new EventRule("engage", List.of(), List.of(), 0, new EventRule.Trigger("well", 1, "home", 11, 0)),
                new EventRule("engage", List.of(), List.of(), 0, new EventRule.Trigger("well", 1, "home", -11, 0)),
                new EventRule("engage", List.of(), List.of(), 0, new EventRule.Trigger("other", 1, "self", 0, 0)),
                new EventRule("pulse", List.of(), List.of(), 2, new EventRule.Trigger("pulse", 1, "self", 0, 0))));
        var versions = new HashMap<>(Map.of("well", 1L, "other", 2L, "pulse", 3L));
        var calls = new ArrayList<String>();
        for (int i = 0; i < 10; i++) {
            if (i == 1) versions.put("unrelated", 5L);
            if (i == 3) versions.put("well", 6L);
            if (i == 5) versions.put("well", 0L);
            if (i == 8) versions.put("well", 8L);
            boolean ready = rules.refresh(versions::get);
            assertEquals(i < 5 || i >= 8, ready);
            if (ready) trigger(rules, i, t -> { calls.add(t.skill()); return "ACCEPTED"; });
        }
        assertEquals(6, Collections.frequency(calls, "well"));
        assertEquals(1, Collections.frequency(calls, "other"));
        assertEquals(4, Collections.frequency(calls, "pulse"));
    }

    @Test void transientFailuresRetryOnlyRejectedWellsAndStopAfterSuccess() {
        var rules = new EventRules(List.of(
                new EventRule("engage", List.of(), List.of(), 0, new EventRule.Trigger("well", 1, "home", 11, 0)),
                new EventRule("engage", List.of(), List.of(), 0, new EventRule.Trigger("well", 1, "home", -11, 0))));
        var calls = new ArrayList<Long>();
        var other = new ArrayList<Long>();
        for (long i = 0; i < 1000; i++) {
            long now = i;
            trigger(rules, now, t -> {
                if (t.x() < 0) { other.add(now); return "ACCEPTED"; }
                calls.add(now);
                return switch (calls.size()) {
                    case 1 -> "COOLDOWN";
                    case 2 -> "CONTROLLED";
                    case 3 -> "CAPACITY";
                    default -> "ACCEPTED";
                };
            });
        }
        assertEquals(List.of(0L, 10L, 30L, 70L), calls);
        assertEquals(List.of(0L), other);
    }

    @Test void permanentOrAmbiguousOutcomesDoNotReplayAndRetryExhaustionIsBounded() {
        for (var failure : List.of("ERROR", "INVALID_TARGET", "NOT_AUTHORIZED", "CAPACITY")) {
            var rule = new EventRule("engage", List.of(), List.of(), 0, new EventRule.Trigger("well", 1, "home", 11, 0));
            var rules = new EventRules(List.of(rule));
            var calls = new ArrayList<String>();
            rules.refresh(k -> 1);
            for (int tick = 1; tick < 1000; tick++)
                trigger(rules, tick, t -> { calls.add(t.skill()); return failure; });
            int expected = failure.equals("CAPACITY") ? 7 : 1;
            assertEquals(expected, calls.size());
            rules.refresh(k -> 2);
            trigger(rules, 1000, t -> { calls.add(t.skill()); return "ACCEPTED"; });
            assertEquals(expected + 1, calls.size());
        }
    }
}
