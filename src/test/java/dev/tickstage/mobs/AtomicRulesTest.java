package dev.tickstage.mobs;

import dev.tickstage.mobs.ai.SkillPlanner;
import dev.tickstage.mobs.config.MobCatalog;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.bukkit.configuration.InvalidConfigurationException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class AtomicRulesTest {
    private final Memory memory = new Memory();
    private static final String SOURCE = """
            mobs:
              unit:
                entity: HUSK
                rules:
                  - event: damaged
                    conditions: [{field: damage, op: gt, value: 0}, {field: attackerDistance, op: le, value: 16}]
                    actions: [{op: add, key: combat.hits, value: 1}]
                  - event: damaged
                    conditions: [{field: combat.hits, op: ge, value: 3}]
                    actions: [{op: set, key: combat.hits, value: 0}]
                    trigger: {skill: trial:counter, target: attacker}
                  - event: phaseChange
                    conditions: [{field: phaseIndex, op: eq, value: 1}]
                    trigger: {skill: trial:storm, target: target}
                phases:
                  - id: first
                    skills:
                      - id: trial:bolt
                        conditions: [{field: targetStacks.trial:mark, op: ge, value: 2}]
                        staggerTicks: 5
                        breakDamage: 3
                      - id: trial:counter
                  - id: second
                    threshold: 0.5
                    summon: {mob: minion, count: 3, radius: 5}
              minion:
                entity: HUSK
            """;

    private EventRules rules() throws Exception {
        return new EventRules(MobCatalog.parse(SOURCE).mobs().get("unit").rules());
    }

    @Test void keepsDistinctHitsWithCorrectAttackerAndFiltersBeforeCounting() throws Exception {
        var rules = rules();
        var ids = List.of(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID());
        var recipients = new ArrayList<UUID>();
        rules.signal(new EventRules.Signal("damaged", ids.getFirst(), 1, 17));
        rules.signal(new EventRules.Signal("damaged", ids.getFirst(), 0, 1));
        for (UUID id : ids) rules.signal(new EventRules.Signal("damaged", id, 1, 4));
        rules.run(1, memory, memory::read, (trigger, source) -> {
            assertEquals("attacker", trigger.target());
            recipients.add(source);
            return "ACCEPTED";
        });
        assertEquals(List.of(ids.getLast()), recipients);
        assertEquals(0, memory.read("combat.hits"));
        rules.run(2, memory, memory::read, (t, a) -> fail());
    }

    @Test void unacceptedCounterDoesNotConsumeWritesAndReentrancyIsBounded() throws Exception {
        var rules = rules();
        var signal = new EventRules.Signal("damaged", UUID.randomUUID(), 2, 2);
        for (int i = 0; i < 3; i++) rules.signal(signal);
        rules.run(8, memory, memory::read, (trigger, source) -> {
            rules.signal(signal);
            return "BUSY";
        });
        assertEquals(3, memory.read("combat.hits"));
        rules.run(8, memory, memory::read, (t, a) -> fail());
        rules.run(9, memory, memory::read, (t, a) -> "ACCEPTED");
        assertEquals(0, memory.read("combat.hits"));
    }

    @Test void revisionReplaysOnlySkillNotConditionalWrites() throws Exception {
        var rules = new EventRules(MobCatalog.parse("""
                mobs:
                  unit:
                    entity: HUSK
                    rules:
                      - event: engage
                        conditions: [{field: combat.start, op: eq, value: 0}]
                        actions: [{op: add, key: combat.start, value: 1}]
                        trigger: {skill: trial:start, target: self}
                """).mobs().get("unit").rules());
        var calls = new ArrayList<String>();
        long tick = 0;
        for (long version : new long[]{1, 1, 2, 0, 3}) {
            if (rules.refresh(id -> version))
                rules.run(++tick, memory, memory::read, (t, a) -> {
                    calls.add(t.skill());
                    return "ACCEPTED";
                });
        }
        assertEquals(1, memory.read("combat.start"));
        assertEquals(3, calls.size());
        rules.invalidate();
        rules.refresh(id -> 3);
        rules.run(8, memory, memory::read, (t, a) -> "ACCEPTED");
        assertEquals(1, memory.read("combat.start"));
    }

    @Test void phaseTriggerAndPerSkillConditionKeepIndependentBreakSettings() throws Exception {
        var phases = MobCatalog.parse(SOURCE).mobs().get("unit").phases();
        assertEquals(3, phases.getLast().summon().count());
        assertEquals(5, phases.getLast().summon().radius());
        var pool = phases.getFirst().skills();
        var planner = new SkillPlanner();
        assertEquals(0, planner.select(4, 2, 1, pool, id -> 0, key -> 1).staggerTicks());
        assertTrue(planner.trace().contains("CONDITION"));
        assertEquals(5, planner.select(5, 2, 1, pool, id -> 0, key -> 2).staggerTicks());
        var rules = rules();
        rules.signal(new EventRules.Signal("phaseChange"));
        rules.run(5, memory, key -> 0, (t, a) -> fail());
        rules.signal(new EventRules.Signal("phaseChange"));
        rules.run(6, memory, key -> 1, (t, a) -> "ACCEPTED");
        assertTrue(rules.trace().contains("trial:storm/ACCEPTED"));
    }

    @Test void limitsAndResetDiscardPendingEvents() throws Exception {
        var rules = rules();
        for (int i = 0; i < 65; i++) rules.signal(new EventRules.Signal("damaged", UUID.randomUUID(), 1, 1));
        assertTrue(rules.trace().contains("droppedEvents=1"));
        rules.reset();
        rules.run(3, memory, memory::read, (t, a) -> fail());
        assertEquals(0, memory.read("combat.hits"));
    }

    @Test void malformedConditionsAndTargetsAreRejected() {
        for (var bad : List.of(SOURCE.replace("field: phaseIndex", "field: damage"),
                SOURCE.replace("field: targetStacks.trial:mark", "field: attackerDistance"),
                SOURCE.replace("target: target", "target: attacker"),
                SOURCE.replace("target: attacker", "target: attacker, x: 2"),
                SOURCE.replace("field: targetStacks.trial:mark", "field: targetStacks.bad/"),
                SOURCE.replace("count: 3", "count: 9")))
            assertThrows(InvalidConfigurationException.class, () -> MobCatalog.parse(bad));
    }
}
