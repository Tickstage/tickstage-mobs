package dev.tickstage.mobs.config;

import java.util.List;

public record Awareness(boolean players, List<String> enemies, double fov, double hearing,
                        List<Waypoint> patrol, int pauseTicks, String selector) {
    public Awareness(boolean players,List<String> enemies,double fov,double hearing,List<Waypoint> patrol,int pauseTicks) {
        this(players,enemies,fov,hearing,patrol,pauseTicks,"default");
    }
    public static final Awareness DEFAULT = new Awareness(true, List.of(), 360, 0, List.of(), 20);

    public Awareness {
        enemies = List.copyOf(enemies);
        patrol = List.copyOf(patrol);
    }
}
