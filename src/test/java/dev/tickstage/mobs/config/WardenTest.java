package dev.tickstage.mobs.config;

import java.nio.file.Files;
import java.nio.file.Path;
import org.bukkit.configuration.InvalidConfigurationException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WardenTest {
    @Test void verifiesEncounterAndInvalidLinks() throws Exception {
        var source = Files.readString(Path.of("examples/warden/mobs/warden.yml"));
        var boss = MobCatalog.parse(source).mobs().get("warden:ruin_warden");
        assertEquals(2, boss.phases().size());
        var first = boss.phases().getFirst();
        assertEquals("point", first.skills().getFirst().target());
        assertEquals(0, first.skills().getFirst().staggerTicks());
        var second = boss.phases().getLast();
        assertEquals("aim", second.skills().getFirst().target());
        assertEquals(.5, second.threshold());
        assertEquals(40, second.skills().getFirst().staggerTicks());
        assertEquals("warden:ruin_guard", second.summon().mob());
        for (var phase : boss.phases()) {
            assertEquals(1, phase.skills().getFirst().level());
            assertEquals(phase == first ? 16 : 7, phase.skills().getFirst().range());
        }
        assertEquals(5, second.skills().getFirst().breakDamage());
        assertEquals(50, second.skills().getFirst().breakImmunityTicks());
        assertEquals(0, first.skills().getFirst().breakDamage());
        for (String value : new String[]{"0", "-1", ".inf", ".nan"})
            assertThrows(InvalidConfigurationException.class, () -> MobCatalog.parse(
                    source.replace("breakDamage: 5", "breakDamage: " + value)));
        assertThrows(InvalidConfigurationException.class, () -> MobCatalog.parse(source.replace("staggerTicks: 40", "")));
        assertThrows(InvalidConfigurationException.class, () -> MobCatalog.parse(source.replace("breakImmunityTicks: 50", "breakImmunityTicks: 1201")));
        for (var replacement : new String[]{"summon: {mob: missing}", "summon: {mob: warden:ruin_warden}", "summon: {mob: warden:ruin_guard, count: 9}", "summon: {mob: warden:ruin_guard, radius: 0}"})
            assertThrows(InvalidConfigurationException.class, () -> MobCatalog.parse(
                    source.replace("summon: {mob: warden:ruin_guard}", replacement)));
    }
}
