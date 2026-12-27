package dev.tickstage.mobs.config;

import dev.tickstage.mobs.ai.Weights;
import java.util.List;

public record Phase(String id, double threshold, double speedMultiplier, Weights weights,
                    List<SkillRule> skills, double scale, Summon summon, String fx, String timeline, String victoryTimeline) {
    public Phase(String id,double threshold,double speedMultiplier,Weights weights,List<SkillRule> skills,
                 double scale,Summon summon,String fx) {
        this(id,threshold,speedMultiplier,weights,skills,scale,summon,fx,"","");
    }
    public record Summon(String mob, int count, double radius) {}

    public Phase {
        skills = List.copyOf(skills);
        for (String key:List.of(timeline,victoryTimeline))
            if (!key.isEmpty() && !key.matches("[a-zA-Z_][a-zA-Z0-9_.-]{0,47}"))
                throw new IllegalArgumentException("Invalid phase timeline");
        if (!Double.isFinite(scale) || scale < 0.25 || scale > 4)
            throw new IllegalArgumentException("Phase scale must be in [0.25, 4]");
    }

    public Phase(String id, double threshold, Weights weights) {
        this(id, threshold, 1, weights, List.of(), 1, null, "");
    }
}
