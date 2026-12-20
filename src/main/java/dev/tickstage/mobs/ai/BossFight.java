package dev.tickstage.mobs.ai;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

public final class BossFight {
    private final Set<UUID> members = new LinkedHashSet<>();
    private Set<UUID> snapshot = Set.of();
    private final Set<String> summonedPhases = new LinkedHashSet<>();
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

    public void damage(long tick, double finalDamage, double victimMaxHealth) {
        if (!Double.isFinite(finalDamage) || finalDamage <= 0
                || !Double.isFinite(victimMaxHealth) || victimMaxHealth <= 0 || spent >= 1) return;
        settle(tick, Math.min(1, finalDamage / victimMaxHealth));
    }

    public void settle(long tick, double netLoss) {
        if (spent >= 1 || netLoss == 0 || !Double.isFinite(netLoss)) return;
        if (netLoss > 0) engage(tick);
        double loss = netLoss - rounding;
        double next = spent + loss;
        rounding = next <= 0 || next >= 1 ? 0 : (next - spent) - loss;
        spent = Math.clamp(next, 0, 1);
    }

    public boolean enraged(long tick, int enrageTicks) {
        return active() && enrageTicks > 0 && tick - started >= enrageTicks;
    }

    public boolean shouldReset(long tick, boolean eligiblePresent, int wipeTicks) {
        if (!active() || eligiblePresent || wipeTicks <= 0) {
            absentSince = -1;
            return false;
        }
        if (absentSince < 0) absentSince = tick;
        return tick - absentSince >= wipeTicks;
    }

    public boolean claimSummons(String phase) {
        return active() && summonedPhases.add(phase);
    }

    public void reset() {
        summonedPhases.clear();
        started = absentSince = -1;
        spent = rounding = 0;
    }
}
