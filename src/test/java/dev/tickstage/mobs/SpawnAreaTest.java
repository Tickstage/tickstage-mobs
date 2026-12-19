package dev.tickstage.mobs;

import dev.tickstage.mobs.config.MobCatalog;
import dev.tickstage.mobs.config.SpawnPoint;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Random;
import java.util.function.BiFunction;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.bukkit.entity.EntityType;
import org.bukkit.util.BoundingBox;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SpawnAreaTest {
    @Test void samplesUniformDisk() {
        Random rng = new Random(121);
        int inner = 0;
        for (int i=0;i<10000;i++) {
            var p=SpawnArea.sample(6, rng);
            double d=Math.hypot(p.x(), p.z());
            assertTrue(d<=6);
            if (d<=3) inner++;
        }
        assertTrue(inner>2300 && inner<2700);
    }

    private static <T> T stub(Class<T> type, BiFunction<String, Object[], Object> method) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
                (proxy, m, args) -> method.apply(m.getName(), args)));
    }

    private static class Terrain {
        int reads, floor = -1;
        double borderSize = 100;
        boolean occupied;
        Material base = Material.STONE;
        Material body = Material.AIR;
        int blockedY = Integer.MAX_VALUE;
        private Block block(int y) {
            reads++;
            Material kind = y == floor ? base : y == blockedY ? Material.STONE : body;
            return stub(Block.class, (name, args) -> switch (name) {
                case "isSolid" -> kind == Material.STONE || kind == Material.MAGMA_BLOCK;
                case "getType" -> kind;
                case "isPassable" -> kind == Material.AIR || kind == Material.WATER || kind == Material.FIRE;
                case "isLiquid" -> kind == Material.WATER;
                case "getBlockData" -> stub(BlockData.class, (method, parameters) -> method.equals("isFaceSturdy"));
                case "getBoundingBox" -> new BoundingBox(0, y, 0, 1, y + 1, 1);
                default -> throw new AssertionError("Unexpected block access: " + name);
            });
        }

        World world() {
            return stub(World.class, (name, args) -> switch (name) {
                case "getMinHeight" -> -64;
                case "getMaxHeight" -> 320;
                case "isChunkLoaded" -> (int) args[0] == 0 && (int) args[1] == 0;
                case "getBlockAt" -> block((int) args[1]);
                case "getNearbyEntities" -> occupied ? List.of("busy") : List.of();
                case "getWorldBorder" -> stub(WorldBorder.class, (method, params) -> switch (method) {
                    case "getCenter" -> new Location(null, 0, 0, 0);
                    case "getSize" -> borderSize;
                    default -> throw new AssertionError("Unexpected border access: " + method);
                });
                default -> throw new AssertionError("Unexpected world access: " + name);
            });
        }
    }

    private SpawnPoint point(double x, double y, int search) {
        return new SpawnPoint("gate", "guard", "world", x, y, 5.5, 100, 1, 20, 0, 1, null, search);
    }

    @Test void fixedPointChecksSupportHazardsObstructionsAndOccupancy() {
        var terrain = new Terrain();
        var world = terrain.world();
        var point = point(2.5, 0, 0);
        assertNotNull(SpawnArea.pick(world, point, "ground", null));
        terrain.occupied = true;
        assertNull(SpawnArea.pick(world, point, "ground", null));
        terrain.occupied = false;
        terrain.base = Material.MAGMA_BLOCK;
        assertNull(SpawnArea.pick(world, point, "ground", null));
        terrain.base = Material.AIR;
        assertNull(SpawnArea.pick(world, point, "ground", null));
        terrain.base = Material.STONE;
        terrain.body = Material.FIRE;
        assertNull(SpawnArea.pick(world, point, "ground", null));
        terrain.body = Material.AIR;
        terrain.blockedY = 1;
        assertNull(SpawnArea.pick(world, point, "ground", null));
    }

    @Test void boundedSearchUpAndDownKeepsFixedHorizontalCoordinates() {
        var terrain = new Terrain();
        var world = terrain.world();
        for (int dy : new int[]{-8, -1, 1, 8}) {
            terrain.floor = dy - 1;
            assertNull(SpawnArea.pick(world, point(2.5, 0, Math.abs(dy) - 1), "ground", null));
            var at = SpawnArea.pick(world, point(2.5, 0, Math.abs(dy)), "ground", null);
            assertEquals(dy, at.getY());
            assertEquals(2.5, at.getX());
            assertEquals(5.5, at.getZ());
        }
    }

    @Test void bodyCrossingUnloadedChunkBorderOrBuildHeightDoesNotProbeBlocks() {
        var terrain = new Terrain();
        var world = terrain.world();
        for (double x : new double[]{.1, 15.9}) assertNull(SpawnArea.pick(world, point(x, 0, 0), "ground", null));
        assertNull(SpawnArea.pick(world, point(2.5, 319, 0), "fly", null));
        assertNull(SpawnArea.pick(world, point(2.5, -64, 0), "ground", null));
        terrain.borderSize = 16;
        assertNull(SpawnArea.pick(world, point(7.8, 0, 0), "ground", null));
        assertEquals(0, terrain.reads);
    }

    @Test void searchHeightDoesNotMoveFlyingOrSwimmingBodies() {
        var terrain = new Terrain();
        var world = terrain.world();
        var point = point(2.5, 0, 8);
        terrain.blockedY = 1;
        assertNull(SpawnArea.pick(world, point, "fly", null));
        terrain.body = Material.WATER;
        assertNull(SpawnArea.pick(world, point, "swim", null));
        terrain.blockedY = 10;
        assertNotNull(SpawnArea.pick(world, point, "swim", null));
        assertNull(SpawnArea.pick(world, point, "fly", null));
    }

    @Test void templateUsesOpeningScaleForFullBody() throws Exception {
        var terrain = new Terrain();
        var world = terrain.world();
        terrain.blockedY = 2;
        var templates = MobCatalog.parse("""
                mobs:
                  normal: {entity: HUSK}
                  tall: {entity: HUSK, phases: [{id: first, scale: 2}]}
                """).mobs();
        assertNotNull(SpawnArea.pick(world, point(2.5, 0, 0), templates.get("normal"), null));
        assertNull(SpawnArea.pick(world, point(2.5, 0, 0), templates.get("tall"), null));
        assertTrue(SpawnArea.size(EntityType.WITHER_SKELETON, 1).height() > 2);
        assertTrue(SpawnArea.size(EntityType.GUARDIAN, 1).height() < 1);
    }

    @Test void capsSamplingCostOnEmptyTerrain() {
        var terrain = new Terrain();
        terrain.base = Material.AIR;
        var region = new SpawnPoint("gate", "guard", "world", 8.5, 0, 8.5, 20, 1, 20, 5, 1, null, 8);
        assertNull(SpawnArea.pick(terrain.world(), region, "ground", new Random(1)));
        assertEquals(68, terrain.reads);
    }
}
