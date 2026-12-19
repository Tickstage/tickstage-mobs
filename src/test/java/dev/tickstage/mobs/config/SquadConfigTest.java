package dev.tickstage.mobs.config;

import org.bukkit.configuration.InvalidConfigurationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

class SquadConfigTest {
    @Test void optionalAndInheritedSquadsAllowNeutralFactions() throws Exception {
        var mobs = CatalogReader.parse("""
                mobs:
                  base: {entity: HUSK}
                  captain: {extends: base, squad: {id: "demo:team.v1", role: leader, radius: 1, ttlTicks: 5}}
                  same: {extends: captain}
                  member: {extends: captain, squad: {id: "demo:team.v1"}}
                  scout: {extends: base, squad: {id: scout, role: flank, radius: 128, ttlTicks: 200}}
                  defender: {extends: base, squad: {id: scout, role: guard, radius: 5.25}}
                """).mobs();
        assertNull(mobs.get("base").squad());
        assertEquals("neutral", mobs.get("captain").faction());
        assertEquals(new Squad("demo:team.v1", "leader", 1, 5), mobs.get("captain").squad());
        assertEquals(mobs.get("captain").squad(), mobs.get("same").squad());
        assertEquals(new Squad("demo:team.v1", "assault", 24, 30), mobs.get("member").squad());
        assertEquals(new Squad("scout", "flank", 128, 200), mobs.get("scout").squad());
        assertEquals(new Squad("scout", "guard", 5.25, 30), mobs.get("defender").squad());
    }

    @ParameterizedTest
    @CsvSource(delimiter='|', value={
            "[] | squad",
            "false | squad",
            "{} | squad.id",
            "{id: Upper} | squad.id",
            "{id: faction:group:extra} | squad.id",
            "{id: group, role: defender} | squad.role",
            "{id: group, role: 1} | squad.role",
            "{id: group, radius: .nan} | squad.radius",
            "{id: group, radius: 0.99} | squad.radius",
            "{id: group, radius: 129} | squad.radius",
            "{id: group, ttlTicks: 4} | squad.ttlTicks",
            "{id: group, ttlTicks: 10.5} | squad.ttlTicks",
            "{id: group, ttlTicks: 201} | squad.ttlTicks",
            "{id: group, ttl: 16} | squad.ttl"
    })
    void invalidSettings(String squad, String path) {
        var error = assertThrows(InvalidConfigurationException.class,
                () -> CatalogReader.parse("mobs: {a: {entity: HUSK, squad: " + squad + "}}"));
        assertTrue(error.getMessage().contains("a." + path), error::getMessage);
    }
}
