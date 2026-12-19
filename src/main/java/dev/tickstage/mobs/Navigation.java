package dev.tickstage.mobs;

import org.bukkit.Location;

interface Navigation {
    void stop();
    String trace();
    void toward(String action, Location to, double speed, long tick);
    void maneuver(Location at, Location target, boolean retreat, boolean clockwise, double speed, long tick);
    void flank(Location at, Location target, boolean clockwise, double speed, long tick);
}
