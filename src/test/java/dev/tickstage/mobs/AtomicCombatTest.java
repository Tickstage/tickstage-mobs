package dev.tickstage.mobs;

import dev.tickstage.mobs.config.EventRule;
import dev.tickstage.mobs.config.MobCatalog;
import java.util.*;
import org.bukkit.configuration.InvalidConfigurationException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AtomicCombatTest {
    private static final UUID FIRST = new UUID(1, 1), SECOND = new UUID(2, 2), THIRD = new UUID(3, 3);

    private static TargetRanking ranking(String sort, int rank) {
        return new TargetRanking(new EventRule.Selection(sort, rank, 2, 12, List.of()));
    }

    @Test void stableRankAndOrdering() {
        for (String sort : List.of("nearest", "farthest", "threat", "lowestHealth")) {
            var ranking = ranking(sort, 2);
            ranking.offer(THIRD, 5, .2, 8);
            assertNull(ranking.selected());
            ranking.offer(SECOND, 5, .2, 8);
            ranking.offer(FIRST, 5, .2, 8);
            assertEquals(SECOND, ranking.selected());
        }
    }

    @Test void targetingFiltersBeforeRankingAndCountsOnlyPositiveThreat() {
        var expectations = Map.of("nearest", FIRST, "farthest", THIRD, "threat", SECOND, "lowestHealth", THIRD);
        expectations.forEach((sort, expected) -> {
            var ranking = ranking(sort, 1);
            ranking.offer(FIRST, 2, .9, 0);
            ranking.offer(THIRD, 12, .2, 4);
            ranking.offer(SECOND, 6, .4, 9);
            ranking.offer(new UUID(0, 0), 1, .01, 100);
            ranking.offer(new UUID(0, 1), 12.01, .02, 100);
            assertEquals(expected, ranking.selected());
        });
        var second = ranking("threat", 2);
        second.offer(THIRD, 6, .2, 2);
        second.offer(SECOND, 7, .4, 0);
        assertNull(second.selected());
        second.offer(FIRST, 2, .9, 2);
        assertEquals(THIRD, second.selected());
    }

    @Test void rangeAndStatusFiltersSurviveParsing() throws Exception {
        var template = MobCatalog.parse("""
                mobs:
                  beast:
                    entity: HUSK
                    rules:
                      - event: engage
                        trigger:
                          skill: trial:bolt
                          target: participant
                          sort: lowestHealth
                          rank: 2
                          minRange: 2
                          range: 14
                          filters:
                            - {field: targetStacks.trial:mark, op: ge, value: 2}
                            - {field: targetHealth, op: le, value: 0.7}
                    phases:
                      - id: first
                        summon: {mob: trial:ally, radius: 3, count: 2}
                  trial:ally: {entity: HUSK}
                """).mobs().get("beast");
        assertEquals(2, template.phases().getFirst().summon().count());
        var trigger = template.rules().getFirst().trigger();
        assertTrue(trigger.directed());
        var selection = trigger.selection();
        assertEquals("lowestHealth", selection.sort());
        assertEquals(2, selection.rank());
        assertEquals(2, selection.minRange());
        assertEquals(14, selection.range());
        assertEquals("targetStacks.trial:mark", selection.filters().getFirst().field());
        assertEquals("targetHealth", selection.filters().getLast().field());
    }

    @Test void malformedSelectionsAreRejected() {
        for (var field : List.of("sort: north", "rank: 17", "rank: 0", "range: 65", "range: 3, minRange: 4",
                "filters: []", "x: 1", "filters: [{field: damage, op: le, value: 5}]"))
            assertThrows(InvalidConfigurationException.class, () -> MobCatalog.parse(
                    "mobs: {a: {entity: HUSK, rules: [{event: engage, trigger: {skill: x, target: participant, " + field + "}}]}}"));
        assertThrows(InvalidConfigurationException.class, () -> MobCatalog.parse(
                "mobs: {a: {entity: HUSK, rules: [{event: engage, trigger: {skill: x, target: target, rank: 2}}]}}"));
    }

    @Test void combinedModifiersHaveGlobalCapAndFailClosedForMissingFacts() throws Exception {
        var spec = MobCatalog.parse("""
                mobs:
                  beast:
                    entity: HUSK
                    combat:
                      modifiers:
                        - {event: incoming, source: player, multiplier: 8}
                        - {event: incoming, source: player, conditions: [{field: distance, op: le, value: 4}], multiplier: 4}
                        - {event: melee, multiplier: 0.75, stacks: trial:mark, perStack: -0.25, cap: 8}
                """).mobs().get("beast").combat();
        assertEquals(16, spec.multiplier("incoming", "player", field -> 4));
        assertEquals(8, spec.multiplier("incoming", "player", field -> Double.NaN));
        assertEquals(1, spec.multiplier("incoming", "environment", field -> fail()));
        assertEquals(1, spec.multiplier("melee", "player", field -> Double.NaN));
        assertEquals(.25, spec.multiplier("melee", "player", field -> 2));
        assertEquals(0, spec.multiplier("melee", "player", field -> 5));
    }

    @Test void cueAndModifierValidationRejectUnboundedOrInapplicableSettings() {
        for (String item : List.of("modifiers: [{event: incoming, multiplier: 17}]",
                "modifiers: [{event: incoming, multiplier: -1}]", "modifiers: [{event: melee, cap: 1}]",
                "modifiers: [{event: melee, stacks: demo:test}]", "modifiers: [{event: melee, perStack: 1}]",
                "modifiers: [{event: melee, conditions: [{field: summonDistance./, op: le, value: 1}], multiplier: 2}]",
                "cues: [{event: idle, id: ghost, text: invalid}]", "cues: [{event: cast, text: abc, color: 290}]",
                "cues: [{event: link, id: z, range: 65}]", "cues: [{event: stacks, text: invalid}]",
                "cues: [{event: idle, sound: 'x;invalid'}]", "cues: [{event: phase, progress: true}]",
                "cues: [{event: cast, text: title, subtitle: invalid}]"))
            assertThrows(InvalidConfigurationException.class, () -> MobCatalog.parse("mobs: {a: {entity: HUSK, combat: {" + item + "}}}"), item);
        assertEquals("", CombatFeedback.progress(2, 0));
        assertEquals("▮▮▮▮▯▯▯▯ ", CombatFeedback.progress(5, 10));
        assertEquals("▮▮▮▮▮▮▮▮ ", CombatFeedback.progress(11, 10));
    }
}
