package dev.tickstage.mobs;

import org.bukkit.Location;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Mob;

/** Keep the rig's head yaw continuous between the AI's five-tick decisions. */
final class CombatFacing {
    static final float TURN_PER_TICK = 18;
    private LivingEntity target;
    private boolean locked;
    private double dx, dz;

    void track(LivingEntity target) {
        this.target = target;
        locked = false;
    }

    void lock(Location origin, Location point) {
        target = null;
        dx = point.getX() - origin.getX();
        dz = point.getZ() - origin.getZ();
        locked = dx * dx + dz * dz >= 1e-8;
    }

    void clear() {
        target = null;
        locked = false;
    }

    boolean active() { return locked || target != null; }

    void update(Mob mob) {
        if (locked) {
            // Keep the bearing even when the caster is pushed or its target sidesteps.
            mob.lookAt(mob.getX() + dx, mob.getY() + mob.getEyeHeight(), mob.getZ() + dz, TURN_PER_TICK, 60);
        } else if (target != null) {
            if (!target.isValid() || target.isDead() || target.getWorld() != mob.getWorld()) {
                clear();
                return;
            }
            double x = target.getX() - mob.getX(), z = target.getZ() - mob.getZ();
            if (x * x + z * z >= .25) mob.lookAt(target, TURN_PER_TICK, 60);
        }
    }
}
