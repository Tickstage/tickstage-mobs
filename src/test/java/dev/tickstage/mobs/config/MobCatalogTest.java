package dev.tickstage.mobs.config;

import static org.junit.jupiter.api.Assertions.*;

import dev.tickstage.mobs.ai.Weights;
import java.nio.file.Files;
import java.nio.file.Path;
import org.bukkit.Material;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.entity.EntityType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class MobCatalogTest {
    @TempDir Path dir;

    private MobCatalog load(String text) throws Exception {
        return MobCatalog.load(Files.writeString(dir.resolve("mobs.yml"), text).toFile());
    }

    @Test void defaultsAndOptionalSpawn() throws Exception {
        var result = load("""
                mobs:
                  demo:guard.v1:
                    entity: VINDICATOR
                    phases:
                      - {id: start, skill: "demo:first", skillLevel: 4}
                spawns:
                  gate: {mob: 'demo:guard.v1', world: world, x: 0, y: 75, z: 2.5}
                """);
        var mob = result.mobs().get("demo:guard.v1");
        assertEquals("demo:first", mob.phases().getFirst().skill());
        assertEquals(4, mob.phases().getFirst().skillLevel());
        assertEquals(20, mob.health());
        assertEquals(EntityType.VINDICATOR, mob.entity());
        assertEquals(new SpawnPoint("gate", mob.id(), "world", 0, 75, 2.5, 200, 1, 32),
                result.spawns().get("gate"));
        assertThrows(UnsupportedOperationException.class, () -> mob.phases().clear());
        assertThrows(UnsupportedOperationException.class, () -> result.spawns().clear());
    }

    @Test void minimalTemplate() throws Exception {
        var mob = load("mobs: {test: {entity: ZOMBIE}}").mobs().get("test");
        assertEquals(1, mob.phases().size());
        assertEquals(1, mob.phases().getFirst().threshold());
        assertTrue(mob.phases().getFirst().skill().isEmpty());
        assertEquals(0, mob.phases().getFirst().skillRange());
        assertEquals("enemy", mob.phases().getFirst().target());
        assertEquals(Weights.DEFAULT, mob.phases().getFirst().weights());
        assertEquals("neutral", mob.faction());
        assertFalse(mob.bossBar());
        assertEquals(0, mob.keepDistance());
        assertEquals(0, mob.assistRadius());
    }

    @Test void phaseWeightsOverlayTemplateIndependently() throws Exception {
        var phases = load("""
                mobs:
                  demo:
                    entity: HUSK
                    weights: {approach: 0.2, retreat: 3, melee: 0, wait: 1.5}
                    phases:
                      - {id: first, weights: {melee: 10, cast: 2}}
                      - {id: next, threshold: 0.6, weights: {wait: 0}}
                      - {id: last, threshold: 0.2}
                """).mobs().get("demo").phases();
        assertEquals(new Weights(10, 2, 0.2, 3, 1.5), phases.get(0).weights());
        assertEquals(new Weights(0, 1, 0.2, 3, 0), phases.get(1).weights());
        assertEquals(new Weights(0, 1, 0.2, 3, 1.5), phases.get(2).weights());
    }

    @Test void defaultPhaseInheritsWeights() throws Exception {
        var mob = load("mobs: {test: {entity: HUSK, weights: {melee: 2}}}").mobs().get("test");
        assertEquals(new Weights(2, 1, 1, 1, 1), mob.phases().getFirst().weights());
    }

    @Test void groupControlsAndSkillTargets() throws Exception {
        var mob = load("""
                mobs:
                  demo:
                    entity: HUSK
                    faction: ruins
                    keepDistance: 4.5
                    bossBar: true
                    assistRadius: 8
                    phases:
                      - {id: first, skill: crystal, target: point}
                      - {id: next, threshold: 0.2, skill: recover, target: self}
                """).mobs().get("demo");
        assertEquals("ruins", mob.faction());
        assertEquals(4.5, mob.keepDistance());
        assertTrue(mob.bossBar());
        assertEquals(8, mob.assistRadius());
        assertEquals("point", mob.phases().getFirst().target());
        assertEquals("self", mob.phases().getLast().target());
    }

    @Test void shippedConfigWorksWithAndWithoutOptionalSpawn() throws Exception {
        String sample = Files.readString(Path.of("src/main/resources/mobs.yml"));
        var catalog = load(sample);
        assertTrue(catalog.spawns().isEmpty());
        var guard = catalog.mobs().get("guard");
        assertEquals(0.4, guard.phases().getLast().threshold());
        assertEquals(new Drop(Material.IRON_NUGGET, 1, 0.5), guard.drops().getFirst());
        var enabled = load(sample + """
                spawns:
                  gate:
                    mob: guard
                    world: world
                    x: 0.5
                    y: 80
                    z: 0.5
                    respawnTicks: 200
                    limit: 1
                    activationRange: 32
                """);
        assertEquals("guard", enabled.spawns().get("gate").mob());
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "mobs: {} | mobs",
            "mobs: {guard: {entity: HUSK, weights: 1}} | guard.weights",
            "mobs: {guard: {entity: HUSK, weights: {spell: 1}}} | guard.weights.spell",
            "mobs: {guard: {entity: HUSK, weights: {cast: .nan}}} | guard.weights.cast",
            "mobs: {guard: {entity: HUSK, weights: {melee: -1}}} | guard.weights.melee",
            "mobs: {guard: {entity: HUSK, phases: [{id: a, weights: [1]}]}} | phases[0].weights",
            "mobs: {guard: {entity: HUSK, phases: [{id: a, weights: {wait: 11}}]}} | phases[0].weights.wait",
            "mobs: {guard: {entity: HUSK, phases: [{id: a, weights: {wait: false}}]}} | phases[0].weights.wait",
            "mobs: {guard: {entity: HUSK, faction: Wrong}} | guard.faction",
            "mobs: {guard: {entity: HUSK, bossBar: 42}} | guard.bossBar",
            "mobs: {guard: {entity: HUSK, keepDistance: 19}} | guard.keepDistance",
            "mobs: {guard: {entity: HUSK, assistRadius: 2.5}} | guard.assistRadius",
            "mobs: {guard: {entity: HUSK, phases: [{id: a, skill: crystal, target: fish}]}} | phases[0].target",
            "mobs: {guard: {entity: HUSK, phases: [{id: a, target: self}]}} | phases[0].skill",
            "mobs: {guard: {entity: HUSK, entity: ZOMBIE}} | duplicate key",
            "mobs: {guard: {entity: HUSK}, guard: {entity: ZOMBIE}} | duplicate key",
            "mobs: {guard: {entity: ARMOR_STAND}} | guard.entity",
            "mobs: {guard: {entity: HUSK, healht: 1}} | guard.healht",
            "mobs: {guard: {entity: HUSK, health: .nan}} | guard.health",
            "mobs: {guard: {entity: HUSK, damage: .inf}} | guard.damage",
            "mobs: {guard: {entity: HUSK, speed: -1}} | guard.speed",
            "mobs: {guard: {entity: HUSK, leash: 2}} | guard.leash",
            "mobs: {guard: {entity: HUSK, attackTicks: 2.5}} | guard.attackTicks",
            "mobs: {guard: {entity: HUSK, threatDecay: 1.5}} | guard.threatDecay",
            "mobs: {guard: {entity: HUSK, switchRatio: false}} | guard.switchRatio",
            "mobs: {guard: {entity: HUSK, phases: []}} | guard.phases",
            "mobs: {guard: {entity: HUSK, phases: [{id: a, threshold: 0.5}]}} | phases[0].threshold",
            "mobs: {guard: {entity: HUSK, phases: [{id: a}, {id: b}]}} | phases[1].threshold",
            "mobs: {guard: {entity: HUSK, phases: [{id: a}, {id: a, threshold: 0.5}]}} | phases[1].id",
            "mobs: {guard: {entity: HUSK, phases: [{id: a, skillLevel: 2}]}} | phases[0].skill",
            "mobs: {guard: {entity: HUSK, drops: [{material: AIR}]}} | drops[0].material",
            "mobs: {guard: {entity: HUSK, drops: [{material: PAPER, chance: 4}]}} | drops[0].chance",
            "mobs: {guard: {entity: HUSK, drops: [null]}} | guard.drops[0]",
            "mobs: {guard: {entity: HUSK, drops: [1]}} | guard.drops[0]",
            "{mobs: {guard: {entity: HUSK}}, spawns: {gate: {mob: ghost}}} | spawns.gate.mob",
            "{mobs: {guard: {entity: HUSK}}, spawns: {gate: {mob: guard, world: world}}} | spawns.gate.x",
    })
    void rejectsInvalidInputWithPath(String source, String path) {
        var error = assertThrows(InvalidConfigurationException.class, () -> load(source));
        assertTrue(error.getMessage().contains("mobs.yml:"), error::getMessage);
        assertTrue(error.getMessage().contains(path), error::getMessage);
    }
}
