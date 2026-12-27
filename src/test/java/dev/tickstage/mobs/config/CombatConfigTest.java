package dev.tickstage.mobs.config;

import dev.tickstage.mobs.ai.Weights;
import java.util.List;
import java.util.Map;
import org.bukkit.configuration.InvalidConfigurationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.junit.jupiter.api.Assertions.*;

class CombatConfigTest {
    @Test void phaseTimelines() throws Exception {
        var phase=MobCatalog.parse("mobs: {smith: {entity: HUSK, phases: [{id: one, timeline: battle, victoryTimeline: victory}]}}")
                .mobs().get("smith").phases().getFirst();
        assertEquals("battle",phase.timeline());
        assertEquals("victory",phase.victoryTimeline());
    }

    @Test void defaultAndScaleValidation() throws Exception {
        var template = MobCatalog.parse("mobs: {test: {entity: ZOMBIE}}").mobs().get("test");
        assertEquals(new CombatSpec(0, 0, false, false), template.combat());
        assertEquals(1, template.phases().getFirst().scale());
        assertEquals(1, new Phase("open", 1, Weights.DEFAULT).scale());
        assertThrows(IllegalArgumentException.class, () -> new CombatSpec(201, 0, false, false));
        assertThrows(IllegalArgumentException.class, () ->
                new Phase("open", 1, 1, Weights.DEFAULT, List.of(), Double.NaN, null, ""));
    }

    @Test void combatTimingAndBothModelActionsSupportInheritance() throws Exception {
        var mobs = MobCatalog.parse("""
                mobs:
                  a:
                    entity: HUSK
                    combat: {windupTicks: 200, recoveryTicks: 200, spawnEffect: true, deathEffect: true}
                    model: {id: guard, animations: {spawn: Rise, windup: Wind-Up}}
                  b: {extends: a}
                  c: {extends: a, combat: {windupTicks: 3}}
                """).mobs();
        assertEquals(new CombatSpec(200, 200, true, true), mobs.get("a").combat());
        assertEquals(mobs.get("a").combat(), mobs.get("b").combat());
        assertEquals(Map.of("spawn", "Rise", "windup", "Wind-Up"), mobs.get("b").model().animations());
        assertEquals(new CombatSpec(3, 0, false, false), mobs.get("c").combat());
    }

    @Test void phaseScaleSupportsAllSkillDeclarationFormats() throws Exception {
        var phases = MobCatalog.parse("""
                mobs:
                  a:
                    entity: HUSK
                    phases:
                      - {id: start, scale: 0.25}
                      - {id: first, threshold: 0.8, skills: [{id: opener}], scale: 1.5}
                      - {id: combo, threshold: 0.5, skills: [{id: finish}], scale: 4}
                      - {id: final, threshold: 0.2}
                """).mobs().get("a").phases();
        assertEquals(List.of(0.25, 1.5, 4.0, 1.0), phases.stream().map(Phase::scale).toList());
        assertEquals("opener", phases.get(1).skills().getFirst().id());
        assertEquals("finish", phases.get(2).skills().getFirst().id());
    }

    @ParameterizedTest
    @CsvSource(delimiter='|', value={
            "combat: true | combat",
            "combat: {windupTicks: -1} | combat.windupTicks",
            "combat: {windupTicks: 201} | combat.windupTicks",
            "combat: {windupTicks: 0.1} | combat.windupTicks",
            "combat: {recoveryTicks: -1} | combat.recoveryTicks",
            "combat: {recoveryTicks: 201} | combat.recoveryTicks",
            "combat: {recoveryTicks: 0.1} | combat.recoveryTicks",
            "combat: {spawnEffect: 1} | combat.spawnEffect",
            "combat: {deathEffect: falsey} | combat.deathEffect",
            "combat: {spawn: true} | combat.spawn",
            "phases: [{id: a, scale: 0.249}] | phases[0].scale",
            "phases: [{id: a, scale: 4.01}] | phases[0].scale",
            "phases: [{id: a, scale: .nan}] | phases[0].scale",
            "model: {id: test, animations: {spawn: 1}} | model.animations.spawn",
            "model: {id: test, animations: {windup: bad name}} | model.animations.windup"
    })
    void reportsInvalidField(String options, String field) {
        var ex = assertThrows(InvalidConfigurationException.class,
                () -> MobCatalog.parse("mobs: {a: {entity: HUSK, " + options + "}}"));
        assertTrue(ex.getMessage().contains("a." + field), ex::getMessage);
    }
}
