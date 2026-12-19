package dev.tickstage.mobs.config;

/** Optional attack timing and lifecycle effects. Durations are expressed in server ticks. */
public record CombatSpec(int windupTicks, int recoveryTicks, boolean spawnEffect, boolean deathEffect) {
    public static final CombatSpec DEFAULT = new CombatSpec(0, 0, false, false);

    public CombatSpec {
        if (windupTicks < 0 || windupTicks > 200 || recoveryTicks < 0 || recoveryTicks > 200)
            throw new IllegalArgumentException("Combat timings must be in [0, 200]");
    }
}
