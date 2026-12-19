package dev.tickstage.mobs;

import dev.tickstage.mobs.config.SpawnPoint;
import java.util.random.RandomGenerator;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;

final class SpawnArea {
    record Offset(double x, double z) {}
    static Offset sample(double radius, RandomGenerator rng) {
        double distance = radius * Math.sqrt(rng.nextDouble());
        double angle = rng.nextDouble(2 * Math.PI);
        return new Offset(distance * Math.cos(angle), distance * Math.sin(angle));
    }

    static Location pick(World world, SpawnPoint point, String mode, RandomGenerator rng) {
        if (world == null) return null;
        Location center = new Location(world, point.x(), point.y(), point.z());
        if (point.radius() == 0) return center;
        if (center.getBlockY() <= world.getMinHeight() || center.getBlockY() + 2 >= world.getMaxHeight()) return null;
        for (int i = 0; i < 12; i++) {
            Offset offset = sample(point.radius(), rng);
            Location at = center.clone().add(offset.x(), 0, offset.z());
            if (!at.isChunkLoaded() || !world.getWorldBorder().isInside(at)) continue;
            Block feet = at.getBlock();
            if (mode.equals("ground")) {
                Block floor = feet.getRelative(0, -1, 0);
                if (!floor.getType().isSolid() || GroundNavigation.hazard(floor)) continue;
                if (!GroundNavigation.clear(feet) || !GroundNavigation.clear(feet.getRelative(0, 1, 0))
                        || !GroundNavigation.clear(feet.getRelative(0, 2, 0))) continue;
            } else if (mode.equals("swim") ? feet.getType() != org.bukkit.Material.WATER
                    : !GroundNavigation.clear(feet)) continue;
            if (world.getNearbyLivingEntities(at, .8, 1.5, .8).isEmpty()) return at;
        }
        return null;
    }
}
