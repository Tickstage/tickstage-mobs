package dev.tickstage.mobs.config;

import dev.tickstage.mobs.ai.BehaviorTree;
import java.util.List;
import java.util.function.ToDoubleFunction;

public record CombatSpec(int windupTicks, int recoveryTicks, boolean spawnEffect, boolean deathEffect,
                         List<Modifier> modifiers, List<Cue> cues) {
    public static final CombatSpec DEFAULT = new CombatSpec(0, 0, false, false);

    public CombatSpec(int windupTicks, int recoveryTicks, boolean spawnEffect, boolean deathEffect) {
        this(windupTicks, recoveryTicks, spawnEffect, deathEffect, List.of(), List.of());
    }

    public CombatSpec {
        if (windupTicks < 0 || windupTicks > 200 || recoveryTicks < 0 || recoveryTicks > 200)
            throw new IllegalArgumentException("Combat timings must be in [0, 200]");
        modifiers = List.copyOf(modifiers);
        cues = List.copyOf(cues);
    }

    public record Cue(String event, String id, String text, String subtitle, String channel, String sound,
                      String endSound, float pitch, double range, int color, boolean progress) {}

    public record Modifier(String event, String source, List<BehaviorTree.Condition> conditions,
                           double multiplier, String stacks, double perStack, int cap) {
        public Modifier { conditions = List.copyOf(conditions); }
    }

    public double multiplier(String event, String source, ToDoubleFunction<String> facts) {
        double result = 1;
        for (var modifier : modifiers) {
            if (!modifier.event.equals(event) || !modifier.source.equals("any") && !modifier.source.equals(source)
                    || !BehaviorTree.matches(modifier.conditions, facts)) continue;
            double scale = modifier.multiplier;
            if (!modifier.stacks.isEmpty()) {
                double value = facts.applyAsDouble("targetStacks." + modifier.stacks);
                if (!Double.isFinite(value)) continue;
                scale += Math.clamp(value, 0, modifier.cap) * modifier.perStack;
            }
            result *= Math.max(0, scale);
        }
        return Math.min(result, 16);
    }
}
