package dev.tickstage.mobs;

import dev.tickstage.mobs.ai.*;
import dev.tickstage.mobs.config.EventRule;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RulesIntegrationTest {
    @Test void writesAreAvailableToTreeOnSameTickEvenWithoutPreviousSelection() {
        var memory = new Memory();
        var rule = new EventRule("damaged", List.of(), List.of(new EventRule.Write("add","combat.count",1)), 0);
        var condition = new BehaviorTree.Condition("combat.count","eq",1);
        var tree = new BehaviorTree.Sequence(List.of(condition,new BehaviorTree.Action("wait")));
        var controller = new Reaction(tree);
        var rules = new EventRules(List.of(rule));
        var action = new Brain.Decision(Brain.Action.APPROACH, UUID.randomUUID(), List.of());
        rules.signal(new EventRules.Signal("damaged"));
        rules.run(5, memory, memory::read, (t, a) -> fail());
        assertEquals(Brain.Action.WAIT, controller.apply(action, .5, 3, 0, memory, 5, true).action());
        rules.signal(new EventRules.Signal("damaged"));
        rules.run(10, memory, memory::read, (t, a) -> fail());
        assertSame(action, controller.apply(action, .4, 3, 5, memory, 10, false));
        assertEquals(2, memory.read("combat.count"));
        assertSame(action, controller.apply(action, .4, 3, 10, memory, 15, true));
    }
}
