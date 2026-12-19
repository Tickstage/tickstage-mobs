package dev.tickstage.mobs.ai;

import dev.tickstage.mobs.ai.BehaviorTree.*;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static dev.tickstage.mobs.ai.Brain.Action.*;
import static org.junit.jupiter.api.Assertions.*;

class RoutineRunnerTest {
    private static final UUID ENEMY = new UUID(0, 1);
    private static final List<Brain.Score> SCORES = List.of(new Brain.Score(MELEE, .9, "ready"),
            new Brain.Score(CAST, .95, "ready"), new Brain.Score(APPROACH, 0, "in_position"),
            new Brain.Score(RETREAT, 0, "safe_distance"), new Brain.Score(WAIT, 0, "disabled"));
    private static final Brain.Decision BASE = new Brain.Decision(CAST, ENEMY, SCORES);
    private static final Set<String> HIT = Set.of("damaged");
    private static final Set<String> NONE = Set.of();
    private final RoutineRunner runner = new RoutineRunner();

    private static Routine routine(boolean interrupt, Step... steps) {
        return new Routine(List.of(new Track(1, List.of(steps))), interrupt);
    }

    private Brain.Decision apply(BehaviorTree tree, long tick) {
        return runner.apply(tree, BASE, ignored -> 1, NONE, tick);
    }

    @Test void entryGuardsOnlyRunWhenTheRoutineStarts() {
        var tree = new Selector(List.of(
                new Sequence(List.of(new Event("engage"), new Condition("health", "gt", .5),
                        routine(false, new Step(3, "melee"), new Step(5, "cast")))),
                new Action("wait")));
        assertEquals(WAIT, apply(tree, 0).action());
        assertFalse(runner.running());
        var start = runner.apply(tree, BASE, key -> 1, Set.of("engage"), 10);
        assertNotSame(BASE, start);
        assertEquals(WAIT, start.action());
        assertTrue(runner.running());
        assertEquals(MELEE, runner.apply(tree, BASE, key -> fail(), NONE, 15).action());
        assertEquals(WAIT, apply(tree, 19).action());
        var end = apply(tree, 20);
        assertEquals(CAST, end.action());
        assertEquals(ENEMY, end.target());
        assertEquals(SCORES, end.trace());
        assertFalse(runner.running());
        assertEquals(WAIT, apply(tree, 21).action());
        assertTrue(runner.trace().contains("routineSteps=2"));
    }

    @Test void simultaneousTracksRotateAndExhaustRepeats() {
        var tree = new Routine(List.of(new Track(3, List.of(new Step(0, "melee"))),
                new Track(3, List.of(new Step(0, "cast")))), false);
        for (int i = 0; i < 6; i++) {
            assertEquals(i % 2 == 0 ? MELEE : CAST, apply(tree, i).action());
            assertEquals(WAIT, apply(tree, i).action());
            assertEquals(i < 5, runner.running());
        }
        assertTrue(runner.trace().contains("routineSteps=6"));
        assertTrue(runner.trace().contains("routineReason=completed"));
    }

    @Test void individualTrackClocksUseActualSelectionTick() {
        var tree = new Routine(List.of(new Track(2, List.of(new Step(10, "melee"))),
                new Track(1, List.of(new Step(10, "cast"), new Step(5, "cast")))), false);
        assertEquals(WAIT, apply(tree, 10).action());
        assertEquals(MELEE, apply(tree, 20).action());
        assertEquals(CAST, apply(tree, 23).action());
        assertEquals(WAIT, apply(tree, 27).action());
        assertEquals(CAST, apply(tree, 28).action());
        assertEquals(MELEE, apply(tree, 30).action());
        assertFalse(runner.running());
    }

    @Test void disabledCastCannotBypassGatesOrBlockOtherTracks() {
        var blocked = new Brain.Decision(MELEE, ENEMY, List.of(new Brain.Score(CAST, 0, "disabled"),
                new Brain.Score(MELEE, .9, "ready")));
        var tree = new Routine(List.of(new Track(1, List.of(new Step(0, "cast"))),
                new Track(1, List.of(new Step(0, "melee")))), false);
        assertEquals(MELEE, runner.apply(tree, blocked, key -> 0, NONE, 0).action());
        assertFalse(runner.running());
        assertTrue(runner.trace().contains("routineSteps=1 routineSkipped=1"));
    }

