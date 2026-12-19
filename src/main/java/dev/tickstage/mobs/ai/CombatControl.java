package dev.tickstage.mobs.ai;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.StringJoiner;
import java.util.UUID;

/** One mob's control effects and melee timing, measured on the host's absolute tick clock. */
public final class CombatControl {
    private static final List<String> KINDS = List.of("stun", "root", "silence", "unstoppable");

    private record Window(long start, int ticks) {
        Window {
            if (start < 0 || ticks < 0) throw new IllegalArgumentException("Expected nonnegative timing");
        }

        long remaining(long now) {
            return now < start ? 0 : Math.max(0, ticks - (now - start));
        }
    }

    private final Map<String, Window> effects = new HashMap<>();
    private UUID target;
    private Window windup;
    private Window recovery;

    /** Accepted reapplications keep the later expiry; immunity rejects rather than queues control. */
    public boolean apply(String kind, int ticks, long now) {
        if (kind == null || !KINDS.contains(kind) || ticks < 1 || ticks > 1200 || now < 0) return false;
        if (kind.equals("unstoppable")) {
            effects.keySet().removeIf(key -> !key.equals("unstoppable"));
        } else if (active("unstoppable", now)) {
            return false;
        }
        if (kind.equals("stun")) interrupt();
        Window prior = effects.get(kind);
        if (prior == null || prior.remaining(now) < ticks) effects.put(kind, new Window(now, ticks));
        return true;
    }

    public boolean active(String kind, long now) {
        Window effect = effects.get(kind);
        return effect != null && effect.remaining(now) > 0;
    }

    public String describe(long now) {
        var result = new StringJoiner(",").setEmptyValue("none");
        for (String kind : KINDS) {
            Window effect = effects.get(kind);
            if (effect == null) continue;
            long left = effect.remaining(now);
            if (left > 0) result.add(kind + "@" + left + "t");
        }
        return result.toString();
    }

    public void begin(UUID target, long now, int windupTicks) {
        Objects.requireNonNull(target);
        Window next = new Window(now, windupTicks);
        if (active("stun", now) || recovering(now)) return;
        this.target = target;
        windup = next;
    }

    public UUID pending() { return target; }

    /** A ready attack remains pending until the host rechecks legality and interrupts or recovers. */
    public boolean due(long now) {
        return windup != null && now >= windup.start && now - windup.start >= windup.ticks;
    }

    public void interrupt() {
        target = null;
        windup = null;
    }

    public void recover(long now, int recoveryTicks) {
        Window next = new Window(now, recoveryTicks);
        interrupt();
        if (recovery == null || recovery.remaining(now) < recoveryTicks) recovery = next;
    }

    public boolean recovering(long now) {
        return recovery != null && recovery.remaining(now) > 0;
    }

    public void clear() {
        effects.clear();
        interrupt();
        recovery = null;
    }
}
