package dev.tickstage.mobs.config;

/** Radius is measured horizontally, with y fixed for the entire wave. */
public record SpawnPoint(String id, String mob, String world, double x, double y, double z,
                         int respawnTicks, int limit, double activationRange, double radius, int waveSize) {
    public SpawnPoint(String id, String mob, String world, double x, double y, double z,
                      int respawnTicks, int limit, double activationRange) {
        this(id, mob, world, x, y, z, respawnTicks, limit, activationRange, 0, 1);
    }
}
