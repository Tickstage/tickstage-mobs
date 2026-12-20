package dev.tickstage.mobs.config;

import java.util.Map;
import org.bukkit.configuration.InvalidConfigurationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

class ModelConfigTest {
    private ModelSpec model(String options) throws InvalidConfigurationException {
        return MobCatalog.parse("mobs: {a: {entity: HUSK, model: " + options + "}}").mobs().get("a").model();
    }

    @Test void modelIsOptionalAndChildCanReplaceAllAnimations() throws Exception {
        var mobs = MobCatalog.parse("""
                mobs:
                  plain: {entity: HUSK}
                  guard:
                    extends: plain
                    model:
                      id: _guard.v2-blue
                      animations:
                        idle: Idle
                        walk: moving.fast
                        melee: Slash-1
                        cast: cast_A
                        hurt: hit
                        phaseChange: angry
                  copy: {extends: guard}
                  other: {extends: guard, model: {id: 2guard}}
                """).mobs();
        assertNull(mobs.get("plain").model());
        var guard = mobs.get("guard").model();
        assertEquals("_guard.v2-blue", guard.id());
        assertEquals(Map.of("idle", "Idle", "walk", "moving.fast", "melee", "Slash-1",
                "cast", "cast_A", "hurt", "hit", "phaseChange", "angry"), guard.animations());
        assertThrows(UnsupportedOperationException.class, guard.animations()::clear);
        assertEquals(guard, mobs.get("copy").model());
        assertEquals(new ModelSpec("2guard", Map.of()), mobs.get("other").model());
        assertEquals(new ModelSpec("123", Map.of()), model("{id: '123', animations: {}}"));
    }

    @Test void explicitProviderPreservesTheLegacyDefault() throws Exception {
        assertEquals("modelengine", model("{id: guard}").provider());
        assertEquals("tickstage", model("{id: guard, provider: tickstage}").provider());
        assertThrows(InvalidConfigurationException.class, () -> model("{id: guard, provider: missing}"));
        assertThrows(InvalidConfigurationException.class, () -> model("{id: guard, provider: tickstage, yawOffset: 15}"));
    }

    @Test void spellPreparationAndTrackingAreExplicit() throws Exception {
        var conf = model("{id: owl, provider: tickstage, headBone: mask, animations: {windup: slash, castWindup: charge}}");
        assertEquals("mask", conf.headBone());
        assertEquals("charge", conf.animations().get("castWindup"));
        assertEquals("slash", conf.animations().get("windup"));
        assertThrows(InvalidConfigurationException.class, () -> model("{id: owl, headBone: mask}"));
        assertNull(model("{id: owl}").headBone());
    }

    @Test void nativeYawIsDefaultAndOffsetsAllowBothEndpoints() throws Exception {
        assertEquals(0, model("{id: guard}").yawOffset());
        assertEquals(0, new ModelSpec("guard", Map.of()).yawOffset());
        for (double offset : new double[]{-180, -45.5, 0, 90, 180}) {
            assertEquals(offset, model("{id: guard, yawOffset: " + offset + "}").yawOffset());
        }
        assertThrows(IllegalArgumentException.class, () -> new ModelSpec("guard", Map.of(), Double.NaN));
    }

    @Test void maximumLengthsAreInclusive() throws Exception {
        String id = "a".repeat(96);
        String name = "B".repeat(96);
        assertEquals(new ModelSpec(id, Map.of("hurt", name)), model("{id: "+id+", animations: {hurt: "+name+"}}"));
        assertThrows(InvalidConfigurationException.class, () -> model("{id: " + id + "x}"));
        assertThrows(InvalidConfigurationException.class, () -> model("{id: a, animations: {hurt: " + name + "x}}"));
    }

    @ParameterizedTest
    @CsvSource(delimiter='|', value={
            "[] | model",
            "{} | model.id",
            "{id: 123} | model.id",
            "{id: Upper} | model.id",
            "{id: .guard} | model.id",
            "{id: -guard} | model.id",
            "{id: mod:guard} | model.id",
            "{id: guard, extra: true} | model.extra",
            "{id: guard, yawOffset: -180.1} | model.yawOffset",
            "{id: guard, yawOffset: 180.1} | model.yawOffset",
            "{id: guard, yawOffset: .nan} | model.yawOffset",
            "{id: guard, yawOffset: true} | model.yawOffset",
            "{id: guard, animations: []} | model.animations",
            "{id: guard, animations: {death: fall}} | model.animations.death",
            "{id: guard, animations: {phasechange: new}} | model.animations.phasechange",
            "{id: guard, animations: {cast: 1}} | model.animations.cast",
            "{id: guard, animations: {idle: false}} | model.animations.idle",
            "{id: guard, animations: {walk: move fast}} | model.animations.walk",
            "{id: guard, animations: {melee: 'a:b'}} | model.animations.melee"
    })
    void invalidModelReportsPath(String input, String path) {
        var error = assertThrows(InvalidConfigurationException.class, () -> model(input));
        assertTrue(error.getMessage().contains("a." + path), error::getMessage);
    }
}
