package dev.tickstage.mobs.config;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.function.ToIntFunction;

/** Tick-thread only. The host counts live entities by point ID, including pre-reload survivors. */
public final class SpawnScheduler {
    private static final int MAX_CHECKS = 64;
    private static final int MAX_ATTEMPTS = 8;
    private static final int RETRY_TICKS = 20;

    record State(int remainingTicks, int pending) {}
    private record Timer(long start, int delay, int pending) {
        int remaining(long now) {
            return (int) Math.max(0L, delay - (now - start));
        }
    }

    private List<SpawnPoint> points = List.of();
    private final Map<String, Timer> timers = new HashMap<>();
    private int cursor;
    private long lastTick = -1;

    /** Keep deadlines for existing IDs so reloading cannot bypass respawn delays. */
    public void reload(Map<String, SpawnPoint> updated) {
        points = List.copyOf(updated.values());
        timers.keySet().retainAll(updated.keySet());
        cursor = 0;
    }

    Map<String, State> snapshot(long now) {
        checkTime(now);
        var saved = new HashMap<String, State>();
        timers.forEach((id, timer) -> {
            int wait = timer.remaining(now);
            if (wait > 0 || timer.pending > 0) saved.put(id, new State(wait, timer.pending));
        });
        return saved;
    }

    void restore(long now, Map<String, State> saved) {
        checkTime(now);
        if (lastTick >= 0) throw new IllegalStateException("Restore before ticking");
        timers.clear();
        for (SpawnPoint point : points) {
            State state = saved.get(point.id());
            if (state != null) timers.put(point.id(), new Timer(now, state.remainingTicks,
                    Math.min(point.waveSize(), state.pending)));
        }
    }

    private void checkTime(long now) {
        if (now < 0 || now < lastTick) throw new IllegalArgumentException("expected monotonic server ticks");
    }

    /**
     * A wave fills at most the slots available when it starts. Budget exhaustion defers
     * unfinished work. A failed attempt preserves the remainder and backs off for 20 ticks.
     * The normal cooldown starts when the last admitted member spawns.
     */
    public int tick(long now, Predicate<SpawnPoint> active, ToIntFunction<SpawnPoint> alive,
                    Predicate<SpawnPoint> spawn) {
        checkTime(now);
        if (now == lastTick) return 0;
        lastTick = now;
        int attempts = 0;
        int created = 0;
        var snapshot = points;
        int checks = Math.min(MAX_CHECKS, snapshot.size());
        for (int i = 0; i < checks && attempts < MAX_ATTEMPTS && snapshot == points; i++) {
            SpawnPoint point = snapshot.get(cursor);
            cursor = (cursor + 1) % snapshot.size();
            String id = point.id();
            Timer timer = timers.get(id);
            if (timer != null && timer.remaining(now) > 0) continue;
            if (!active.test(point) || snapshot != points) continue;
            int count = alive.applyAsInt(point);
            if (count < 0 || count >= point.limit() || snapshot != points) continue;
            int wave = timer == null || timer.pending == 0 ? point.waveSize()
                    : Math.min(point.waveSize(), timer.pending);
            int pending = Math.min(wave, point.limit() - count);
            while (pending > 0 && attempts < MAX_ATTEMPTS && snapshot == points) {
                attempts++;
                // Install the retry before invoking code that can throw or reload the catalog.
                Timer retry = new Timer(now, RETRY_TICKS, pending);
                timers.put(id, retry);
                if (!spawn.test(point)) break;
                created++;
                pending--;
                timers.replace(id, retry, new Timer(now, pending == 0 ? point.respawnTicks() : 0, pending));
            }
        }
        return created;
    }
}
