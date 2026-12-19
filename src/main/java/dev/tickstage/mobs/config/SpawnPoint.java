package dev.tickstage.mobs.config;

public record SpawnPoint(String id, String mob, String world, double x, double y, double z,
                         int respawnTicks, int limit, double activationRange) {}
