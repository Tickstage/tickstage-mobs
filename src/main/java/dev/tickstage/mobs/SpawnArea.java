package dev.tickstage.mobs;

import dev.tickstage.mobs.config.MobTemplate;
import dev.tickstage.mobs.config.SpawnPoint;
import java.util.random.RandomGenerator;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.block.BlockSupport;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Vehicle;
import org.bukkit.util.BoundingBox;

final class SpawnArea {
    private static final int MAX_COLUMNS = 12;
    private static final int MAX_CANDIDATES = 68;

    record Offset(double x, double z) {}
    record Size(double width, double height) {}

    static void warmUpGroundCheck() {
        Material.STONE.createBlockData().isFaceSturdy(BlockFace.UP, BlockSupport.FULL);
    }

    static Offset sample(double radius, RandomGenerator rng) {
        double distance = radius * Math.sqrt(rng.nextDouble());
        double angle = rng.nextDouble(2 * Math.PI);
        return new Offset(distance * Math.cos(angle), distance * Math.sin(angle));
    }

    static Size size(EntityType type, double scale) {
        Size base = switch (type) {
            case WITHER_SKELETON -> new Size(.71, 2.41);
            case GUARDIAN -> new Size(.86, .86);
            case BLAZE -> new Size(.61, 1.81);
            case SKELETON -> new Size(.61, 2);
            default -> new Size(.61, 1.96);
        };
        return new Size(base.width * scale, base.height * scale);
    }

    static Location pick(World world, SpawnPoint point, MobTemplate template, RandomGenerator rng) {
        return pick(world, point, template.movement().mode(), rng,
                size(template.entity(), template.phases().getFirst().scale()));
    }

    static Location pick(World world, SpawnPoint point, String mode, RandomGenerator rng) {
        return pick(world, point, mode, rng, new Size(.86, mode.equals("swim") ? 1.96 : 2.41));
    }

    private static Location pick(World world, SpawnPoint point, String mode, RandomGenerator rng, Size size) {
        return pick(world, point, mode, rng, size, null);
    }

    static Location returnSpot(Actor actor) {
        var home = actor.home;
        if (!home.isChunkLoaded()) return null;
        var initial = size(actor.spec.entity(), actor.spec.phases().getFirst().scale());
        var size = new Size(Math.max(initial.width, actor.mob.getWidth()), Math.max(initial.height, actor.mob.getHeight()));
        for (double radius : new double[]{0, 1.4}) {
            var point = new SpawnPoint("home", actor.spec.id(), home.getWorld().getName(),
                    home.getX(), home.getY(), home.getZ(), 20, 1, 16, radius, 1);
            Location spot = pick(home.getWorld(), point, actor.spec.movement().mode(),
                    java.util.concurrent.ThreadLocalRandom.current(), size, actor.mob);
            if (spot != null) {
                spot.setYaw(home.getYaw());
                spot.setPitch(home.getPitch());
                return spot;
            }
        }
        return null;
    }

    private static Location pick(World world, SpawnPoint point, String mode, RandomGenerator rng, Size size, LivingEntity returning) {
        if (world == null) return null;
        int search = mode.equals("ground") ? point.searchHeight() : 0;
        int columns = point.radius() == 0 ? 1 : Math.min(MAX_COLUMNS, MAX_CANDIDATES / (2 * search + 1));
        var border = world.getWorldBorder();
        var center = border.getCenter();
        double half = border.getSize() * .5;
        for (int i = 0; i < columns; i++) {
            Offset offset = point.radius() == 0 ? new Offset(0, 0) : sample(point.radius(), rng);
            double x = point.x() + offset.x, z = point.z() + offset.z;
            double r = size.width * .5;
            if (Math.abs(x - center.getX()) + r > half || Math.abs(z - center.getZ()) + r > half
                    || Math.abs(x) + r > 29999984 || Math.abs(z) + r > 29999984) continue;
            int minX = (int) Math.floor(x - r), maxX = (int) Math.ceil(x + r) - 1;
            int minZ = (int) Math.floor(z - r), maxZ = (int) Math.ceil(z + r) - 1;
            if (!loaded(world, minX, maxX, minZ, maxZ)) continue;
            for (int j = 0; j <= 2 * search; j++) {
                int dy = (j % 2 == 0) ? -j / 2 : j / 2 + 1;
                double y = point.y() + dy;
                if (y < world.getMinHeight() || y + size.height > world.getMaxHeight()) continue;
                if (!safe(world, mode, minX, maxX, minZ, maxZ, y, y + size.height)) continue;
                var box = new BoundingBox(x - r, y, z - r, x + r, y + size.height, z + r);
                if (world.getNearbyEntities(box, e -> e != returning && (e instanceof LivingEntity || e instanceof Vehicle)).isEmpty())
                    return new Location(world, x, y, z);
            }
        }
        return null;
    }

    private static boolean loaded(World world, int minX, int maxX, int minZ, int maxZ) {
        for (int x = minX >> 4; x <= maxX >> 4; x++)
            for (int z = minZ >> 4; z <= maxZ >> 4; z++)
                if (!world.isChunkLoaded(x, z)) return false;
        return true;
    }

    private static boolean safe(World world, String mode, int minX, int maxX, int minZ, int maxZ,
                                double bottom, double top) {
        int feet = (int) Math.floor(bottom);
        boolean ground = mode.equals("ground"), swim = mode.equals("swim");
        if (ground && feet == world.getMinHeight()) return false;
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                if (feet > world.getMinHeight()) {
                    Block floor = world.getBlockAt(x, feet - 1, z);
                    if (ground && (!floor.isSolid() || GroundNavigation.hazard(floor)
                            || !floor.getBlockData().isFaceSturdy(BlockFace.UP, BlockSupport.FULL))) return false;
                    if (!floor.isPassable() && floor.getBoundingBox().getMaxY() > bottom) return false;
                }
                for (int y = feet; y < top; y++) {
                    Block body = world.getBlockAt(x, y, z);
                    if (swim ? body.getType() != Material.WATER : !GroundNavigation.clear(body)) return false;
                    if (body.getType() == Material.END_PORTAL || body.getType() == Material.NETHER_PORTAL
                            || body.getType() == Material.END_GATEWAY) return false;
                }
            }
        }
        return true;
    }
}
