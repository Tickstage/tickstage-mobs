package dev.tickstage.mobs.config;

public record SkillRule(String id, int level, String target, double minRange, double range,
                        int priority, int intervalTicks, double minHealth, double maxHealth,
                        String after, int windowTicks) {}
