package dev.tickstage.mobs;

import dev.tickstage.mobs.skill.SkillBridge;

final class BreakWindow {
    private double damage;

    double damage() { return damage; }

    boolean hit(SkillBridge.Snapshot state, double amount, boolean melee, double threshold) {
        if (state == null || !"PREPARING".equals(state.phase()) || state.finished() || state.releasedAt() >= 0
                || !Double.isFinite(amount) || amount <= 0) return false;
        if (threshold == 0) return melee;
        damage = Math.min(threshold, damage + amount);
        return damage >= threshold;
    }
}
