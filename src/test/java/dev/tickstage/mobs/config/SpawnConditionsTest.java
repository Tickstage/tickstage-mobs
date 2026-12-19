package dev.tickstage.mobs.config;

import org.bukkit.configuration.InvalidConfigurationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

class SpawnConditionsTest {
    private SpawnPoint point(String fields) throws InvalidConfigurationException {
        return MobCatalog.parse("mobs: {a: {entity: HUSK}}\nspawns: {gate: "
                + "{mob: a, world: world, x: 10, y: 20, z: 30, " + fields + "}}").spawns().get("gate");
    }

    @Test void legacyPointKeepsFixedHeightAndNeedsOnePlayer() throws Exception {
        var legacy = new SpawnPoint("gate", "a", "world", 10, 20, 30, 200, 1, 32, 0, 1);
        assertEquals(legacy, point("conditions: {}"));
        assertEquals(legacy, point("searchHeight: 0"));
        assertEquals(SpawnConditions.DEFAULT, legacy.conditions());
        assertTrue(legacy.conditions().matches(0, false, false, 0, 1, null));
        assertTrue(legacy.conditions().matches(23999, true, true, 15, 1, "minecraft:ocean"));
        assertFalse(legacy.conditions().matches(23999, true, true, 15, 0, null));
    }

    @Test void dayNightAreHalfOpenAndRepeatDaily() throws Exception {
        var day = point("conditions: {time: day}").conditions();
        var night = point("conditions: {time: night}").conditions();
        for (long t : new long[]{0, 11999, 24000, 35999, -24000}) {
            assertTrue(day.matches(t, true, true, 10, 1, null));
            assertFalse(night.matches(t, true, true, 10, 1, null));
        }
        for (long t : new long[]{12000, 23999, 36000, 47999, -1}) {
            assertFalse(day.matches(t, false, false, 10, 1, null));
            assertTrue(night.matches(t, false, false, 10, 1, null));
        }
    }

    @ParameterizedTest
    @CsvSource({"clear,false,false", "rain,true,false", "thunder,true,true", "thunder,false,true"})
    void weatherIsExclusive(String expected, boolean storm, boolean thunder) throws Exception {
        for (String weather : new String[]{"clear", "rain", "thunder", "any"}) {
            var conditions = point("conditions: {weather: " + weather + "}").conditions();
            assertEquals(weather.equals("any") || weather.equals(expected),
                    conditions.matches(0, storm, thunder, 2, 1, null));
        }
    }

    @Test void filtersCombineAndEndpointsAreInclusive() throws Exception {
        var point = point("searchHeight: 8, conditions: {time: night, weather: rain, minLight: 4, maxLight: 6,"
                + " minPlayers: 128, biome: 'minecraft:plains'}");
        assertEquals(8, point.searchHeight());
        var c = point.conditions();
        String plains = "minecraft:plains";
        assertEquals(new SpawnConditions("night", "rain", 4, 6, 128, plains), c);
        assertTrue(c.matches(12000, true, false, 4, 128, plains));
        assertTrue(c.matches(12000, true, false, 6, 129, plains));
        assertFalse(c.matches(12000, true, false, 3, 128, plains));
        assertFalse(c.matches(12000, true, false, 7, 128, plains));
        assertFalse(c.matches(12000, true, false, 5, 127, plains));
        assertFalse(c.matches(12000, true, false, 5, 128, "custom:plains"));
        assertFalse(c.matches(12000, true, false, 5, 128, null));
        assertFalse(c.matches(12000, true, true, 5, 128, plains));
        assertFalse(c.matches(0, true, false, 5, 128, plains));
    }

    @ParameterizedTest
    @CsvSource(delimiter='|', value={
            "searchHeight: -1 | searchHeight",
            "searchHeight: 9 | searchHeight",
            "searchHeight: 3.5 | searchHeight",
            "conditions: true | conditions",
            "conditions: {time: evening} | conditions.time",
            "conditions: {weather: snow} | conditions.weather",
            "conditions: {minLight: -1} | conditions.minLight",
            "conditions: {maxLight: 16} | conditions.maxLight",
            "conditions: {minLight: 2.5} | conditions.minLight",
            "conditions: {minLight: 8, maxLight: 7} | conditions.maxLight",
            "conditions: {minPlayers: 0} | conditions.minPlayers",
            "conditions: {minPlayers: 129} | conditions.minPlayers",
            "conditions: {minPlayers: 1.5} | conditions.minPlayers",
            "conditions: {biome: plains} | conditions.biome",
            "conditions: {biome: 'Minecraft:plains'} | conditions.biome",
            "conditions: {biome: 'minecraft:plains:extra'} | conditions.biome",
            "conditions: {biome: false} | conditions.biome",
            "conditions: {light: 3} | conditions.light"
    })
    void invalidFieldsReportPath(String input, String field) {
        var ex = assertThrows(InvalidConfigurationException.class, () -> point(input));
        assertTrue(ex.getMessage().contains("spawns.gate." + field), ex::getMessage);
    }
}
