package dev.tickstage.mobs;

import dev.tickstage.mobs.ai.Steering;
import dev.tickstage.mobs.ai.TacticalMotion;
import dev.tickstage.mobs.config.MobTemplate;
import org.bukkit.*;
import org.bukkit.entity.Mob;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.Vector;

/** Short-horizon steering, deliberately separate from Paper walking pathfinding. */
final class SpatialNavigation implements Navigation {
    private final Mob mob;
    private final Location home;
    private final MobTemplate spec;
    private final boolean swim;
    private String action = "STOP";
    private long attempts, blocked, detours;

    SpatialNavigation(Mob mob, Location home, MobTemplate spec) {
        this.mob = mob;
        this.home = home;
        this.spec = spec;
        swim = spec.movement().mode().equals("swim");
    }

    public void stop() {
        action = "STOP";
        mob.setVelocity(new Vector());
    }

    public String trace() {
        return " paths=" + attempts + " medium=" + spec.movement().mode() + " motion=" + action
                + " blocked=" + blocked + " detours=" + detours;
    }

    public void toward(String name, Location to, double speed, long tick) {
        Location goal = to.clone();
        if (!swim && !name.equals("HOME") && !name.equals("PATROL")) goal.add(0, spec.movement().hoverHeight(), 0);
        steer(name, goal, speed);
    }

    public void maneuver(Location at, Location target, boolean retreat, boolean clockwise, double speed, long tick) {
        arc(at, target, retreat, clockwise, speed, spec.movement().strafeRadius(), retreat ? "RETREAT" : "STRAFE");
    }

    public void flank(Location at, Location target, boolean clockwise, double speed, long tick) {
        arc(at, target, false, clockwise, speed, Math.max(2, spec.reach()), "FLANK");
    }

    private void arc(Location at, Location target, boolean retreat, boolean clockwise, double speed,
                     double radius, String mode) {
        var from = new TacticalMotion.Point(at.getX(), at.getZ());
        var enemy = new TacticalMotion.Point(target.getX(), target.getZ());
        var points = retreat ? TacticalMotion.retreat(from, enemy) : TacticalMotion.strafe(from, enemy, radius, clockwise);
        if (points.isEmpty()) { stop(); return; }
        var point = points.getFirst();
        steer(mode, new Location(at.getWorld(), point.x(), at.getY(), point.z()), speed);
    }

    private void steer(String name, Location goal, double speed) {
        Location at = mob.getLocation();
        if (at.getWorld() != goal.getWorld()) { stop(); return; }
        Vector delta = goal.toVector().subtract(at.toVector());
        if (delta.lengthSquared() < 0.04) { stop(); return; }
        action = name;
        attempts++;
        var vectors = Steering.candidates(new Steering.Vector(delta.getX(), delta.getY(), delta.getZ()),
                Math.min(0.46, 0.23 * speed));
        int choice = 0;
        for (var v : vectors) {
            Vector velocity = new Vector(v.x(), v.y(), v.z());
            if (clear(at, velocity, name.equals("HOME"))) {
                if (choice > 0) detours++;
                mob.setVelocity(velocity);
                return;
            }
            choice++;
        }
        blocked++;
        mob.setVelocity(new Vector());
    }

    private boolean clear(Location at, Vector velocity, boolean returning) {
        // Validate swept samples over the next five ticks, before another decision can change course.
        World world = at.getWorld();
        double leash = returning ? Math.max(spec.leash(), at.distance(home)) : spec.leash();
        BoundingBox box = mob.getBoundingBox().clone();
        Location cursor = at.clone();
        for (int i=0; i<5; i++) {
            cursor.add(velocity);
            box.shift(velocity);
            if (cursor.distanceSquared(home) > leash * leash || !world.getWorldBorder().isInside(cursor)
                    || box.getMinY() < world.getMinHeight() || box.getMaxY() >= world.getMaxHeight()) return false;
            if (!passable(world, box, swim)) return false;
        }
        return true;
    }

    static boolean passable(World world, BoundingBox box, boolean swim) {
        for (int x = (int)Math.floor(box.getMinX()); x < box.getMaxX(); x++) {
            for (int z = (int)Math.floor(box.getMinZ()); z < box.getMaxZ(); z++) {
                if (!world.isChunkLoaded(x >> 4, z >> 4)) return false;
                for (int y = (int)Math.floor(box.getMinY()); y < box.getMaxY(); y++) {
                    if (y < world.getMinHeight() || y >= world.getMaxHeight()) return false;
                    var block = world.getBlockAt(x,y,z);
                    if (swim ? block.getType() != Material.WATER : !GroundNavigation.clear(block)) return false;
                }
            }
        }
        return true;
    }
}
