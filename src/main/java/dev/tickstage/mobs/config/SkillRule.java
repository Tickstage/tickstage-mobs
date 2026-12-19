package dev.tickstage.mobs.config;

/** Range in blocks and caster health fraction are inclusive. Empty after denotes no predecessor. */
public record SkillRule(String id, int level, String target, double minRange, double range,
                        int priority, int intervalTicks, double minHealth, double maxHealth,
                        String after, int windowTicks) {}
