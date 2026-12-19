package dev.tickstage.mobs.config;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/**
 * Tick-thread only. The host owns real entities and counts them by spawner ID,
 * including survivors from a previously loaded catalog.
 */
public final class SpawnScheduler {
    private static final int MAX_CHECKS = 64;
    private static final int MAX_ATTEMPTS = 8;
    private static final int RETRY_TICKS = 20;

    private List<SpawnPoint> points = List.of();
    private final Map<String, Long> due = new HashMap<>();
    private int cursor;
    private long lastTick = -1;

    /** Keep deadlines for existing IDs so reloading cannot bypass respawn delays. */
    public void reload(Map<String, SpawnPoint> updated) {
        points = List.copyOf(updated.values());
        due.keySet().retainAll(updated.keySet());
        cursor = 0;
    }

    /**
     * Returns successful spawns. Test activation before counting or spawning.
     * A failed spawn returns false and incurs a short retry delay. Exceptions
     * are visible to the caller, and the failing point still backs off.
     */
    public int tick(long now, Predicate<SpawnPoint> active, ToIntFunction<SpawnPoint> alive,
                    Predicate<SpawnPoint> spawn) {
        if (now < 0 || now < lastTick) throw new IllegalArgumentException("expected monotonic server ticks");
        if (now == lastTick) return 0;
        lastTick = now;
        int attempts = 0;
        int created = 0;
        var snapshot = points;
        int checks = Math.min(MAX_CHECKS, snapshot.size());
        for (int i = 0; i < checks && attempts < MAX_ATTEMPTS && snapshot == points; i++) {
            SpawnPoint point = snapshot.get(cursor);
            cursor = (cursor + 1) % snapshot.size();
            if (now < due.getOrDefault(point.id(), 0L) || !active.test(point) || snapshot != points) continue;
            int count = alive.applyAsInt(point);
            if (count < 0 || count >= point.limit() || snapshot != points) continue;
            attempts++;
            due.put(point.id(), now + RETRY_TICKS);
            if (spawn.test(point)) {
                // A synchronous spawn listener may have reloaded the catalog.
                due.replace(point.id(), now + point.respawnTicks());
                created++;
            }
        }
        return created;
    }
}
