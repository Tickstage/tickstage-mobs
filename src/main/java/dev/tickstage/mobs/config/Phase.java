package dev.tickstage.mobs.config;

import dev.tickstage.mobs.ai.Weights;

/** Inclusive upper health fraction. An empty skill selects basic combat only. */
public record Phase(String id, double threshold, double speedMultiplier,
                    String skill, int skillLevel, double skillRange, String target, Weights weights) {
    public Phase(String id, double threshold, double speedMultiplier,
                 String skill, int skillLevel, double skillRange, String target) {
        this(id, threshold, speedMultiplier, skill, skillLevel, skillRange, target, Weights.DEFAULT);
    }

    public Phase(String id, double threshold, double speedMultiplier,
                 String skill, int skillLevel, double skillRange) {
        this(id, threshold, speedMultiplier, skill, skillLevel, skillRange, "enemy");
    }
}
