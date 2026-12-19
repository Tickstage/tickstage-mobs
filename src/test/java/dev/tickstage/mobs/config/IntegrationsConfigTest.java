package dev.tickstage.mobs.config;

import java.util.List;
import org.bukkit.configuration.InvalidConfigurationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

class IntegrationsConfigTest {
    private static final String TABLE = "lootTables: {main: [{id: emerald, material: EMERALD}]}\n";

    @Test void defaultAndExplicitIntegrationsRespectTemplateInheritance() throws Exception {
        var mobs = MobCatalog.parse("""
                mobs:
                  base: {entity: HUSK}
                  parent:
                    extends: base
                    integrations: {region: worldguard, attributes: "custom:stats.v1"}
                  child: {extends: parent}
                  reset: {extends: parent, integrations: {}}
                  area: {extends: parent, integrations: {region: "demo:zone"}}
                """).mobs();
        assertEquals(new Integrations("", ""), mobs.get("base").integrations());
        assertEquals(Integrations.DEFAULT, mobs.get("reset").integrations());
        assertEquals(new Integrations("worldguard", "custom:stats.v1"), mobs.get("parent").integrations());
        assertEquals(mobs.get("parent").integrations(), mobs.get("child").integrations());
        assertEquals(new Integrations("demo:zone", ""), mobs.get("area").integrations());
    }

    @Test void additionalRewardsAreIndependentAndKeepTheOriginalTable() throws Exception {
        var catalog = MobCatalog.parse(TABLE + """
                mobs:
                  base: {entity: HUSK, rewards: {table: main}}
                  money: {extends: base, rewards: {table: main, money: 0.01}}
                  item: {extends: base, rewards: {table: main, customItem: 'custom:token'}}
                  both:
                    extends: base
                    rewards: {table: main, money: 1000000000, customItem: 'custom:token', customAmount: 64}
                """);
        var rewards = catalog.mobs();
        var entries = catalog.lootTables().get("main");
        assertEquals(new PersonalRewards("main", 0, 48, entries, 0, "", 1), rewards.get("base").rewards());
        assertEquals(new PersonalRewards("main", 0, 48, entries, 0.01, "", 1), rewards.get("money").rewards());
        assertEquals(new PersonalRewards("main", 0, 48, entries, 0, "custom:token", 1), rewards.get("item").rewards());
        assertEquals(new PersonalRewards("main", 0, 48, entries, 1e9, "custom:token", 64), rewards.get("both").rewards());
        assertEquals("", new PersonalRewards("main", 0, 48, List.of()).customItem());
    }

    @ParameterizedTest
    @CsvSource(delimiter='|', value={
            "integrations: false | integrations",
            "integrations: {regions: x} | integrations.regions",
            "integrations: {region: WorldGuard} | integrations.region",
            "integrations: {region: a:b:c} | integrations.region",
            "integrations: {attributes: true} | integrations.attributes",
            "integrations: {attributes: ' '} | integrations.attributes",
            "rewards: {money: 5} | rewards.table",
            "rewards: {table: main, money: 0} | rewards.money",
            "rewards: {table: main, money: -1} | rewards.money",
            "rewards: {table: main, money: 1000000001} | rewards.money",
            "rewards: {table: main, money: .nan} | rewards.money",
            "rewards: {table: main, customItem: token} | rewards.customItem",
            "rewards: {table: main, customItem: 'Custom:token'} | rewards.customItem",
            "rewards: {table: main, customItem: 'custom:'} | rewards.customItem",
            "rewards: {table: main, customItem: 'custom:bad:token'} | rewards.customItem",
            "rewards: {table: main, customAmount: 1} | rewards.customAmount",
            "rewards: {table: main, customItem: 'custom:token', customAmount: 0} | rewards.customAmount",
            "rewards: {table: main, customItem: 'custom:token', customAmount: 65} | rewards.customAmount",
            "rewards: {table: main, customItem: 'custom:token', customAmount: 1.5} | rewards.customAmount"
    })
    void invalidFieldsIncludePath(String options, String path) {
        var error = assertThrows(InvalidConfigurationException.class,
                () -> MobCatalog.parse(TABLE + "mobs: {guard: {entity: HUSK, " + options + "}}"));
        assertTrue(error.getMessage().contains("guard." + path), error::getMessage);
    }
}
