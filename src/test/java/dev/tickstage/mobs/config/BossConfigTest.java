package dev.tickstage.mobs.config;

import org.bukkit.configuration.InvalidConfigurationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

class BossConfigTest {
    private BossSpec boss(String section) throws InvalidConfigurationException {
        return MobCatalog.parse("mobs: {guard: {entity: HUSK, boss: " + section + "}}")
                .mobs().get("guard").boss();
    }

    @Test void bossIsOptionalAndIndependentOfBossBar() throws Exception {
        var mobs = MobCatalog.parse("""
                mobs:
                  guard: {entity: HUSK, bossBar: true}
                  first:
                    extends: guard
                    boss: {pool: 'demo:ruins.a', shield: 50.5, enrageTicks: 200, enrageDamage: 2, enrageSpeed: 1.4}
                  second: {extends: first}
                  independent: {extends: first, boss: {}}
                """).mobs();
        assertNull(mobs.get("guard").boss());
        assertEquals(new BossSpec("demo:ruins.a", 50.5, 200, 2, 1.4, 100), mobs.get("first").boss());
        assertEquals(mobs.get("first").boss(), mobs.get("second").boss());
        assertEquals(new BossSpec("", 0, 0, 1.5, 1.2, 100), mobs.get("independent").boss());
        assertFalse(MobCatalog.parse("mobs: {a: {entity: HUSK, boss: {shield: 5}}}").mobs().get("a").bossBar());
    }

    @Test void explicitRoom() throws Exception {
        assertEquals("east", boss("{pool: twins, room: east}").room());
    }

    @Test void inclusiveBounds() throws Exception {
        assertEquals(new BossSpec("", 0, 0, 1, 1, 5),
                boss("{shield: 0, enrageTicks: 0, enrageDamage: 1, enrageSpeed: 1, wipeTicks: 5}"));
        assertEquals(new BossSpec("", 1024, 72000, 10, 3, 72000),
                boss("{shield: 1024, enrageTicks: 72000, enrageDamage: 10, enrageSpeed: 3, wipeTicks: 72000}"));
    }

    @ParameterizedTest
    @CsvSource(delimiter='|', value={
            "true | boss",
            "[] | boss",
            "{room: east} | boss.room",
            "{pool: twins, room: BadName} | boss.room",
            "{pool: BadName} | boss.pool",
            "{pool: ' '} | boss.pool",
            "{pool: 'a:b:c'} | boss.pool",
            "{shield: -1} | boss.shield",
            "{shield: 1024.1} | boss.shield",
            "{shield: .nan} | boss.shield",
            "{enrageTicks: -1} | boss.enrageTicks",
            "{enrageTicks: 72001} | boss.enrageTicks",
            "{enrageTicks: 10.5} | boss.enrageTicks",
            "{enrageDamage: 0.99} | boss.enrageDamage",
            "{enrageDamage: 10.01} | boss.enrageDamage",
            "{enrageSpeed: 0.99} | boss.enrageSpeed",
            "{enrageSpeed: 3.1} | boss.enrageSpeed",
            "{enrageSpeed: .inf} | boss.enrageSpeed",
            "{wipeTicks: 4} | boss.wipeTicks",
            "{wipeTicks: 5.5} | boss.wipeTicks",
            "{wipeTicks: 72001} | boss.wipeTicks",
            "{wipe: true} | boss.wipe"
    })
    void invalidOptionsReportPath(String section, String path) {
        var error = assertThrows(InvalidConfigurationException.class, () -> boss(section));
        assertTrue(error.getMessage().contains("guard." + path), error::getMessage);
    }
}
