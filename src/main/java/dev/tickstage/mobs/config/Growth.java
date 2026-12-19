package dev.tickstage.mobs.config;

import java.util.random.RandomGenerator;

/** Spawn-time roll. Keep the result for the entire instance, including combat resets. */
public record Growth(int minLevel, int maxLevel, double healthPerLevel, double damagePerLevel,
                     double eliteChance, double eliteHealth, double eliteDamage) {
    public static final Growth DEFAULT = new Growth(1, 1, 0, 0, 0, 1, 1);

    public Growth {
        if (minLevel < 1 || maxLevel > 1000 || minLevel > maxLevel)
            throw new IllegalArgumentException("expected 1 <= minLevel <= maxLevel <= 1000");
        check("healthPerLevel", healthPerLevel, 0, 100);
        check("damagePerLevel", damagePerLevel, 0, 100);
        check("eliteChance", eliteChance, 0, 1);
        check("eliteHealth", eliteHealth, 1, 10);
        check("eliteDamage", eliteDamage, 1, 10);
    }

    public record Roll(int level, boolean elite, double health, double damage) {}

    public Roll roll(double health, double damage, RandomGenerator random) {
        if (!Double.isFinite(health) || health <= 0 || !Double.isFinite(damage) || damage < 0)
            throw new IllegalArgumentException("expected positive health and nonnegative damage");
        int level = minLevel == maxLevel ? minLevel : random.nextInt(minLevel, maxLevel + 1);
        boolean elite = eliteChance == 1 || (eliteChance > 0 && random.nextDouble() < eliteChance);
        double scaledHealth = (health + (level - 1) * healthPerLevel) * (elite ? eliteHealth : 1);
        double scaledDamage = (damage + (level - 1) * damagePerLevel) * (elite ? eliteDamage : 1);
        return new Roll(level, elite, Math.min(1024, scaledHealth), Math.min(2048, scaledDamage));
    }

    private static void check(String field, double value, double min, double max) {
        if (!Double.isFinite(value) || value < min || value > max)
            throw new IllegalArgumentException(field + " out of range [" + min + ", " + max + "]");
    }
}
