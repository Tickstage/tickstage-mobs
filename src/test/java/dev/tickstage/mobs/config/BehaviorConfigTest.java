package dev.tickstage.mobs.config;

import dev.tickstage.mobs.ai.BehaviorTree;
import java.util.Collections;
import java.util.List;
import org.bukkit.configuration.InvalidConfigurationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class BehaviorConfigTest {
    private BehaviorTree tree(String root) throws InvalidConfigurationException {
        return CatalogReader.parse("mobs: {guard: {entity: HUSK, behavior: " + root + "}}")
                .mobs().get("guard").behavior();
    }

    @Test void absentByDefault() throws Exception {
        assertNull(CatalogReader.parse("mobs: {guard: {entity: HUSK}}").mobs().get("guard").behavior());
        assertEquals(new BehaviorTree.Action("approach"), tree("{action: approach}"));
    }

    @Test void nestedGuardsAndChoicesRetainAuthoredOrder() throws Exception {
        var behavior = CatalogReader.parse("""
                mobs:
                  guard:
                    entity: HUSK
                    behavior:
                      selector:
                        - sequence:
                            - event: damaged
                            - condition: {field: health, op: le, value: 0.4}
                            - selector:
                                - action: retreat
                                - action: cast
                        - action: melee
                """).mobs().get("guard").behavior();
        assertEquals(new BehaviorTree.Selector(List.of(
                new BehaviorTree.Sequence(List.of(new BehaviorTree.Event("damaged"),
                        new BehaviorTree.Condition("health", "le", 0.4),
                        new BehaviorTree.Selector(List.of(new BehaviorTree.Action("retreat"),
                                new BehaviorTree.Action("cast"))))),
                new BehaviorTree.Action("melee"))), behavior);
    }

    @ParameterizedTest
    @ValueSource(strings={"engage", "damaged", "phaseChange", "targetChange", "released"})
    void eventNames(String event) throws Exception {
        assertNotNull(tree("{sequence: [{event: " + event + "}, {action: wait}]}"));
    }

    @ParameterizedTest
    @ValueSource(strings={"health", "distance", "combatTicks", "phase.count", "combat.a1-b_c.d", "mob.x"})
    void fieldsAndOperators(String field) throws Exception {
        for (String op : List.of("gt", "ge", "lt", "le", "eq", "ne")) {
            assertNotNull(tree("{sequence: [{condition: {field: " + field + ", op: " + op
                    + ", value: -1.2}}, {action: wait}]}"));
        }
    }

    @Test void variableKeysUseMemoryLimit() throws Exception {
        String prefix = "{sequence: [{condition: {field: phase.";
        String suffix = ", op: gt, value: 0}}, {action: cast}]}";
        assertNotNull(tree(prefix + "x".repeat(48) + suffix));
        assertThrows(InvalidConfigurationException.class, () -> tree(prefix + "x".repeat(49) + suffix));
    }

    @Test void eightLevelsAndSixtyFourTotalNodes() throws Exception {
        String branch = "{selector: [".repeat(7) + "{action: wait}" + "]}".repeat(7);
        assertNotNull(tree(branch));
        assertThrows(InvalidConfigurationException.class, () -> tree("{selector: [" + branch + "]}"));
        String leaves = String.join(",", Collections.nCopies(62, "{action: wait}"));
        assertNotNull(tree("{selector: [{selector: [" + leaves + "]}]}"));
        assertThrows(InvalidConfigurationException.class,
                () -> tree("{selector: [{selector: [" + leaves + "]}, {action: wait}]}"));
    }

    @ParameterizedTest
    @ValueSource(strings={
            "true", "{}", "[]", "{selector: []}", "{sequence: []}", "{selector: 1}",
            "{action: attack}", "{action: wait, event: engage}", "{event: engage}",
            "{selector: [{event: released}]}", "{sequence: [{action: melee}, {action: cast}]}",
            "{sequence: [{selector: [{action: melee}]}, {action: cast}]}",
            "{sequence: [{event: nope}, {action: wait}]}",
            "{sequence: [{event: damaged}, {event: released}]}",
            "{sequence: [{condition: {field: mob.X, op: gt, value: 1}}, {action: melee}]}",
            "{sequence: [{condition: {field: target.x, op: gt, value: 1}}, {action: melee}]}",
            "{sequence: [{condition: {field: health, op: ge}}, {action: melee}]}",
            "{sequence: [{condition: {field: health, op: equal, value: 1}}, {action: melee}]}",
            "{sequence: [{condition: {field: distance, op: ne, value: .nan}}, {action: wait}]}",
            "{sequence: [{condition: {field: distance, op: ne, value: .inf}}, {action: wait}]}",
            "{sequence: [{condition: {field: health, op: eq, value: 1, extra: 1}}, {action: wait}]}"
    })
    void malformedTreeIsRejectedWithPath(String input) {
        var error = assertThrows(InvalidConfigurationException.class, () -> tree(input));
        assertTrue(error.getMessage().contains("guard.behavior"), error::getMessage);
    }
}
