package dev.tickstage.mobs.config;

import dev.tickstage.mobs.ai.Weights;
import java.util.List;

/** Inclusive upper health fraction. Use skills() for both legacy and multi-skill declarations. */
public record Phase(String id, double threshold, double speedMultiplier,
                    String skill, int skillLevel, double skillRange, String target, Weights weights,
                    List<SkillRule> skills) {
    public Phase {
        skills = List.copyOf(skills);
    }

    public Phase(String id, double threshold, double speedMultiplier,
                 String skill, int skillLevel, double skillRange, String target, Weights weights) {
        this(id, threshold, speedMultiplier, skill, skillLevel, skillRange, target, weights,
                skill.isEmpty() ? List.of() : List.of(new SkillRule(skill, skillLevel, target,
                        0, skillRange, 0, 0, 0, 1, "", 0)));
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
