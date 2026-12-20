package dev.tickstage.mobs.config;

import dev.tickstage.mobs.ai.Weights;
import org.bukkit.configuration.InvalidConfigurationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class AiPresetTest {
    private MobTemplate template(String options) throws InvalidConfigurationException {
        return MobCatalog.parse("mobs: {a: {entity: HUSK, " + options + "}}").mobs().get("a");
    }

    @Test void omittedPresetsKeepOriginalDefaults() throws Exception {
        var mob = template("name: old");
        assertEquals(0, mob.keepDistance());
        assertEquals(20, mob.attackTicks());
        assertEquals(60, mob.loseSightTicks());
        assertEquals(.05, mob.threatDecay());
        assertEquals(1.25, mob.switchRatio());
        assertEquals(Weights.DEFAULT, mob.phases().getFirst().weights());
    }

    @Test void presetDefaultsDoNotAddOrReplaceSkills() throws Exception {
        var melee = template("ai: melee");
        assertEquals(16, melee.attackTicks());
        assertEquals(new Weights(1.4, 1, 1.2, 1, 1), melee.phases().getFirst().weights());
        var ranged = template("ai: ranged, phases: [{id: open, skills: [{id: fire}]}]");
        assertEquals(6, ranged.keepDistance());
        assertEquals(new Weights(1, 1.2, 1, 1.5, 1), ranged.phases().getFirst().weights());
        assertEquals("fire", ranged.phases().getFirst().skills().getFirst().id());
        var caster = template("ai: caster");
        assertEquals(4, caster.keepDistance());
        assertEquals(80, caster.loseSightTicks());
        assertEquals(new Weights(1, 1.6, 1, 1.2, 1), caster.phases().getFirst().weights());
        assertTrue(caster.phases().getFirst().skills().isEmpty());
        var guard = template("ai: guard");
        assertEquals(100, guard.loseSightTicks());
        assertEquals(.02, guard.threatDecay());
        assertEquals(1.6, guard.switchRatio());
        assertEquals(new Weights(1.2, 1, 1, 1, 1), guard.phases().getFirst().weights());
    }

    @Test void inheritedExplicitFieldsAndPhaseWeightsOverridePreset() throws Exception {
        var mobs = MobCatalog.parse("""
                mobs:
                  base:
                    entity: HUSK
                    ai: melee
                    attackTicks: 35
                    weights: {melee: 0.1}
                  spell:
                    extends: base
                    ai: caster
                    keepDistance: 0
                    phases:
                      - {id: opening}
                      - {id: next, threshold: 0.7, weights: {cast: 0, retreat: 0.5}}
                  identical: {extends: spell}
                  newweights: {extends: spell, weights: {cast: 1.8}}
                """).mobs();
        var spell = mobs.get("spell");
        assertEquals(35, spell.attackTicks());
        assertEquals(0, spell.keepDistance());
        assertEquals(new Weights(.1, 1.6, 1, 1.2, 1), spell.phases().getFirst().weights());
        assertEquals(new Weights(.1, 0, 1, .5, 1), spell.phases().getLast().weights());
        assertEquals(spell.phases(), mobs.get("identical").phases());
        assertEquals(new Weights(1, 1.8, 1, 1.2, 1), mobs.get("newweights").phases().getFirst().weights());
    }

    @Test void inheritedPresetCanBeChangedWithoutLeakingImplicitFields() throws Exception {
        var mobs = MobCatalog.parse("""
                mobs:
                  basic: {entity: ZOMBIE, ai: ranged}
                  tank: {extends: basic, ai: guard, switchRatio: 2, threatDecay: 0, loseSightTicks: 7}
                  archer: {extends: basic, sight: 3, movement: {strafeRadius: 3}}
                """).mobs();
        var tank = mobs.get("tank");
        assertEquals(0, tank.keepDistance());
        assertEquals(2, tank.switchRatio());
        assertEquals(0, tank.threatDecay());
        assertEquals(7, tank.loseSightTicks());
        assertEquals(3, mobs.get("archer").keepDistance());
        assertEquals(3, template("ai: caster, sight: 3").keepDistance());
    }

    @Test void explicitDistanceStillObeysSightAndStrafeConstraints() throws Exception {
        assertThrows(InvalidConfigurationException.class, () -> template("ai: ranged, sight: 4, keepDistance: 5"));
        assertThrows(InvalidConfigurationException.class, () -> template("ai: ranged, movement: {strafeRadius: 5}"));
        assertEquals(2, template("ai: ranged, keepDistance: 2, movement: {strafeRadius: 5}").keepDistance());
    }

    @ParameterizedTest
    @ValueSource(strings={"unknown", "Melee", "true", "[]", "{}", "1", "' '"})
    void invalidPresetReportsPath(String value) {
        var ex = assertThrows(InvalidConfigurationException.class, () -> template("ai: " + value));
        assertTrue(ex.getMessage().contains("mobs.a.ai"), ex::getMessage);
    }
}
