package dev.tickstage.mobs.config;

import dev.tickstage.mobs.ai.BehaviorTree;
import java.util.Collections;
import java.util.List;
import org.bukkit.configuration.InvalidConfigurationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class EventRuleConfigTest {
    private static final String WRITE = "{op: add, key: combat.hits, value: 1}";
    private static final String CONDITION = "{field: distance, op: le, value: 8}";
    private static final String RULE = "{event: pulse, actions: [" + WRITE + "]}";

    private List<EventRule> rules(String content) throws InvalidConfigurationException {
        return CatalogReader.parse("mobs: {guard: {entity: HUSK, rules: " + content + "}}")
                .mobs().get("guard").rules();
    }

    @Test void defaultAndInheritedRulesAreImmutableAndOrdered() throws Exception {
        var templates = CatalogReader.parse("""
                mobs:
                  base: {entity: HUSK}
                  parent:
                    extends: base
                    rules:
                      - event: damaged
                        conditions:
                          - {field: health, op: le, value: 0.5}
                          - {field: mob.x_1.rate, op: ne, value: -1}
                        actions:
                          - {op: set, key: phase.state, value: 3}
                          - {op: multiply, key: phase.state, value: 0.5}
                        cooldownTicks: 72000
                      - event: pulse
                        actions:
                          - {op: add, key: combat.hits, value: 1}
                  child: {extends: parent}
                """).mobs();
        assertTrue(templates.get("base").rules().isEmpty());
        var list = templates.get("child").rules();
        assertEquals(templates.get("parent").rules(), list);
        assertEquals(List.of(
                new EventRule("damaged", List.of(new BehaviorTree.Condition("health", "le", 0.5),
                        new BehaviorTree.Condition("mob.x_1.rate", "ne", -1)),
                        List.of(new EventRule.Write("set", "phase.state", 3),
                                new EventRule.Write("multiply", "phase.state", 0.5)), 72000),
                new EventRule("pulse", List.of(), List.of(new EventRule.Write("add", "combat.hits", 1)), 0)), list);
        assertThrows(UnsupportedOperationException.class, list::clear);
        assertThrows(UnsupportedOperationException.class, list.getFirst().conditions()::clear);
        assertThrows(UnsupportedOperationException.class, list.getFirst().actions()::clear);
    }

    private String repeated(String value, int count) {
        return "[" + String.join(",", Collections.nCopies(count, value)) + "]";
    }

    @Test void countsAreBounded() throws Exception {
        assertEquals(32, rules(repeated(RULE, 32)).size());
        assertThrows(InvalidConfigurationException.class, () -> rules(repeated(RULE, 33)));
        String text = "[{event: pulse, conditions: %s, actions: %s}]";
        assertEquals(8, rules(text.formatted(repeated(CONDITION, 8), repeated(WRITE, 8))).getFirst().actions().size());
        for (int n : List.of(0, 9)) {
            assertThrows(InvalidConfigurationException.class, () -> rules(text.formatted(repeated(CONDITION, n), repeated(WRITE, 1))));
            assertThrows(InvalidConfigurationException.class, () -> rules(text.formatted(repeated(CONDITION, 1), repeated(WRITE, n))));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"pulse", "engage", "phaseChange", "damaged", "released", "targetChange"})
    void supportedEvents(String event) throws Exception {
        assertEquals(event, rules("[" + RULE.replace("pulse", event) + "]").getFirst().event());
    }

    @Test void pulseIsNotABehaviorGuard() {
        assertThrows(InvalidConfigurationException.class, () -> CatalogReader.parse(
                "mobs: {guard: {entity: HUSK, behavior: {sequence: [{event: pulse}, {action: wait}]}}}"));
    }

    @Test void boundedVariableKey() throws Exception {
        String text = "[" + RULE.replace("combat.hits", "mob." + "a".repeat(48)) + "]";
        assertEquals(1, rules(text).size());
        assertThrows(InvalidConfigurationException.class, () -> rules(text.replace("mob.", "mob.a")));
    }

    @ParameterizedTest
    @CsvSource(delimiter='|', value={
            "[] | rules",
            "{} | rules",
            "[{}] | rules[0].event",
            "[{event: pulse}] | rules[0].actions",
            "[{event: gone}] | rules[0].event",
            "[{event: pulse, actions: [{op: set, key: health, value: 1}]}] | actions[0].key",
            "[{event: pulse, actions: [{op: set, key: target.hp, value: 1}]}] | actions[0].key",
            "[{event: pulse, actions: [{op: sub, key: mob.x, value: 1}]}] | actions[0].op",
            "[{event: pulse, actions: [{op: add, key: mob.x}]}] | actions[0].value",
            "[{event: pulse, actions: [{op: set, key: combat.x, value: .inf}]}] | actions[0].value",
            "[{event: pulse, actions: [{op: set, key: phase.x, value: .nan}]}] | actions[0].value",
            "[{event: pulse, conditions: [{field: unknown, op: ge, value: 1}]}] | conditions[0].field",
            "[{event: pulse, conditions: [{field: health, op: eq, value: .nan}]}] | conditions[0].value",
            "[{event: pulse, conditions: [{field: health, op: add, value: 1}]}] | conditions[0].op",
            "[{event: pulse, actions: [{op: add, key: mob.x, value: 1}], cooldownTicks: -1}] | rules[0].cooldownTicks",
            "[{event: pulse, actions: [{op: add, key: mob.x, value: 1}], cooldownTicks: 2.5}] | rules[0].cooldownTicks",
            "[{event: pulse, actions: [{op: add, key: mob.x, value: 1}], cooldownTicks: 72001}] | rules[0].cooldownTicks",
            "[{event: pulse, cooldown: 1}] | rules[0].cooldown"
    })
    void rejectsInvalidRuleWithPath(String input, String path) {
        var error = assertThrows(InvalidConfigurationException.class, () -> rules(input));
        assertTrue(error.getMessage().contains(path), error::getMessage);
    }
}
