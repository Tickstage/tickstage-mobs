package dev.tickstage.mobs;

import dev.tickstage.mobs.ai.TacticalMotion;
import dev.tickstage.mobs.ai.TacticalMotion.Point;
import dev.tickstage.mobs.config.MobTemplate;
import java.util.*;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.entity.Mob;

/** All world reads and path submissions happen on the main thread. */
final class GroundNavigation implements Navigation {
    private final Mob mob;
    private final Location home;
    private final MobTemplate spec;
    private long due;
    private long attempts;
    private long blocked, detours;
    private Location progress;
    private long progressTick;
    private String mode = "STOP";
    private Location destination;

    GroundNavigation(Mob mob, Location home, MobTemplate spec) {
        this.mob = mob;
        this.home = home;
        this.spec = spec;
    }

    public void stop() {
        if (!mode.equals("STOP") || mob.getPathfinder().hasPath()) mob.getPathfinder().stopPathfinding();
        destination = null;
        progress = null;
        mode = "STOP";
        due = 0;
    }

    public String trace() {
        return " paths=" + attempts + " motion=" + mode + " blocked=" + blocked + " detours=" + detours + " destination="
                + (destination == null ? "-" : destination.toVector().toBlockVector());
    }

    private boolean begin(String action, long tick) {
        if (mode.equals(action) && tick < due) return false;
        if (!mode.equals(action)) stop();
        mode = action;
        due = tick + spec.movement().repathTicks();
        return true;
    }

    public void toward(String action, Location to, double speed, long tick) {
        if (!begin(action, tick)) return;
        if (to.isChunkLoaded() && to.getWorld() == mob.getWorld()) {
            var at = mob.getLocation();
            if (progress == null || at.distanceSquared(progress) >= .25 || at.distanceSquared(to) < 2.25) {
                progress = at;
                progressTick = tick;
            } else if (tick - progressTick >= 60) {
                progressTick = tick;
                mob.getPathfinder().stopPathfinding();
                var self = new Point(at.getX(), at.getZ());
                var goal = new Point(to.getX(), to.getZ());
                // Try a short, fully reachable sidestep before resubmitting the direct path.
                var options = TacticalMotion.strafe(self, goal, at.distance(to), (blocked++ & 1) == 0);
                for (var option : options) {
                    var side = landing(at, option);
                    if (side != null && followSafePath(side, speed)) {
                        detours++;
                        due = tick + Math.max(15, spec.movement().repathTicks());
                        return;
                    }
                }
            }
            attempts++;
            if (mob.getPathfinder().moveTo(to, speed)) {
                destination = to.clone();
                return;
            }
        }
        failed();
    }

    public void maneuver(Location at, Location target, boolean retreat, boolean clockwise, double speed, long tick) {
        moveArc(at, target, retreat, clockwise, speed, tick, spec.movement().strafeRadius(),
                retreat ? "RETREAT" : clockwise ? "STRAFE_CW" : "STRAFE_CCW");
    }

    public void flank(Location at, Location target, boolean clockwise, double speed, long tick) {
        moveArc(at, target, false, clockwise, speed, tick, Math.max(2, spec.reach()), "FLANK");
    }

    private void moveArc(Location at, Location target, boolean retreat, boolean clockwise, double speed,
                         long tick, double radius, String action) {
        if (!begin(action, tick)) return;
        Point self = new Point(at.getX(), at.getZ());
        Point enemy = new Point(target.getX(), target.getZ());
        List<Point> options = retreat ? TacticalMotion.retreat(self, enemy)
                : TacticalMotion.strafe(self, enemy, radius, clockwise);
        int budget = 3;
        for (int side = 0; side < (retreat ? 1 : 2); side++) {
            if (side == 1) options = TacticalMotion.strafe(self, enemy, radius, !clockwise);
            for (Point point : options) {
                if (budget == 0 || (!retreat && side == 0 && budget == 1)) break;
                Location goal = landing(at, point);
                if (goal == null) continue;
                budget--;
                if (followSafePath(goal, speed)) return;
            }
        }
        failed();
    }

    private boolean followSafePath(Location goal, double speed) {
        attempts++;
        var path = mob.getPathfinder().findPath(goal);
        if (path == null || !path.canReachFinalPoint() || path.getFinalPoint() == null
                || path.getFinalPoint().distanceSquared(goal) > 2.25
                || path.getPoints().stream().anyMatch(p -> !safe(p))) return false;
        if (!mob.getPathfinder().moveTo(path, speed)) return false;
        destination = goal;
        return true;
    }

    private void failed() {
        mob.getPathfinder().stopPathfinding();
        destination = null;
        due += spec.movement().repathTicks();
        blocked++;
    }

    private Location landing(Location at, Point point) {
        for (int dy : new int[]{0, 1, -1}) {
            Location to = new Location(at.getWorld(), Math.floor(point.x()) + .5,
                    at.getBlockY() + dy, Math.floor(point.z()) + .5);
            if (at.distanceSquared(to) > .8 && safe(to)) return to;
        }
        return null;
    }

    private boolean safe(Location at) {
        World world = at.getWorld();
        if (!at.isChunkLoaded() || at.getBlockY() <= world.getMinHeight()
                || at.getBlockY() + 1 >= world.getMaxHeight() || !world.getWorldBorder().isInside(at)
                || at.distanceSquared(home) > spec.leash() * spec.leash()) return false;
        Block feet = at.getBlock();
        Block floor = feet.getRelative(0,-1,0);
        return floor.getType().isSolid() && !hazard(floor) && clear(feet) && clear(feet.getRelative(0,1,0));
    }

    static boolean clear(Block block) {
        return block.isPassable() && !block.isLiquid() && !hazard(block);
    }

    static boolean hazard(Block block) {
        return switch (block.getType()) {
            case FIRE, SOUL_FIRE, CAMPFIRE, SOUL_CAMPFIRE, MAGMA_BLOCK, CACTUS, POWDER_SNOW,
                    SWEET_BERRY_BUSH, WITHER_ROSE, POINTED_DRIPSTONE -> true;
            default -> false;
        };
    }
}
