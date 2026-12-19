package dev.tickstage.mobs;

import dev.tickstage.mobs.ai.BehaviorTree.*;
import dev.tickstage.mobs.ai.Brain;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RoutineIntegrationTest {
    private final Memory memory = new Memory();
    private final Brain.Decision move = new Brain.Decision(Brain.Action.APPROACH, UUID.randomUUID(),
            List.of(new Brain.Score(Brain.Action.APPROACH, 1, "open")));
    private Reaction onEngage() {
        var track = new Track(2,List.of(new Step(20,"approach")));
        var tree = new Sequence(List.of(new Event("engage"),new Routine(List.of(track),true)));
        var reaction = new Reaction(tree);
        reaction.signal("engage");
        assertEquals(Brain.Action.WAIT,reaction.apply(move,1,12,0,memory).action());
        return reaction;
    }

    @Test void phaseTargetAndVisibilityInvalidateScheduledAction() {
        for (String event : List.of("phaseChange","targetChange","lostSight","reset")) {
            var reaction = onEngage();
            switch (event) {
                case "lostSight" -> reaction.skip();
                case "reset" -> reaction.reset();
                default -> reaction.signal(event);
            }
            assertSame(move, reaction.apply(move,1,12,5,memory));
        }
    }

    @Test void damageInterruptsEvenDuringSkillWindup() {
        var reaction = onEngage();
        reaction.signal("damaged");
        reaction.apply(move,1,12,5,memory,5,false);
        assertSame(move, reaction.apply(move,1,12,10,memory));
    }
}
