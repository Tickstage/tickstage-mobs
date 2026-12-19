package dev.tickstage.mobs.config;

import java.util.Map;
import org.bukkit.configuration.InvalidConfigurationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

class DecisionLimitsTest {
    private static final String MOBS = "mobs: {guard: {entity: HUSK}}\n";

    private DecisionLimits limits(String section) throws InvalidConfigurationException {
        return MobCatalog.parse(MOBS + "budget: " + section).budget();
    }

    @Test void allConstructorsApplyDefaults() throws Exception {
        var expected = new DecisionLimits(128, 4000);
        assertEquals(expected, MobCatalog.parse(MOBS).budget());
        assertEquals(expected, limits("{}"));
        assertEquals(expected, new MobCatalog(Map.of(), Map.of()).budget());
        assertEquals(expected, new MobCatalog(Map.of(), Map.of(), Map.of()).budget());
        assertEquals(expected, new MobCatalog(Map.of(), Map.of(), Map.of(), Map.of()).budget());
        assertEquals(expected, new MobCatalog(Map.of(), Map.of(), Map.of(), Map.of(), null).budget());
    }

    @Test void fieldsDefaultIndependentlyAndSupportInclusiveEndpoints() throws Exception {
        assertEquals(new DecisionLimits(1, 4000), limits("{maxDecisions: 1}"));
        assertEquals(new DecisionLimits(128, 0), limits("{maxMicros: 0}"));
        assertEquals(new DecisionLimits(512, 50000), limits("{maxDecisions: 512, maxMicros: 50000}"));
    }

    @Test void programmaticLimitsAreBounded() {
        assertThrows(IllegalArgumentException.class, () -> new DecisionLimits(0, 0));
        assertThrows(IllegalArgumentException.class, () -> new DecisionLimits(513, 0));
        assertThrows(IllegalArgumentException.class, () -> new DecisionLimits(1, -1));
        assertThrows(IllegalArgumentException.class, () -> new DecisionLimits(1, 50001));
    }

    @ParameterizedTest
    @CsvSource(delimiter='|', value={
            "false | budget",
            "[] | budget",
            "{maxDecisions: 0} | budget.maxDecisions",
            "{maxDecisions: 513} | budget.maxDecisions",
            "{maxDecisions: 1.5} | budget.maxDecisions",
            "{maxDecisions: '128'} | budget.maxDecisions",
            "{maxMicros: -1} | budget.maxMicros",
            "{maxMicros: 50001} | budget.maxMicros",
            "{maxMicros: 20.5} | budget.maxMicros",
            "{maxMicros: .nan} | budget.maxMicros",
            "{maxMicros: false} | budget.maxMicros",
            "{maxMillis: 4} | budget.maxMillis"
    })
    void rejectsInvalidLimitsWithPath(String section, String path) {
        var error = assertThrows(InvalidConfigurationException.class, () -> limits(section));
        assertTrue(error.getMessage().contains("root." + path), error::getMessage);
    }
}
