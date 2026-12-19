package dev.tickstage.mobs.config;

import dev.tickstage.mobs.ai.Weights;
import java.util.List;

/** Inclusive upper health fraction. Use skills() for both legacy and multi-skill declarations. */
public record Phase(String id, double threshold, double speedMultiplier,
                    String skill, int skillLevel, double skillRange, String target, Weights weights,
                    List<SkillRule> skills, double scale) {
    public Phase {
        skills = List.copyOf(skills);
        if (!Double.isFinite(scale) || scale < 0.25 || scale > 4)
            throw new IllegalArgumentException("Phase scale must be in [0.25, 4]");
    }

    public Phase(String id, double threshold, double speedMultiplier,
                 String skill, int skillLevel, double skillRange, String target, Weights weights,
                 List<SkillRule> skills) {
        this(id, threshold, speedMultiplier, skill, skillLevel, skillRange, target, weights, skills, 1);
    }

    public Phase(String id, double threshold, double speedMultiplier,
                 String skill, int skillLevel, double skillRange, String target, Weights weights) {
        this(id, threshold, speedMultiplier, skill, skillLevel, skillRange, target, weights, 1);
    }

    public Phase(String id, double threshold, double speedMultiplier,
                 String skill, int skillLevel, double skillRange, String target, Weights weights, double scale) {
        this(id, threshold, speedMultiplier, skill, skillLevel, skillRange, target, weights,
                skill.isEmpty() ? List.of() : List.of(new SkillRule(skill, skillLevel, target,
                        0, skillRange, 0, 0, 0, 1, "", 0)), scale);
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
