package dev.tickstage.mobs.config;

import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.entity.EntityType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class MovementModeTest {
    private Movement movement(String type, String options) throws InvalidConfigurationException {
        return CatalogReader.parse("mobs: {a: {entity: " + type + ", movement: {" + options + "}}}")
                .mobs().get("a").movement();
    }

    @ParameterizedTest
    @ValueSource(strings={"ZOMBIE", "HUSK", "VINDICATOR", "SKELETON", "WITHER_SKELETON"})
    void originalTypesSupportGroundOrFlightOnly(String type) throws Exception {
        assertEquals(Movement.DEFAULT, movement(type, "mode: ground"));
        assertEquals(new Movement(0, 60, false, 10, "fly", 8), movement(type, "mode: fly, hoverHeight: 8"));
        assertThrows(InvalidConfigurationException.class, () -> movement(type, "mode: swim"));
    }

    @ParameterizedTest
    @CsvSource({"BLAZE,fly", "GUARDIAN,swim", "DROWNED,swim"})
    void specialistModesAreRequiredForTemplatesButNotSpawnSources(String type, String mode) throws Exception {
        var result = CatalogReader.parse("""
                mobs:
                  a: {entity: %s, movement: {mode: %s}}
                  b: {entity: HUSK}
                natural:
                  source: {world: world, source: %s, mob: b}
                """.formatted(type, mode, type));
        assertEquals(EntityType.valueOf(type), result.natural().get("source").source());
        assertEquals(new Movement(0, 60, false, 10, mode, 0), result.mobs().get("a").movement());
        assertThrows(InvalidConfigurationException.class, () -> CatalogReader.parse("mobs: {a: {entity: " + type + "}}"));
        assertThrows(InvalidConfigurationException.class, () -> movement(type, ""));
        assertThrows(InvalidConfigurationException.class, () -> movement(type, "mode: ground"));
        assertThrows(InvalidConfigurationException.class,
                () -> movement(type, "mode: " + (mode.equals("fly") ? "swim" : "fly")));
    }

    @Test void validatesAfterInheritanceAndWholeSectionOverrides() throws Exception {
        String source = """
                mobs:
                  parent: {entity: BLAZE, movement: {mode: fly, hoverHeight: 1.5}}
                  child: {extends: parent, entity: SKELETON}
                """;
        assertEquals(1.5, CatalogReader.parse(source).mobs().get("child").movement().hoverHeight());
        assertThrows(InvalidConfigurationException.class, () -> CatalogReader.parse(
                source + "  drowned: {extends: parent, entity: DROWNED}\n"));
        assertThrows(InvalidConfigurationException.class, () -> CatalogReader.parse(
                source + "  derived: {extends: parent, movement: {repathTicks: 20}}\n"));
    }

    @ParameterizedTest
    @CsvSource(delimiter='|', value={
            "HUSK | mode: hover | mode",
            "HUSK | mode: ground, hoverHeight: 0 | hoverHeight",
            "HUSK | hoverHeight: 2 | hoverHeight",
            "GUARDIAN | mode: swim, hoverHeight: 0 | hoverHeight",
            "BLAZE | mode: fly, hoverHeight: .nan | hoverHeight",
            "BLAZE | mode: fly, hoverHeight: 8.1 | hoverHeight",
            "HUSK | mode: fly, hoverHeight: -0.1 | hoverHeight"
    })
    void badOptionsReportPath(String type, String options, String field) {
        var error = assertThrows(InvalidConfigurationException.class, () -> movement(type, options));
        assertTrue(error.getMessage().contains("a.movement." + field), error::getMessage);
    }
}
