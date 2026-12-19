package dev.tickstage.mobs;

import dev.tickstage.mobs.ai.BehaviorTree.*;
import dev.tickstage.mobs.ai.Brain;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ReactionTest {
    private final Memory memory = new Memory();
    private final Brain.Decision move = new Brain.Decision(Brain.Action.APPROACH, UUID.randomUUID(),
            List.of(new Brain.Score(Brain.Action.APPROACH, 1, "open")));

    @Test void signalIsConsumedExactlyOnce() {
        var controller = new Reaction(new Sequence(List.of(new Event("damaged"), new Action("wait"))));
        controller.signal("damaged");
        controller.signal("damaged");
        assertEquals(Brain.Action.WAIT, controller.apply(move, 1, 5, 0, memory).action());
        assertSame(move, controller.apply(move, 1, 5, 5, memory));
        controller.signal("damaged");
        controller.skip();
        assertSame(move, controller.apply(move, 1, 5, 10, memory));
    }

    @Test void externalVariablesRespectScopeAndReset() {
        var controller = new Reaction(new Sequence(List.of(new Condition("phase.gate.x","ge",2),
                new Condition("combatTicks","gt",10), new Action("wait"))));
        memory.write(MobsApi.Scope.PHASE, "gate.x", 2);
        assertSame(move, controller.apply(move, 1, 5, 10, memory));
        assertNotSame(move, controller.apply(move, 1, 5, 15, memory));
        memory.nextPhase();
        assertSame(move, controller.apply(move, 1, 5, 20, memory));
    }
}
