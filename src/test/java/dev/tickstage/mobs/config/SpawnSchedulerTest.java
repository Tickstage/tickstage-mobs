package dev.tickstage.mobs.config;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class SpawnSchedulerTest {
    private final SpawnScheduler scheduler = new SpawnScheduler();

    private static SpawnPoint point(String id) {
        return new SpawnPoint(id, "guard", "world", 10, 64, 8, 100, 2, 16);
    }

    private int spawn(long now) {
        return scheduler.tick(now, p -> true, p -> 0, p -> true);
    }

    @Test void intervalActivationAndLimit() {
        assertEquals(0, spawn(0));
        scheduler.reload(Map.of("a", point("a")));
        assertEquals(0, scheduler.tick(1, p -> false, p -> fail(), p -> fail()));
        assertEquals(0, scheduler.tick(2, p -> true, p -> 2, p -> fail()));
        assertEquals(0, scheduler.tick(3, p -> true, p -> -1, p -> fail()));
        assertEquals(1, scheduler.tick(4, p -> true, p -> 1, p -> true));
        assertEquals(0, scheduler.tick(103, p -> fail(), p -> fail(), p -> fail()));
        assertEquals(1, spawn(104));
    }

    @Test void failureBacksOffWithoutBlockingAnotherPoint() {
        scheduler.reload(Map.of("a", point("a"), "b", point("b")));
        assertEquals(1, scheduler.tick(0, p -> true, p -> 0, p -> p.id().equals("b")));
        assertEquals(0, spawn(19));
        assertEquals(1, spawn(20));
        assertEquals(1, spawn(100));
    }

    @Test void unexpectedFailureDoesNotRepeatImmediately() {
        scheduler.reload(Map.of("a", point("a")));
        assertThrows(IllegalStateException.class, () -> scheduler.tick(0, p -> true, p -> 0,
                p -> { throw new IllegalStateException(); }));
        assertEquals(0, spawn(19));
        assertEquals(1, spawn(20));
    }

    @Test void reloadingKeepsOnlySurvivingPointDeadlines() {
        scheduler.reload(Map.of("a", point("a"), "b", point("b")));
        assertEquals(2, spawn(4));
        scheduler.reload(Map.of("b", point("b")));
        assertEquals(0, spawn(5));
        scheduler.reload(Map.of("a", point("a"), "b", point("b")));
        assertEquals(1, scheduler.tick(6, p -> true, p -> 0, p -> {
            assertEquals("a", p.id());
            return true;
        }));
        assertEquals(1, spawn(104));
    }

    @Test void synchronousReloadAbortsStaleSnapshot() {
        var points = new LinkedHashMap<String, SpawnPoint>();
        points.put("a", point("a"));
        points.put("b", point("b"));
        scheduler.reload(points);
        assertEquals(1, scheduler.tick(1, p -> true, p -> 0, p -> {
            scheduler.reload(Map.of("a", point("a")));
            return true;
        }));
        assertEquals(0, spawn(21));
        assertEquals(1, spawn(101));
    }

    @Test void budgetsDoNotStarveLaterPoints() {
        var points = new LinkedHashMap<String, SpawnPoint>();
        for (int i = 0; i < 72; i++) points.put("p" + i, point("p" + i));
        scheduler.reload(points);
        var checks = new AtomicInteger();
        assertEquals(0, scheduler.tick(0, p -> { checks.incrementAndGet(); return false; }, p -> fail(), p -> fail()));
        assertEquals(64, checks.get());
        var visited = new HashSet<String>();
        for (int tick = 1; tick <= 9; tick++) {
            assertEquals(8, scheduler.tick(tick, p -> true, p -> 0, p -> visited.add(p.id())));
            assertEquals(0, spawn(tick));
        }
        assertEquals(points.keySet(), visited);
        assertThrows(IllegalArgumentException.class, () -> spawn(0));
    }
}
