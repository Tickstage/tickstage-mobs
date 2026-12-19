package dev.tickstage.mobs.config;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.bukkit.Material;
import org.bukkit.configuration.InvalidConfigurationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

class RewardsConfigTest {
    private static final String BASE = "mobs: {a: {entity: HUSK}}\n";

    @Test void inheritedPersonalRewardsAndGroundDropsCoexist() throws Exception {
        var catalog = CatalogReader.parse("""
                mobs:
                  base:
                    entity: HUSK
                    drops: [{material: PAPER}]
                    rewards: {table: 'demo:common'}
                  child: {extends: base}
                  other: {extends: base, rewards: {table: other, minShare: 1, radius: 256}}
                lootTables:
                  demo:common:
                    - {id: gem, material: DIAMOND}
                    - {id: coin, material: GOLD_NUGGET, amount: 64, chance: 0, pity: 10000}
                  other:
                    - {id: gem, material: EMERALD, chance: 0.5}
                """);
        var defaults = new PersonalRewards("demo:common", 0, 48, List.of(
                new Reward("gem", Material.DIAMOND, 1, 1, 0),
                new Reward("coin", Material.GOLD_NUGGET, 64, 0, 10000)));
        assertEquals(defaults, catalog.mobs().get("base").rewards());
        assertEquals(defaults, catalog.mobs().get("child").rewards());
        assertEquals(new PersonalRewards("other", 1, 256,
                List.of(new Reward("gem", Material.EMERALD, 1, 0.5, 0))), catalog.mobs().get("other").rewards());
        assertEquals(List.of(new Drop(Material.PAPER, 1, 1)), catalog.mobs().get("child").drops());
        assertThrows(UnsupportedOperationException.class, catalog.lootTables()::clear);
        assertThrows(UnsupportedOperationException.class, catalog.lootTables().get("other")::clear);
        assertThrows(UnsupportedOperationException.class, catalog.mobs().get("child").rewards().entries()::clear);
    }

    @Test void validatesStackLimitEvenForUnreferencedTable() throws Exception {
        var catalog = CatalogReader.parse(BASE + "lootTables: {unused: [{id: blade, material: IRON_SWORD, amount: 2}]}");
        assertNull(catalog.mobs().get("a").rewards());
        var error = assertThrows(InvalidConfigurationException.class, () -> catalog.validateItems(material -> 1));
        assertTrue(error.getMessage().contains("lootTables.unused[0]"));
    }

    @Test void tableSizeLimitIncludesLastSlot() throws Exception {
        String entries = IntStream.range(0, 64).mapToObj(i -> "{id: r" + i + ", material: PAPER}")
                .collect(Collectors.joining(", "));
        String start = BASE + "lootTables: {t: [" + entries;
        assertEquals(64, CatalogReader.parse(start + "]}").lootTables().get("t").size());
        assertThrows(InvalidConfigurationException.class,
                () -> CatalogReader.parse(start + ", {id: extra, material: PAPER}]}"));
    }

    @ParameterizedTest
    @CsvSource(delimiter='|', value={
            "[] | lootTables",
            "{Bad: [{id: r, material: PAPER}]} | lootTables.Bad",
            "{t: []} | lootTables.t",
            "{t: [{material: PAPER}]} | t[0].id",
            "{t: [{id: r, material: PAPER}, {id: r, material: PAPER}]} | t[1].id",
            "{t: [{id: X, material: PAPER}]} | t[0].id",
            "{t: [{id: r, material: AIR}]} | t[0].material",
            "{t: [{id: r, material: PAPER, amount: 0}]} | t[0].amount",
            "{t: [{id: r, material: PAPER, amount: 65}]} | t[0].amount",
            "{t: [{id: r, material: PAPER, chance: .nan}]} | t[0].chance",
            "{t: [{id: r, material: PAPER, chance: 1.5}]} | t[0].chance",
            "{t: [{id: r, material: PAPER, pity: -1}]} | t[0].pity",
            "{t: [{id: r, material: PAPER, pity: 10001}]} | t[0].pity",
            "{t: [{id: r, material: PAPER, pity: 1.5}]} | t[0].pity",
            "{t: [{id: r, material: PAPER, rarity: 1}]} | t[0].rarity"
    })
    void malformedTable(String tables, String path) {
        var error = assertThrows(InvalidConfigurationException.class, () -> CatalogReader.parse(BASE + "lootTables: " + tables));
        assertTrue(error.getMessage().contains(path), error::getMessage);
    }

    @ParameterizedTest
    @CsvSource(delimiter='|', value={
            "[] | rewards",
            "{} | rewards.table",
            "{table: missing} | rewards.table",
            "{table: t, minShare: -1} | rewards.minShare",
            "{table: t, minShare: 1.1} | rewards.minShare",
            "{table: t, radius: 0} | rewards.radius",
            "{table: t, radius: 257} | rewards.radius",
            "{table: t, minshare: 1} | rewards.minshare"
    })
    void malformedReference(String rewards, String path) {
        var error = assertThrows(InvalidConfigurationException.class, () -> CatalogReader.parse(
                "mobs: {a: {entity: HUSK, rewards: " + rewards + "}}\nlootTables: {t: [{id: r, material: PAPER}]}"));
        assertTrue(error.getMessage().contains("a." + path), error::getMessage);
    }
}
