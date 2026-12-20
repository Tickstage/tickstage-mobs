package dev.tickstage.mobs;

import dev.tickstage.mobs.ai.BehaviorTree.Condition;
import dev.tickstage.mobs.config.EventRule;
import dev.tickstage.mobs.config.EventRule.Write;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static dev.tickstage.mobs.MobsApi.Scope.*;
import static org.junit.jupiter.api.Assertions.*;

class EventRulesTest {
    private final Memory memory = new Memory();
    private static final Set<String> DAMAGE = Set.of("damaged");

    private static EventRule rule(int cooldown, Write... actions) {
        return new EventRule("damaged", List.of(), List.of(actions), cooldown);
    }

    private void apply(EventRules rules, long tick, Set<String> events, double health, double distance, long elapsed, Memory state) {
        for (var event : List.of("engage", "damaged", "pulse"))
            if (events.contains(event)) rules.fire(tick, new EventRules.Signal(event), state, field -> switch (field) {
                case "health" -> health;
                case "distance" -> distance;
                case "combatTicks" -> elapsed;
                default -> state.read(field);
            }, (trigger, actor) -> fail());
    }

    private void damage(EventRules rules, long tick) {
        apply(rules, tick, DAMAGE, .5, 3, 20, memory);
    }

    @Test void conditionsUseObservedFactsAndEarlierRulesInDeclarationOrder() {
        var first = rule(0, new Write("set", "mob.counter", 2), new Write("multiply", "mob.counter", 3),
                new Write("add", "mob.counter", -1));
        var second = new EventRule("pulse", List.of(new Condition("health", "le", .5),
                new Condition("distance", "lt", 4), new Condition("combatTicks", "ge", 20),
                new Condition("mob.counter", "eq", 5), new Condition("phase.ready", "ne", 1)),
                List.of(new Write("add", "combat.combo.total", 1)), 0);
        var rules = new EventRules(List.of(first, second));
        var both = Set.of("pulse", "damaged");
        apply(rules, 5, both, .5, 3, 20, memory);
        assertEquals(5, memory.read("mob.counter"));
        assertEquals(1, memory.read("combat.combo.total"));
        apply(rules, 6, both, .6, 3, 20, memory);
        apply(rules, 7, both, .5, 4, 20, memory);
        apply(rules, 8, both, .5, 3, 19, memory);
        apply(rules, 9, Set.of("engage"), .5, 3, 20, memory);
        assertEquals(1, memory.read("combat.combo.total"));
        assertTrue(rules.trace().contains("ruleHits=5 ruleFailures=0"));
    }

    @Test void cooldownIsLocalToEachDeclarationAndEachActor() {
        var duplicated = rule(10, new Write("add", "mob.hits", 1));
        var definitions = List.of(duplicated, duplicated);
        var rules = new EventRules(definitions);
        damage(rules, 0);
        damage(rules, 9);
        assertEquals(2, memory.read("mob.hits"));
        damage(rules, 10);
        assertEquals(4, memory.read("mob.hits"));
        rules.reset();
        damage(rules, 11);
        assertEquals(6, memory.read("mob.hits"));
        assertTrue(rules.trace().contains("ruleHits=6"));
        var other = new Memory();
        apply(new EventRules(definitions), 11, DAMAGE, 1, 1, 1, other);
        assertEquals(2, other.read("mob.hits"));
    }

    @Test void overflowRollsBackAllScopesWithoutStartingCooldownOrSuppressingOtherRules() {
        memory.write(MOB, "number", Double.MAX_VALUE);
        var transaction = rule(40, new Write("set", "combat.flag", 1), new Write("set", "phase.flag", 2),
                new Write("multiply", "mob.number", 2));
        var watch = new EventRule("damaged", List.of(new Condition("combat.flag", "eq", 0)),
                List.of(new Write("add", "mob.rejected", 1)), 0);
        var rules = new EventRules(List.of(transaction, watch));
        damage(rules, 0);
        assertEquals(0, memory.read("combat.flag"));
        assertEquals(0, memory.read("phase.flag"));
        assertEquals(Double.MAX_VALUE, memory.read("mob.number"));
        assertEquals(1, memory.read("mob.rejected"));
        assertTrue(rules.trace().contains("ruleHits=1 ruleFailures=1"));
        memory.write(MOB, "number", 3);
        damage(rules, 1);
        assertEquals(6, memory.read("mob.number"));
        assertEquals(1, memory.read("combat.flag"));
        assertEquals(2, memory.read("phase.flag"));
        assertEquals(1, memory.read("mob.rejected"));
        damage(rules, 2);
        assertEquals(6, memory.read("mob.number"));
    }

    @Test void capacityFailurePreservesPreviousValuesAndRetryCanReuseFreedSlot() {
        for (int i = 0; i < 64; i++) assertTrue(memory.write(PHASE, "x" + i, 1));
        var rules = new EventRules(List.of(rule(60, new Write("add", "phase.x1", 3),
                new Write("set", "mob.y", 7), new Write("set", "phase.z", 10))));
        damage(rules, 50);
        assertEquals(1, memory.read("phase.x1"));
        assertEquals(0, memory.read("mob.y"));
        assertEquals(0, memory.read("phase.z"));
        assertTrue(memory.write(PHASE, "x0", 0));
        damage(rules, 51);
        assertEquals(4, memory.read("phase.x1"));
        assertEquals(7, memory.read("mob.y"));
        assertEquals(10, memory.read("phase.z"));
        assertEquals(64, memory.snapshot(PHASE).size());
    }

    @Test void invalidComparisonInputCannotMatchEvenForNotEqual() {
        var rule = new EventRule("damaged", List.of(new Condition("distance", "ne", 0)),
                List.of(new Write("set", "mob.ok", 1)), 30);
        var rules = new EventRules(List.of(rule));
        apply(rules, 1, DAMAGE, 1, Double.NaN, 0, memory);
        assertEquals(0, memory.read("mob.ok"));
        damage(rules, 2);
        assertEquals(1, memory.read("mob.ok"));
    }

    @Test void zeroRemovesKeysAndInvalidActionsFailClosed() {
        var rules = new EventRules(List.of(
                rule(0, new Write("set", "mob.x", 1), new Write("multiply", "mob.x", 0)),
                rule(0, new Write("set", "mob.y", 1), new Write("bad", "mob.x", 3)),
                rule(0, new Write("set", "phase.bad key", 1)),
                rule(0, new Write("set", "invalid.x", 2))));
        damage(rules, 1);
        assertTrue(memory.snapshot(MOB).isEmpty());
        assertTrue(memory.snapshot(PHASE).isEmpty());
        assertTrue(rules.trace().contains("ruleHits=1 ruleFailures=3"));
    }
}
