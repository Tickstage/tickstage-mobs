package dev.tickstage.mobs.config;

import java.util.Collections;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.bukkit.configuration.InvalidConfigurationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

class AwarenessTest {
    private Awareness read(String section) throws InvalidConfigurationException {
        return MobCatalog.parse("mobs: {a: {entity: HUSK, faction: red, sight: 5, leash: 5, awareness: "
                + section + "}}").mobs().get("a").awareness();
    }

    @Test void omittedSettingsPreserveOriginalPlayerTargeting() throws Exception {
        var original = MobCatalog.parse("mobs: {a: {entity: HUSK}}").mobs().get("a");
        assertEquals(Awareness.DEFAULT, original.awareness());
        assertEquals(new Awareness(true, List.of(), 360, 0, List.of(), 20), read("{}"));
        assertFalse(read("{players: false}").players());
    }

    @Test void patrolAndEnemyListsAreOrderedAndImmutable() throws Exception {
        var mobs = MobCatalog.parse("""
                mobs:
                  scout:
                    entity: HUSK
                    faction: red
                    awareness:
                      players: false
                      enemies: [blue, "ruins:orange"]
                      fov: 120
                      hearing: 3
                      patrol:
                        - {x: 5, z: 0}
                        - {x: 0, z: 0}
                      pauseTicks: 20
                  copy: {extends: scout}
                  neutral: {extends: scout, awareness: {players: false}}
                """).mobs();
        var scout = mobs.get("scout").awareness();
        assertEquals(new Awareness(false, List.of("blue", "ruins:orange"), 120, 3,
                List.of(new Waypoint(5, 0), new Waypoint(0, 0)), 20), scout);
        assertEquals(scout, mobs.get("copy").awareness());
        assertTrue(mobs.get("neutral").awareness().enemies().isEmpty());
        assertThrows(UnsupportedOperationException.class, scout.enemies()::clear);
        assertThrows(UnsupportedOperationException.class, scout.patrol()::clear);
    }

    @Test void inclusiveBoundariesAndListSizes() throws Exception {
        var min = read("{fov: 1, hearing: 5, pauseTicks: 0, patrol: [{x: 3, z: -4}]}");
        assertEquals(new Awareness(true, List.of(), 1, 5, List.of(new Waypoint(3, -4)), 0), min);
        var max = MobCatalog.parse("""
                mobs:
                  a:
                    entity: HUSK
                    leash: 128
                    awareness: {patrol: [{x: -128, z: 0}, {x: 0, z: 128}], pauseTicks: 1200}
                """).mobs().get("a").awareness();
        assertEquals(1200, max.pauseTicks());
        assertEquals(List.of(new Waypoint(-128, 0), new Waypoint(0, 128)), max.patrol());
        var ids = IntStream.range(0, 16).mapToObj(i -> "team" + i).collect(Collectors.joining(", "));
        String points = String.join(", ", Collections.nCopies(16, "{x: 0, z: 0}"));
        var full = read("{enemies: [" + ids + "], patrol: [" + points + "]}");
        assertEquals(16, full.enemies().size());
        assertEquals(16, full.patrol().size());
        assertThrows(InvalidConfigurationException.class, () -> read("{enemies: [" + ids + ", extra]}"));
        assertThrows(InvalidConfigurationException.class, () -> read("{patrol: [" + points + ", {x: 1, z: 2}]}"));
    }

    @Test void inheritedSettingsAreCheckedAgainstChildValues() {
        String base = "mobs:\n  a: {entity: HUSK, awareness: {hearing: 8, enemies: [blue], patrol: [{x: 26, z: 0}]}}\n";
        for (var field : List.of("faction: blue", "sight: 6", "leash: 20")) {
            var ex = assertThrows(InvalidConfigurationException.class,
                    () -> MobCatalog.parse(base + "  child: {extends: a, " + field + "}"));
            assertTrue(ex.getMessage().contains("child.awareness"), ex::getMessage);
        }
    }

    @ParameterizedTest
    @CsvSource(delimiter='|', value={
            "[] | awareness",
            "{players: 1} | awareness.players",
            "{enemies: blue} | awareness.enemies",
            "{enemies: []} | awareness.enemies",
            "{enemies: [red]} | awareness.enemies[0]",
            "{enemies: [Blue]} | awareness.enemies[0]",
            "{enemies: [blue, blue]} | awareness.enemies[1]",
            "{enemies: [true]} | awareness.enemies[0]",
            "{fov: 0} | awareness.fov",
            "{fov: 361} | awareness.fov",
            "{fov: .nan} | awareness.fov",
            "{hearing: -1} | awareness.hearing",
            "{hearing: 5.01} | awareness.hearing",
            "{patrol: []} | awareness.patrol",
            "{patrol: [{x: 1}]} | awareness.patrol[0].z",
            "{patrol: [{x: 0, y: 2, z: 0}]} | awareness.patrol[0].y",
            "{patrol: [{x: 3.1, z: 4}]} | awareness.patrol[0]",
            "{patrol: [{x: 128.01, z: 0}]} | awareness.patrol[0].x",
            "{patrol: [{x: 0, z: -128.01}]} | awareness.patrol[0].z",
            "{pauseTicks: -1} | awareness.pauseTicks",
            "{pauseTicks: 0.5} | awareness.pauseTicks",
            "{pauseTicks: 1201} | awareness.pauseTicks",
            "{extra: true} | awareness.extra"
    })
    void rejectsInvalidSettingsWithPath(String input, String field) {
        var error = assertThrows(InvalidConfigurationException.class, () -> read(input));
        assertTrue(error.getMessage().contains("a." + field), error::getMessage);
    }
}
