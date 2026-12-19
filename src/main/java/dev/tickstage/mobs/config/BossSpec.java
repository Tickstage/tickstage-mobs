package dev.tickstage.mobs.config;

public record BossSpec(String pool, double shield, int enrageTicks, double enrageDamage,
                       double enrageSpeed, int wipeTicks) {}
