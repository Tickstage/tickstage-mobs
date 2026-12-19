package dev.tickstage.mobs.config;

/** Radius is horizontal. A zero search height fixes the vertical coordinate. */
public record SpawnPoint(String id, String mob, String world, double x, double y, double z,
                         int respawnTicks, int limit, double activationRange, double radius, int waveSize,
                         SpawnConditions conditions, int searchHeight) {
    public SpawnPoint {
        if (conditions == null) conditions = SpawnConditions.DEFAULT;
        if (searchHeight < 0 || searchHeight > 8)
            throw new IllegalArgumentException("searchHeight must be in [0, 8]");
    }

    public SpawnPoint(String id, String mob, String world, double x, double y, double z,
                      int respawnTicks, int limit, double activationRange, double radius, int waveSize) {
        this(id, mob, world, x, y, z, respawnTicks, limit, activationRange, radius, waveSize, SpawnConditions.DEFAULT, 0);
    }

    public SpawnPoint(String id, String mob, String world, double x, double y, double z,
                      int respawnTicks, int limit, double activationRange) {
        this(id, mob, world, x, y, z, respawnTicks, limit, activationRange, 0, 1);
    }
}
