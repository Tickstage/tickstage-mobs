package dev.tickstage.mobs.config;

import dev.tickstage.mobs.ai.Weights;
import java.util.List;

public record Phase(String id, double threshold, double speedMultiplier,
                    String skill, int skillLevel, double skillRange, String target, Weights weights,
                    List<SkillRule> skills, double scale, int staggerTicks, String guard, double breakDamage, int breakImmunityTicks) {
    public Phase {
        skills = List.copyOf(skills);
        if (staggerTicks < 0 || staggerTicks > 1200 || staggerTicks > 0 && skills.isEmpty())
            throw new IllegalArgumentException("staggerTicks requires a skill and 1..1200 ticks");
        if (!Double.isFinite(breakDamage) || breakDamage < 0 || breakImmunityTicks < 0 || breakImmunityTicks > 1200
                || staggerTicks == 0 && (breakDamage > 0 || breakImmunityTicks > 0))
            throw new IllegalArgumentException("Invalid break settings");
        if (!Double.isFinite(scale) || scale < 0.25 || scale > 4)
            throw new IllegalArgumentException("Phase scale must be in [0.25, 4]");
    }

    public Phase(String id, double threshold, double speedMultiplier,
                 String skill, int skillLevel, double skillRange, String target, Weights weights,
                 List<SkillRule> skills) {
        this(id, threshold, speedMultiplier, skill, skillLevel, skillRange, target, weights, skills, 1, 0, "", 0, 0);
    }

    public Phase(String id, double threshold, double speedMultiplier,
                 String skill, int skillLevel, double skillRange, String target, Weights weights) {
        this(id, threshold, speedMultiplier, skill, skillLevel, skillRange, target, weights, 1);
    }

    public Phase(String id, double threshold, double speedMultiplier,
                 String skill, int skillLevel, double skillRange, String target, Weights weights, double scale) {
        this(id, threshold, speedMultiplier, skill, skillLevel, skillRange, target, weights,
                skill.isEmpty() ? List.of() : List.of(new SkillRule(skill, skillLevel, target,
                        0, skillRange, 0, 0, 0, 1, "", 0)), scale, 0, "", 0, 0);
    }

    public Phase(String id, double threshold, double speedMultiplier,
                 String skill, int skillLevel, double skillRange, String target) {
        this(id, threshold, speedMultiplier, skill, skillLevel, skillRange, target, Weights.DEFAULT);
    }

    public Phase(String id, double threshold, double speedMultiplier,
                 String skill, int skillLevel, double skillRange) {
        this(id, threshold, speedMultiplier, skill, skillLevel, skillRange, "enemy");
    }
}