    @Test void skippedActionDoesNotMoveDelayAnchorOrRetryOnTheSameTick() {
        var tree = routine(false, new Step(5, "retreat"), new Step(7, "melee"));
        assertEquals(WAIT, apply(tree, 0).action());
        assertEquals(WAIT, apply(tree, 5).action());
        assertEquals(WAIT, apply(tree, 5).action());
        assertEquals(MELEE, apply(tree, 7).action());
        assertFalse(runner.running());
        assertTrue(runner.trace().contains("routineSkipped=1"));
    }

    @Test void damageInterruptPreventsSameTickRestartAndCanBeReportedWhenBusy() {
        var tree = routine(true, new Step(0, "melee"), new Step(0, "cast"));
        assertEquals(MELEE, apply(tree, 0).action());
        assertEquals(WAIT, runner.apply(tree, BASE, key -> 1, HIT, 5).action());
        assertFalse(runner.running());
        assertTrue(runner.trace().contains("routineReason=damaged"));
        assertEquals(WAIT, apply(tree, 5).action());
        assertEquals(MELEE, apply(tree, 6).action());
        runner.interruptIfDamaged(HIT, 9);
        assertFalse(runner.running());
        assertEquals(WAIT, apply(tree, 9).action());
        assertEquals(MELEE, apply(tree, 10).action());
    }

    @Test void uninterruptibleRoutineIgnoresDamageAndResetClearsPosition() {
        var tree = routine(false, new Step(0, "melee"), new Step(0, "cast"));
        assertEquals(MELEE, apply(tree, 0).action());
        assertEquals(CAST, runner.apply(tree, BASE, key -> 1, HIT, 1).action());
        assertEquals(MELEE, apply(tree, 2).action());
        runner.reset();
        assertFalse(runner.running());
        assertEquals(MELEE, apply(tree, 3).action());
    }

    @Test void targetChangeAndLostSightDiscardStaleSteps() {
        var tree = routine(false, new Step(0, "melee"), new Step(0, "cast"));
        assertEquals(MELEE, apply(tree, 0).action());
        var switched = new Brain.Decision(CAST, new UUID(0, 2), SCORES);
        assertEquals(MELEE, runner.apply(tree, switched, key -> 1, NONE, 1).action());
        var hidden = new Brain.Decision(WAIT, switched.target(), List.of(new Brain.Score(WAIT, 1, "lost_sight")));
        assertSame(hidden, runner.apply(tree, hidden, key -> 1, NONE, 2));
        assertFalse(runner.running());
        var home = new Brain.Decision(RETURN_HOME, null, List.of());
        assertSame(home, runner.apply(tree, home, key -> 1, NONE, 3));
    }

    @Test void statelessEvaluationSkipsTimedLeavesAndKeepsReactiveFallback() {
        var tree = new Selector(List.of(routine(false, new Step(5, "wait")), new Action("melee")));
        assertEquals(MELEE, BehaviorTree.apply(tree, BASE, key -> 0, NONE).action());
        assertEquals(WAIT, apply(tree, 0).action());
        assertTrue(runner.running());
    }

    @Test void largeTickDeadlinesDoNotWrap() {
        var tree = routine(false, new Step(10, "melee"));
        assertEquals(WAIT, apply(tree, Long.MAX_VALUE - 4).action());
        assertEquals(WAIT, apply(tree, Long.MAX_VALUE).action());
    }

    @Test void invalidTracksAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new Step(-1, "cast"));
        assertThrows(IllegalArgumentException.class, () -> new Track(0, List.of(new Step(1, "cast"))));
        assertThrows(IllegalArgumentException.class, () -> new Track(1, List.of()));
        assertThrows(IllegalArgumentException.class, () -> new Routine(List.of(), false));
    }
}
