package dev.tickstage.mobs;

import org.bukkit.FluidCollisionMode;
import org.bukkit.Location;
import org.bukkit.util.BoundingBox;

final class GroundTarget {
    static double top(Iterable<BoundingBox> shapes, double x, double z) {
        double top = Double.NEGATIVE_INFINITY;
        for (var box : shapes)
            if (x >= box.getMinX() && x < box.getMaxX() && z >= box.getMinZ() && z < box.getMaxZ())
                top = Math.max(top, box.getMaxY());
        return top;
    }

    static Location project(Location eye, Location feet, double range) {
        var world = feet.getWorld();
        if (world == null || eye.getWorld() != world || eye.distanceSquared(feet) > (range + 5) * (range + 5)) return null;
        for (int x = Math.min(eye.getBlockX(), feet.getBlockX()) >> 4; x <= Math.max(eye.getBlockX(), feet.getBlockX()) >> 4; x++)
            for (int z = Math.min(eye.getBlockZ(), feet.getBlockZ()) >> 4; z <= Math.max(eye.getBlockZ(), feet.getBlockZ()) >> 4; z++)
                if (!world.isChunkLoaded(x, z)) return null;
        int x = feet.getBlockX(), z = feet.getBlockZ();
        for (int y = Math.min(feet.getBlockY(), world.getMaxHeight() - 1); y >= Math.max(world.getMinHeight(), feet.getBlockY() - 4); y--) {
            var block = world.getBlockAt(x, y, z);
            double surface = y + top(block.getCollisionShape().getBoundingBoxes(), feet.getX() - x, feet.getZ() - z);
            if (!Double.isFinite(surface)) continue;
            if (surface > feet.getY() + .001 || feet.getY() - surface > 4 || block.isLiquid()) return null;
            Location point = feet.clone();
            point.setY(surface);
            if (!world.getWorldBorder().isInside(point)) return null;
            var delta = point.toVector().subtract(eye.toVector());
            double length = delta.length();
            if (length > .001 && world.rayTraceBlocks(eye, delta, length - .001, FluidCollisionMode.NEVER, false) != null)
                return null;
            return point;
        }
        return null;
    }
}
