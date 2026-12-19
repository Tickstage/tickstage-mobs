package dev.tickstage.mobs.config;

/** Empty pool isolates each instance. Health is shared proportionally, shields remain individual. */
public record BossSpec(String pool, double shield, int enrageTicks, double enrageDamage,
                       double enrageSpeed, int wipeTicks) {}
