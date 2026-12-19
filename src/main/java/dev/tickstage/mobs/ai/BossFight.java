package dev.tickstage.mobs.ai;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Main-thread state for one world-local boss pool. The host owns entity health and final death. */
public final class BossFight {
    private final Set<UUID> members = new LinkedHashSet<>();
    private Set<UUID> snapshot = Set.of();
    private long started = -1;
    private long absentSince = -1;
    private double spent;
    private double rounding;

    public void join(UUID id) {
        if (members.add(Objects.requireNonNull(id))) snapshot = null;
    }

    public void leave(UUID id) {
        if (members.remove(id)) snapshot = null;
    }

    /** Stable join order, safe to iterate even if a death callback removes other members. */
    public Set<UUID> members() {
        if (snapshot == null) snapshot = Collections.unmodifiableSet(new LinkedHashSet<>(members));
        return snapshot;
    }

    public double fraction() { return 1 - spent; }

    public boolean active() { return started >= 0; }

    public void engage(long tick) {
        if (tick < 0) throw new IllegalArgumentException("Negative tick");
        if (!active()) started = tick;
    }

    /** Deduct only effective health damage after mitigation and the victim's shield. */
    public void damage(long tick, double finalDamage, double victimMaxHealth) {
        if (!Double.isFinite(finalDamage) || finalDamage <= 0
                || !Double.isFinite(victimMaxHealth) || victimMaxHealth <= 0 || spent >= 1) return;
        engage(tick);
        // Compensate repeated small hits so ten equal tenths do not leave a phantom survivor.
        double loss = Math.min(1, finalDamage / victimMaxHealth) - rounding;
        double next = spent + loss;
        rounding = (next - spent) - loss;
        spent = Math.min(1, next);
    }

    public boolean enraged(long tick, int enrageTicks) {
        return active() && enrageTicks > 0 && tick - started >= enrageTicks;
    }

    /** Call once per observation with presence aggregated across the entire pool. */
    public boolean shouldReset(long tick, boolean eligiblePresent, int wipeTicks) {
        if (!active() || eligiblePresent || wipeTicks <= 0) {
            absentSince = -1;
            return false;
        }
        if (absentSince < 0) absentSince = tick;
        return tick - absentSince >= wipeTicks;
    }

    public void reset() {
        started = absentSince = -1;
        spent = rounding = 0;
    }
}
