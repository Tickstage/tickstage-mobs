package dev.tickstage.mobs.config;

import org.bukkit.configuration.InvalidConfigurationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

class MovementTest {
    private MobTemplate mob(String options) throws InvalidConfigurationException {
        return CatalogReader.parse("""
                mobs:
                  guard:
                    entity: HUSK
                    sight: 12
                    keepDistance: 4
                    movement: %s
                """.formatted(options)).mobs().get("guard");
    }

    @Test void omittedDisabledAndEmptyUseDefaults() throws Exception {
        assertEquals(new Movement(0, 60, false, 10),
                CatalogReader.parse("mobs: {a: {entity: HUSK}}").mobs().get("a").movement());
        assertEquals(Movement.DEFAULT, mob("{}").movement());
        assertEquals(Movement.DEFAULT, mob("{strafeRadius: 0}").movement());
    }

    @Test void acceptsInclusiveEndpoints() throws Exception {
        assertEquals(new Movement(4, 10, true, 5),
                mob("{strafeRadius: 4, switchTicks: 10, investigate: true, repathTicks: 5}").movement());
        assertEquals(new Movement(12, 1200, false, 100),
                mob("{strafeRadius: 12, switchTicks: 1200, repathTicks: 100}").movement());
    }

    @Test void requiresMinimumRadiusEvenWithZeroKeepDistance() {
        assertThrows(InvalidConfigurationException.class, () -> CatalogReader.parse(
                "mobs: {a: {entity: HUSK, movement: {strafeRadius: 1.99}}}"));
    }

    @ParameterizedTest
    @CsvSource(delimiter='|', value={
            "true | movement",
            "[] | movement",
            "{strafeRadius: -1} | movement.strafeRadius",
            "{strafeRadius: 3.5} | movement.strafeRadius",
            "{strafeRadius: 12.1} | movement.strafeRadius",
            "{strafeRadius: .nan} | movement.strafeRadius",
            "{switchTicks: 9} | movement.switchTicks",
            "{switchTicks: 1201} | movement.switchTicks",
            "{switchTicks: 65.1} | movement.switchTicks",
            "{investigate: 1} | movement.investigate",
            "{repathTicks: 4} | movement.repathTicks",
            "{repathTicks: 101} | movement.repathTicks",
            "{repathTicks: 5.5} | movement.repathTicks",
            "{strafe: 1} | movement.strafe"
    })
    void rejectsBadSettingsWithPath(String options, String field) {
        var error = assertThrows(InvalidConfigurationException.class, () -> mob(options));
        assertTrue(error.getMessage().contains("guard." + field), error::getMessage);
    }
}
