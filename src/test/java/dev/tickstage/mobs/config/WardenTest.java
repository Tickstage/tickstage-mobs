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
        assertEquals("point", first.target());
        assertEquals(0, first.staggerTicks());
        var second = boss.phases().getLast();
        assertEquals("aim", second.target());
        assertEquals(.5, second.threshold());
        assertEquals(40, second.staggerTicks());
        assertEquals("warden:ruin_guard", second.guard());
        for (var phase : boss.phases()) {
            assertEquals(1, phase.skillLevel());
            assertEquals(16, phase.skillRange());
        }
        for (var replacement : new String[]{"guard: missing", "guard: warden:ruin_warden", "staggerTicks: 0"})
            assertThrows(InvalidConfigurationException.class, () -> MobCatalog.parse(
                    source.replace("guard: warden:ruin_guard", replacement)));
    }
}
