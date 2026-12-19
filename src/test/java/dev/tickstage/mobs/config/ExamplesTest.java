package dev.tickstage.mobs.config;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.bukkit.entity.EntityType;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ExamplesTest {
    private MobCatalog load(String example) throws Exception {
        var catalog = CatalogFiles.load(Path.of("examples", example, "mobs.yml").toFile());
        assertTrue(catalog.spawns().isEmpty());
        assertTrue(catalog.natural().isEmpty());
        for (var mob : catalog.mobs().values()) {
            assertEquals(EntityType.HUSK, mob.entity());
            assertEquals(Integrations.DEFAULT, mob.integrations());
            assertNull(mob.model());
            assertNull(mob.rewards());
            assertTrue(mob.phases().stream().allMatch(phase -> phase.skills().isEmpty()));
        }
        return catalog;
    }

    @Test void quickstartIsOneStandaloneGuard() throws Exception {
        var catalog = load("quickstart");
        assertEquals(Set.of("guard"), catalog.mobs().keySet());
        var guard = catalog.mobs().get("guard");
        assertEquals(Awareness.DEFAULT, guard.awareness());
        assertEquals(1.6, guard.switchRatio());
    }

    @Test void patrolFragmentsCombineIntoOpposingPatrols() throws Exception {
        var catalog = load("patrol");
        assertEquals(Set.of("red_patrol", "blue_patrol"), catalog.mobs().keySet());
        var red = catalog.mobs().get("red_patrol");
        var blue = catalog.mobs().get("blue_patrol");
        assertEquals("red", red.faction());
        assertEquals("blue", blue.faction());
        assertEquals(List.of(blue.faction()), red.awareness().enemies());
        assertEquals(List.of(red.faction()), blue.awareness().enemies());
        assertEquals(List.of(new Waypoint(5, 0), new Waypoint(0, 0)), red.awareness().patrol());
        assertEquals(List.of(new Waypoint(-5, 0), new Waypoint(0, 0)), blue.awareness().patrol());
        for (var mob : List.of(red, blue)) {
            assertFalse(mob.awareness().players());
            assertEquals(10, mob.sight());
            assertEquals(60, mob.health());
            assertEquals(10, mob.combat().windupTicks());
            assertEquals(10, mob.combat().recoveryTicks());
            assertEquals(2, mob.phases().size());
            assertEquals(1, mob.phases().getFirst().scale());
            assertEquals(0.5, mob.phases().getLast().threshold());
            assertEquals(1.25, mob.phases().getLast().scale());
        }
    }
}
