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

class RoutineConfigTest {
    private BehaviorTree tree(String root) throws InvalidConfigurationException {
        return MobCatalog.parse("mobs: {guard: {entity: HUSK, behavior: " + root + "}}")
                .mobs().get("guard").behavior();
    }

    private String repeated(String value, int count) {
        return "[" + String.join(",", Collections.nCopies(count, value)) + "]";
    }

    @ParameterizedTest
    @ValueSource(strings={"melee", "cast", "approach", "retreat", "wait"})
    void defaultsAndSupportedActions(String action) throws Exception {
        var node = tree("{routine: {parallel: [{steps: [{action: " + action + "}]}]}}");
        var step = new BehaviorTree.Step(0, action);
        assertEquals(new BehaviorTree.Routine(List.of(new BehaviorTree.Track(1, List.of(step))), true), node);
    }

    @Test void routineCanEndSequenceAndPreservesOrder() throws Exception {
        var node = MobCatalog.parse("""
                mobs:
                  guard:
                    entity: HUSK
                    behavior:
                      selector:
                        - sequence:
                            - event: engage
                            - routine:
                                interruptOnDamage: false
                                parallel:
                                  - repeat: 2
                                    steps:
                                      - {delayTicks: 10, action: melee}
                                      - {action: cast}
                                  - steps: [{action: wait}]
                        - action: approach
                """).mobs().get("guard").behavior();
        var sequence = (BehaviorTree.Sequence)((BehaviorTree.Selector) node).children().getFirst();
        assertEquals(new BehaviorTree.Routine(List.of(
                new BehaviorTree.Track(2, List.of(new BehaviorTree.Step(10, "melee"), new BehaviorTree.Step(0, "cast"))),
                new BehaviorTree.Track(1, List.of(new BehaviorTree.Step(0, "wait")))), false),
                sequence.children().getLast());
    }

    @Test void groupsAndStepsRespectMaximumSizesAndDelays() throws Exception {
        String step = "{delayTicks: 1200, action: wait}";
        String track = "{repeat: 16, steps: " + repeated(step, 16) + "}";
        String routine = "{routine: {parallel: %s}}";
        var tree = (BehaviorTree.Routine) tree(routine.formatted(repeated(track, 4)));
        assertEquals(4, tree.parallel().size());
        assertEquals(16, tree.parallel().getLast().repeat());
        assertEquals(16, tree.parallel().getLast().steps().size());
        assertEquals(1200, tree.parallel().getLast().steps().getLast().delayTicks());
        assertThrows(InvalidConfigurationException.class, () -> tree(routine.formatted(repeated(track, 5))));
        assertThrows(InvalidConfigurationException.class,
                () -> tree(routine.formatted("[{steps: " + repeated(step, 17) + "}]")));
    }

    @Test void routineCannotBeUsedAsGuard() {
        assertThrows(InvalidConfigurationException.class, () -> tree(
                "{sequence: [{routine: {parallel: [{steps: [{action: melee}]}]}}, {action: wait}]}"));
    }

    @ParameterizedTest
    @CsvSource(delimiter='|', value={
            "[] | routine",
            "{} | routine.parallel",
            "{parallel: []} | routine.parallel",
            "{parallel: [{}]} | parallel[0].steps",
            "{parallel: [{steps: []}]} | parallel[0].steps",
            "{parallel: [{steps: [{}]}]} | steps[0].action",
            "{parallel: [{steps: [{action: jump}]}]} | steps[0].action",
            "{parallel: [{steps: [{action: wait, delayTicks: -1}]}]} | steps[0].delayTicks",
            "{parallel: [{steps: [{action: wait, delayTicks: 1201}]}]} | steps[0].delayTicks",
            "{parallel: [{steps: [{action: wait, delayTicks: 1.2}]}]} | steps[0].delayTicks",
            "{parallel: [{steps: [{action: wait, repeat: 2}]}]} | steps[0].repeat",
            "{parallel: [{steps: [{action: wait}], repeat: 0}]} | parallel[0].repeat",
            "{parallel: [{steps: [{action: wait}], repeat: 17}]} | parallel[0].repeat",
            "{parallel: [{steps: [{action: wait}], repeat: 1.5}]} | parallel[0].repeat",
            "{parallel: [{steps: [{action: wait}], delayTicks: 1}]} | parallel[0].delayTicks",
            "{parallel: [{steps: [{action: wait}]}], interruptOnDamage: 1} | routine.interruptOnDamage",
            "{parallel: [{steps: [{action: wait}]}], cancel: true} | routine.cancel"
    })
    void badNodesReportPaths(String options, String path) {
        var error = assertThrows(InvalidConfigurationException.class, () -> tree("{routine: " + options + "}"));
        assertTrue(error.getMessage().contains("guard.behavior.routine"), error::getMessage);
        assertTrue(error.getMessage().contains(path), error::getMessage);
    }
}
