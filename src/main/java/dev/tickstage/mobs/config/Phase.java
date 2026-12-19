package dev.tickstage.mobs.config;

/** Inclusive upper health fraction. An empty skill selects basic combat only. */
public record Phase(String id, double threshold, double speedMultiplier,
                    String skill, int skillLevel, double skillRange, String target) {
    public Phase(String id, double threshold, double speedMultiplier,
                 String skill, int skillLevel, double skillRange) {
        this(id, threshold, speedMultiplier, skill, skillLevel, skillRange, "enemy");
    }
}
