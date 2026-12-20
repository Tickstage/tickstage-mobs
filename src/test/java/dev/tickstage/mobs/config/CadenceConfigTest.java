package dev.tickstage.mobs.config;

import org.bukkit.configuration.InvalidConfigurationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

class CadenceConfigTest {
    private CadenceSpec cadence(String section) throws InvalidConfigurationException {
        return MobCatalog.parse("mobs: {a: {entity: HUSK, sight: 12, leash: 25, cadence: " + section + "}}")
                .mobs().get("a").cadence();
    }

    @Test void missingFieldsUseTemplateLeash() throws Exception {
        var template = MobCatalog.parse("mobs: {a: {entity: HUSK, sight: 12, leash: 25}}").mobs().get("a");
        assertEquals(new CadenceSpec(15, 60, 25), template.cadence());
        assertEquals(template.cadence(), cadence("{}"));
        assertEquals(new CadenceSpec(100, 100, 25), cadence("{idleTicks: 100}"));
        assertEquals(new CadenceSpec(15, 60, 48),
                MobCatalog.parse("mobs: {a: {entity: HUSK, sight: 48}}").mobs().get("a").cadence());
    }

    @Test void inheritanceUsesChildLeashAndReplacesWholeSection() throws Exception {
        var mobs = MobCatalog.parse("""
                mobs:
                  base: {entity: HUSK, cadence: {idleTicks: 20, sleepTicks: 200}}
                  scout: {extends: base, leash: 99.5}
                  captain: {extends: base, leash: 50, cadence: {sleepRadius: 20}}
                """).mobs();
        assertEquals(new CadenceSpec(20, 200, 99.5), mobs.get("scout").cadence());
        assertEquals(new CadenceSpec(15, 60, 20), mobs.get("captain").cadence());
    }

    @Test void inclusiveEndpoints() throws Exception {
        assertEquals(new CadenceSpec(5, 5, 12), cadence("{idleTicks: 5, sleepTicks: 5, sleepRadius: 12}"));
        assertEquals(new CadenceSpec(100, 400, 256), cadence("{idleTicks: 100, sleepTicks: 400, sleepRadius: 256}"));
    }

    @ParameterizedTest
    @CsvSource(delimiter='|', value={
            "false | cadence",
            "[] | cadence",
            "{idleTicks: 4} | cadence.idleTicks",
            "{idleTicks: 5.5} | cadence.idleTicks",
            "{idleTicks: 101} | cadence.idleTicks",
            "{sleepTicks: 14} | cadence.sleepTicks",
            "{idleTicks: 99, sleepTicks: 98} | cadence.sleepTicks",
            "{sleepTicks: 100.5} | cadence.sleepTicks",
            "{sleepTicks: 401} | cadence.sleepTicks",
            "{sleepRadius: 11.99} | cadence.sleepRadius",
            "{sleepRadius: 256.1} | cadence.sleepRadius",
            "{sleepRadius: .nan} | cadence.sleepRadius",
            "{sleepRadius: false} | cadence.sleepRadius",
            "{radius: 50} | cadence.radius"
    })
    void badOptionsReportPath(String section, String path) {
        var error = assertThrows(InvalidConfigurationException.class, () -> cadence(section));
        assertTrue(error.getMessage().contains("a." + path), error::getMessage);
    }
}
