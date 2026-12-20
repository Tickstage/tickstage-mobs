package dev.tickstage.mobs.config;

public sealed interface CastSpec permits SkillRule, CastSpec.Reaction {
    String id();
    int level();
    String target();
    double range();

    record Reaction(String id, int level, String target, double range) implements CastSpec {}
}
