package dev.tickstage.mobs.config;

import java.util.List;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.entity.EntityType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

class TemplateInheritanceTest {
    @Test void inheritsExplicitFieldsAcrossForwardReferencesAndReplacesNestedSections() throws Exception {
        var mobs = CatalogReader.parse("""
                mobs:
                  champion:
                    extends: veteran
                    damage: 12
                    movement: {investigate: true}
                    growth: {minLevel: 6}
                    drops: []
                    weights: {approach: 3}
                  veteran:
                    extends: ruins:base
                    health: 60
                  ruins:base:
                    entity: HUSK
                    damage: 6
                    health: 30
                    weights: {melee: 2}
                    movement: {repathTicks: 50}
                    growth: {minLevel: 2, maxLevel: 9, eliteChance: 1}
                    drops: [{material: EMERALD}]
                """).mobs();
        assertEquals(List.of("champion", "veteran", "ruins:base"), List.copyOf(mobs.keySet()));
        var champion = mobs.get("champion");
        assertEquals("champion", champion.name());
        assertEquals(60, champion.health());
        assertEquals(12, champion.damage());
        assertEquals(EntityType.HUSK, champion.entity());
        assertEquals(new Growth(6, 6, 0, 0, 0, 1, 1), champion.growth());
        assertEquals(new Movement(0, 60, true, 10), champion.movement());
        assertEquals(1, champion.phases().getFirst().weights().melee());
        assertEquals(3, champion.phases().getFirst().weights().approach());
        assertTrue(champion.drops().isEmpty());
        assertEquals(1, mobs.get("veteran").drops().size());
        assertEquals(30, mobs.get("ruins:base").health());
        assertEquals(9, mobs.get("veteran").growth().maxLevel());
    }

    @Test void defaultsAndFixedLevels() throws Exception {
        var mobs = CatalogReader.parse("""
                mobs:
                  base: {entity: HUSK, name: Guardian}
                  fixed: {extends: base, growth: {minLevel: 12, healthPerLevel: 2, damagePerLevel: 0.5,
                    eliteChance: 0.2, eliteHealth: 1.5, eliteDamage: 2}}
                  upper: {extends: base, growth: {maxLevel: 1000}}
                  empty: {extends: fixed, growth: {}}
                """).mobs();
        assertEquals(Growth.DEFAULT, mobs.get("base").growth());
        assertEquals("Guardian", mobs.get("fixed").name());
        assertEquals(new Growth(12, 12, 2, .5, .2, 1.5, 2), mobs.get("fixed").growth());
        assertEquals(new Growth(1, 1000, 0, 0, 0, 1, 1), mobs.get("upper").growth());
        assertEquals(Growth.DEFAULT, mobs.get("empty").growth());
    }

    @Test void depthIncludesTheRootEvenIfParentsHaveAlreadyBeenParsed() throws Exception {
        StringBuilder chain = new StringBuilder("mobs:\n  t1: {entity: HUSK}\n");
        for (int i = 2; i <= 16; i++)
            chain.append("  t").append(i).append(": {extends: t").append(i - 1).append("}\n");
        assertEquals(16, CatalogReader.parse(chain.toString()).mobs().size());
        chain.append("  t17: {extends: t16}\n");
        var error = assertThrows(InvalidConfigurationException.class, () -> CatalogReader.parse(chain.toString()));
        assertTrue(error.getMessage().contains("depth"), error::getMessage);
    }

    @ParameterizedTest
    @CsvSource(delimiter='|', value={
            "{a: {extends: a}} | a.extends",
            "{a: {extends: b}, b: {extends: c}, c: {extends: a}} | c.extends",
            "{a: {extends: missing}} | a.extends",
            "{a: {extends: [one, two]}} | a.extends",
            "{a: {entity: HUSK, sight: 8}, b: {extends: a, reach: 10}} | b.sight",
            "{a: {entity: HUSK, growth: 2}} | a.growth",
            "{a: {entity: HUSK, growth: {minLevel: 0}}} | a.growth.minLevel",
            "{a: {entity: HUSK, growth: {minLevel: 1.2}}} | a.growth.minLevel",
            "{a: {entity: HUSK, growth: {minLevel: 5, maxLevel: 3}}} | a.growth.maxLevel",
            "{a: {entity: HUSK, growth: {maxLevel: 1001}}} | a.growth.maxLevel",
            "{a: {entity: HUSK, growth: {healthPerLevel: 101}}} | a.growth.healthPerLevel",
            "{a: {entity: HUSK, growth: {damagePerLevel: -1}}} | a.growth.damagePerLevel",
            "{a: {entity: HUSK, growth: {eliteChance: .nan}}} | a.growth.eliteChance",
            "{a: {entity: HUSK, growth: {eliteChance: 1.1}}} | a.growth.eliteChance",
            "{a: {entity: HUSK, growth: {eliteHealth: 11}}} | a.growth.eliteHealth",
            "{a: {entity: HUSK, growth: {eliteDamage: 0.9}}} | a.growth.eliteDamage",
            "{a: {entity: HUSK, growth: {level: 1}}} | a.growth.level"
    })
    void rejectsMalformedTemplate(String value, String path) {
        var error = assertThrows(InvalidConfigurationException.class, () -> CatalogReader.parse("mobs: " + value));
        assertTrue(error.getMessage().contains(path), error::getMessage);
    }
}
