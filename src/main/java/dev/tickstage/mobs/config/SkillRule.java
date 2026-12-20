package dev.tickstage.mobs.config;

import dev.tickstage.mobs.ai.BehaviorTree;
import java.util.List;

public record SkillRule(String id, int level, String target, double minRange, double range,
                        int priority, int intervalTicks, double minHealth, double maxHealth,
                        String after, int windowTicks, List<BehaviorTree.Condition> conditions,
                        int staggerTicks, double breakDamage, int breakImmunityTicks) implements CastSpec {
    public SkillRule {
        conditions = List.copyOf(conditions);
        if (staggerTicks < 0 || staggerTicks > 1200 || !Double.isFinite(breakDamage)
                || breakDamage < 0 || breakImmunityTicks < 0 || breakImmunityTicks > 1200
                || staggerTicks == 0 && (breakDamage > 0 || breakImmunityTicks > 0))
            throw new IllegalArgumentException("Invalid break settings");
    }

    public SkillRule(String id, int level, String target, double minRange, double range,
                     int priority, int intervalTicks, double minHealth, double maxHealth,
                     String after, int windowTicks) {
        this(id, level, target, minRange, range, priority, intervalTicks, minHealth, maxHealth, after, windowTicks,
                List.of(), 0, 0, 0);
    }
}
