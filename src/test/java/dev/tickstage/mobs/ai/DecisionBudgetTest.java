package dev.tickstage.mobs.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DecisionBudgetTest {
    private record Actor(UUID id) {
        Actor(int number) { this(new UUID(0, number)); }
    }
    private final Actor a = new Actor(1), b = new Actor(2), c = new Actor(3), d = new Actor(4);
    private final AtomicLong clock = new AtomicLong();
    private final DecisionBudget<Actor> budget = new DecisionBudget<>(Actor::id, clock::get);
    private final List<Actor> log = new ArrayList<>();

    @Test void normalBatchesPreserveInputOrderAndCollapseDuplicatesById() {
        var result = budget.run(List.of(c, a, b, c, new Actor(1)), 0, 0, log::add);
        assertEquals(new DecisionBudget.Result(3, 0, false, false), result);
        assertEquals(List.of(c, a, b), log);
        log.clear();
        budget.run(List.of(b, a, c), 3, 1, log::add);
        assertEquals(List.of(b, a, c), log);
    }

    @Test void countLimitKeepsTheTailAheadOfNewArrivalsAndReorderedInputs() {
        assertEquals(new DecisionBudget.Result(1, 2, true, false),
                budget.run(List.of(a, b, c), 1, 0, log::add));
        budget.run(List.of(d, c, a, b), 1, 0, log::add);
        budget.run(List.of(d, b, a, c), 1, 0, log::add);
        budget.run(List.of(a, b, c, d), 1, 0, log::add);
        assertEquals(List.of(a, b, c, d), log);
    }

    @Test void continuousOverloadRotatesAcrossTheEndOfTheList() {
        var actors = IntStream.range(0, 512).mapToObj(Actor::new).toList();
        for (int tick = 0; tick < 100; tick++) {
            var result = budget.run(actors, 37, 0, log::add);
            assertEquals(37, result.executed());
            assertEquals(475, result.deferred());
        }
        for (int i = 0; i < log.size(); i++) assertSame(actors.get(i % actors.size()), log.get(i));
    }

    @Test void fakeClockStopsAtDeadlineAndDoesNotBlockFutureProgress() {
        var actors = List.of(a, b, c);
        var result = budget.run(actors, 0, 10, actor -> {
            log.add(actor);
            clock.addAndGet(5);
        });
        assertEquals(new DecisionBudget.Result(2, 1, false, true), result);
        // The caller's pre-work has already consumed the entire time budget.
        assertEquals(new DecisionBudget.Result(1, 2, false, true), budget.run(actors, 0, 10, 0, log::add));
        assertEquals(List.of(a, b, c), log);
        assertEquals(new DecisionBudget.Result(1, 2, true, true), budget.run(actors, 1, 10, 0, log::add));
        assertSame(a, log.getLast());
    }

    @Test void clockWrapAroundUsesElapsedTimeNotAnOverflowingDeadline() {
        clock.set(Long.MAX_VALUE - 3);
        var result = budget.run(List.of(a, b, c), 0, 8, actor -> {
            log.add(actor);
            clock.addAndGet(4);
        });
        assertEquals(new DecisionBudget.Result(2, 1, false, true), result);
        assertEquals(List.of(a, b), log);
    }

    @Test void absentIdsAreDroppedAndSurvivorsUseTheLatestActorReference() {
        budget.run(List.of(a, b, c), 1, 0, log::add);
        Actor replacement = new Actor(c.id);
        var result = budget.run(List.of(d, replacement), 1, 0, log::add);
        assertEquals(1, result.deferred());
        assertSame(replacement, log.getLast());
        assertEquals(new DecisionBudget.Result(0, 0, false, false), budget.run(List.of(), 1, 1, log::add));
        budget.run(List.of(b, d), 1, 0, log::add);
        assertSame(b, log.getLast());
    }

    @Test void callbackCanMutateHostListAndFailedAttemptDoesNotStarveOthers() {
        var due = new ArrayList<>(List.of(a, b, c));
        assertThrows(IllegalStateException.class, () -> budget.run(due, 0, 0, actor -> {
            due.remove(b);
            throw new IllegalStateException("sample failure");
        }));
        budget.run(due, 1, 0, log::add);
        assertEquals(List.of(c), log);
    }

    @Test void noDeferralWhenTheFinalDecisionConsumesTheAllowance() {
        assertEquals(new DecisionBudget.Result(1, 0, false, false),
                budget.run(List.of(a), 1, 1, actor -> clock.addAndGet(100)));
    }

    @Test void negativeLimitsAndReentryAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> budget.run(List.of(a), -1, 0, log::add));
        assertThrows(IllegalArgumentException.class, () -> budget.run(List.of(a), 1, -1, log::add));
        budget.run(List.of(a, b), 0, 0, actor -> {
            assertThrows(IllegalStateException.class, () -> budget.run(List.of(), 1, 1, log::add));
            log.add(actor);
        });
        assertEquals(List.of(a, b), log);
    }
}
