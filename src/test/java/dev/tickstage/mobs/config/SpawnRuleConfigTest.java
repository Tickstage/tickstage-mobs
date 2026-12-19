package dev.tickstage.mobs.config;

import java.util.List;
import java.util.Map;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.entity.EntityType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

class SpawnRuleConfigTest {
    private static final String BASE = "mobs: {guard: {entity: HUSK}}\n";

    @Test void oldCatalogAndPointUseSingleSpawnDefaults() throws Exception {
        var result = CatalogReader.parse(BASE + """
                spawns:
                  gate: {mob: guard, world: world, x: 1, y: 2, z: 3}
                """);
        var legacy = new SpawnPoint("gate", "guard", "world", 1, 2, 3, 200, 1, 32);
        assertEquals(0, legacy.radius());
        assertEquals(1, legacy.waveSize());
        assertEquals(result, new MobCatalog(result.mobs(), Map.of("gate", legacy)));
        assertTrue(result.natural().isEmpty());
    }

    @Test void supportsBoundedAreaAndWaveCombinations() throws Exception {
        var result = CatalogReader.parse(BASE + """
                spawns:
                  pack: {mob: guard, world: world, x: 1, y: 2, z: 3, radius: 64, limit: 128, waveSize: 128}
                  circle: {mob: guard, world: world, x: 1, y: 2, z: 3, radius: 0.5}
                  wave: {mob: guard, world: world, x: 1, y: 2, z: 3, waveSize: 2, limit: 3}
                """).spawns();
        assertEquals(128, result.get("pack").waveSize());
        assertEquals(64, result.get("pack").radius());
        assertEquals(1, result.get("circle").waveSize());
        assertEquals(0.5, result.get("circle").radius());
        assertEquals(2, result.get("wave").waveSize());
        assertEquals(0, result.get("wave").radius());
    }

    @ParameterizedTest
    @CsvSource(delimiter='|', value={
            "radius: -0.1 | radius",
            "radius: 64.1 | radius",
            "radius: .nan | radius",
            "waveSize: 1.5, limit: 2 | waveSize",
            "waveSize: 0 | waveSize",
            "waveSize: 2 | waveSize",
            "waveSize: 4, limit: 3 | waveSize"
    })
    void rejectsInvalidWaves(String fields, String field) {
        var error = assertThrows(InvalidConfigurationException.class, () -> CatalogReader.parse(
                BASE + "spawns: {gate: {mob: guard, world: world, x: 1, y: 2, z: 3, " + fields + "}}"));
        assertTrue(error.getMessage().contains("spawns.gate." + field), error::getMessage);
    }

    @Test void distinctWorldOrSourceIsAllowedAndRulesAreImmutable() throws Exception {
        var result = CatalogReader.parse(BASE + """
                natural:
                  ruins:gate: {mob: guard, world: world, source: ZOMBIE}
                  two: {mob: guard, world: World, source: ZOMBIE, chance: 0, limit: 1}
                  three: {mob: guard, world: world, source: HUSK, chance: 0.5, limit: 128}
                  four: {mob: guard, world: world, source: VINDICATOR}
                  five: {mob: guard, world: world, source: SKELETON}
                  six: {mob: guard, world: world, source: WITHER_SKELETON}
                """).natural();
        assertEquals(List.of("ruins:gate", "two", "three", "four", "five", "six"), List.copyOf(result.keySet()));
        assertEquals(new NaturalRule("ruins:gate", "world", EntityType.ZOMBIE, "guard", 1, 16),
                result.get("ruins:gate"));
        assertEquals(new NaturalRule("two", "World", EntityType.ZOMBIE, "guard", 0, 1), result.get("two"));
        assertEquals(new NaturalRule("three", "world", EntityType.HUSK, "guard", 0.5, 128), result.get("three"));
        assertThrows(UnsupportedOperationException.class, result::clear);
    }

    @ParameterizedTest
    @CsvSource(delimiter='|', value={
            "[] | natural",
            "{Bad: {world: world, source: ZOMBIE, mob: guard}} | natural.Bad",
            "{a: {world: world, source: ZOMBIE, mob: guard}, b: {world: world, source: ZOMBIE, mob: guard}} | natural.b.source",
            "{a: {source: ZOMBIE, mob: guard}} | natural.a.world",
            "{a: {world: world, mob: guard}} | natural.a.source",
            "{a: {world: world, source: COW, mob: guard}} | natural.a.source",
            "{a: {world: world, source: UNKNOWN, mob: guard}} | natural.a.source",
            "{a: {world: world, source: ZOMBIE}} | natural.a.mob",
            "{a: {world: world, source: ZOMBIE, mob: missing}} | natural.a.mob",
            "{a: {world: world, source: ZOMBIE, mob: guard, chance: -1}} | natural.a.chance",
            "{a: {world: world, source: ZOMBIE, mob: guard, chance: 1.01}} | natural.a.chance",
            "{a: {world: world, source: ZOMBIE, mob: guard, chance: .inf}} | natural.a.chance",
            "{a: {world: world, source: ZOMBIE, mob: guard, limit: 0}} | natural.a.limit",
            "{a: {world: world, source: ZOMBIE, mob: guard, limit: 129}} | natural.a.limit",
            "{a: {world: world, source: ZOMBIE, mob: guard, limit: 2.5}} | natural.a.limit",
            "{a: {world: world, source: ZOMBIE, mob: guard, radius: 4}} | natural.a.radius"
    })
    void rejectsNaturalRuleWithPath(String rules, String field) {
        var error = assertThrows(InvalidConfigurationException.class, () -> CatalogReader.parse(BASE + "natural: " + rules));
        assertTrue(error.getMessage().contains(field), error::getMessage);
    }
}
