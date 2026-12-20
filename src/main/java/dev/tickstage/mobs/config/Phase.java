package dev.tickstage.mobs.config;

import dev.tickstage.mobs.ai.Weights;
import java.util.List;

public record Phase(String id, double threshold, double speedMultiplier, Weights weights,
                    List<SkillRule> skills, double scale, Summon summon, String fx) {
    public record Summon(String mob, int count, double radius) {}

    public Phase {
        skills = List.copyOf(skills);
        if (!Double.isFinite(scale) || scale < 0.25 || scale > 4)
            throw new IllegalArgumentException("Phase scale must be in [0.25, 4]");
    }

    public Phase(String id, double threshold, Weights weights) {
        this(id, threshold, 1, weights, List.of(), 1, null, "");
    }
}
