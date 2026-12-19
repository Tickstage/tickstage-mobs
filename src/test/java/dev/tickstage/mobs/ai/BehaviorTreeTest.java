package dev.tickstage.mobs.ai;

import dev.tickstage.mobs.ai.BehaviorTree.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

class BehaviorTreeTest {
    private static final UUID TARGET = new UUID(0, 1);
    private static final Brain.Policy POLICY = new Brain.Policy(16, 32, 20, 3, 2, 8, true, true);
    private static final Brain.Seen SEEN = new Brain.Seen(TARGET, 2, true);
    private static final Brain.Decision BASE = new Brain().step(0, 0, List.of(SEEN), POLICY);

    @Test void fallbackKeepsIdentityAndWinnerPreservesEvidence() {
        assertEquals(Brain.Action.CAST, BASE.action());
        assertSame(BASE, BehaviorTree.apply(null, BASE, key -> 0, Set.of()));
        var selector = new Selector(List.of(new Action("approach"), new Action("melee"), new Action("wait")));
        var result = BehaviorTree.apply(selector, BASE, key -> 0, Set.of());
        assertEquals(Brain.Action.MELEE, result.action());
        assertEquals(BASE.target(), result.target());
        assertEquals(BASE.trace(), result.trace());
    }

    @Test void nestedGuardsAreReactiveAndShortCircuit() {
        var tree = new Sequence(List.of(new Event("damaged"),
                new Condition("health", "le", .5),
                new Selector(List.of(new Sequence(List.of(new Condition("distance", "gt", 1),
                        new Action("melee"))), new Action("wait")))));
        assertSame(BASE, BehaviorTree.apply(tree, BASE, key -> fail("unexpected read"), Set.of()));
        var result = BehaviorTree.apply(tree, BASE, key -> key.equals("health") ? .25 : 2, Set.of("damaged"));
        assertEquals(Brain.Action.MELEE, result.action());
        assertSame(BASE, BehaviorTree.apply(tree, BASE, key -> .8, Set.of("damaged")));
        assertEquals(Brain.Action.WAIT, BehaviorTree.apply(tree, BASE, key -> .5, Set.of("damaged")).action());
        assertSame(BASE, BehaviorTree.apply(tree, BASE, key -> .5, Set.of()));
    }

    @ParameterizedTest
    @CsvSource({"lt,0,true", "lt,1,false", "le,1,true", "le,2,false", "eq,1,true", "eq,2,false",
            "ne,1,false", "ne,2,true", "gt,1,false", "gt,2,true", "ge,0,false", "ge,1,true",
            "ne,NaN,false", "gt,Infinity,false"})
    void comparisonsFailClosedForMissingFacts(String op, double actual, boolean pass) {
        var rule = new Sequence(List.of(new Condition("distance", op, 1), new Action("wait")));
        var result = BehaviorTree.apply(rule, BASE, key -> actual, Set.of());
        assertEquals(pass ? Brain.Action.WAIT : Brain.Action.CAST, result.action());
    }

    @Test void noOverrideForBlockedActionsOrTerminalStates() {
        var brain = new Brain();
        var blocked = brain.step(1, 0, List.of(SEEN), POLICY, new Weights(0, 0, 0, 0, 0));
        for (String action : List.of("melee", "approach", "retreat", "cast", "return_home"))
            assertSame(blocked, BehaviorTree.apply(new Action(action), blocked, key -> 0, Set.of()));
        var wait = new Action("wait");
        assertNotSame(blocked, BehaviorTree.apply(wait, blocked, key -> 0, Set.of()));
        var hidden = brain.step(2, 0, List.of(new Brain.Seen(TARGET, 1, false)), POLICY);
        assertSame(hidden, BehaviorTree.apply(wait, hidden, key -> 0, Set.of()));
        var home = brain.step(3, 33, List.of(SEEN), POLICY);
        assertSame(home, BehaviorTree.apply(wait, home, key -> 0, Set.of()));
        brain.die();
        var dead = brain.step(4, 1, List.of(), POLICY);
        assertSame(dead, BehaviorTree.apply(wait, dead, key -> 0, Set.of()));
    }

    @Test void constructorDefensivelyCopiesOrderedBranches() {
        var children = new ArrayList<BehaviorTree>(List.of(new Action("cast")));
        var selector = new Selector(children);
        var sequence = new Sequence(children);
        children.clear();
        assertThrows(UnsupportedOperationException.class, () -> selector.children().clear());
        assertNotSame(BASE, BehaviorTree.apply(selector, BASE, key -> 0, Set.of()));
        assertNotSame(BASE, BehaviorTree.apply(sequence, BASE, key -> 0, Set.of()));
    }
}
