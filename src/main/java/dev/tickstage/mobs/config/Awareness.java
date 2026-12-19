package dev.tickstage.mobs.config;

import java.util.List;

/** Field of view is measured in degrees, hearing and planar offsets in blocks. */
public record Awareness(boolean players, List<String> enemies, double fov, double hearing,
                        List<Waypoint> patrol, int pauseTicks) {
    public static final Awareness DEFAULT = new Awareness(true, List.of(), 360, 0, List.of(), 20);

    public Awareness {
        enemies = List.copyOf(enemies);
        patrol = List.copyOf(patrol);
    }
}
