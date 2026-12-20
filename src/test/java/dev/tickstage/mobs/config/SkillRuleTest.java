package dev.tickstage.mobs.config;

import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.bukkit.configuration.InvalidConfigurationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class SkillRuleTest {
    private Phase phase(String fields) throws InvalidConfigurationException {
        return MobCatalog.parse("""
                mobs:
                  test:
                    entity: HUSK
                    sight: 9
                    phases:
                      - {id: start, %s}
                """.formatted(fields)).mobs().get("test").phases().getFirst();
    }

    @Test void singleSkillRequiresList() throws Exception {
        var expected = List.of(new SkillRule("icicle", 1, "enemy", 0, 9, 0, 0, 0, 1, "", 0));
        assertThrows(InvalidConfigurationException.class, () -> phase("skill: icicle"));
        assertEquals(expected, phase("skills: [{id: icicle}]").skills());
        assertEquals(List.of(new SkillRule("icicle", 4, "point", 0, 8, 0, 0, 0, 1, "", 0)),
                phase("skills: [{id: icicle, level: 4, range: 8, target: point}]").skills());
        assertTrue(phase("threshold: 1").skills().isEmpty());
    }

    @Test void forwardReferencePreservesOrderAndLimitsAreInclusive() throws Exception {
        var rules = phase("skills: [{id: finisher, level: 1000, target: self, minRange: 9, range: 9, "
                + "priority: 100, intervalTicks: 72000, minHealth: 0.5, maxHealth: 0.5, "
                + "after: opener, windowTicks: 72000}, {id: opener}]").skills();
        assertEquals(new SkillRule("finisher", 1000, "self", 9, 9, 100, 72000, 0.5, 0.5, "opener", 72000),
                rules.getFirst());
        assertEquals("opener", rules.getLast().id());
        assertThrows(UnsupportedOperationException.class, rules::clear);
    }

    @Test void boundedList() throws Exception {
        var rules = IntStream.range(0,16).mapToObj(i -> "{id: action" + i + "}").collect(Collectors.joining(", "));
        assertEquals(16, phase("skills: [" + rules + "]").skills().size());
        assertThrows(InvalidConfigurationException.class, () -> phase("skills: [" + rules + ", {id: extra}]"));
    }

    @ParameterizedTest
    @ValueSource(strings={"skill: a", "skillLevel: 1", "skillRange: 1", "target: enemy"})
    void rejectsMixedModes(String field) {
        var ex = assertThrows(InvalidConfigurationException.class, () -> phase(field + ", skills: [{id: a}]"));
        assertTrue(ex.getMessage().contains("phases[0]." + field.split(":")[0]));
    }

    @ParameterizedTest
    @CsvSource(delimiter='|', value={
            "[] | skills",
            "{} | skills",
            "[{}] | skills[0].id",
            "[{id: a}, {id: a}] | skills[1].id",
            "[{id: a, level: 0}] | skills[0].level",
            "[{id: a, target: unknown}] | skills[0].target",
            "[{id: a, minRange: -1}] | skills[0].minRange",
            "[{id: a, minRange: 3, range: 2}] | skills[0].minRange",
            "[{id: a, range: 10}] | skills[0].range",
            "[{id: a, priority: 1.5}] | skills[0].priority",
            "[{id: a, priority: 101}] | skills[0].priority",
            "[{id: a, intervalTicks: 72001}] | skills[0].intervalTicks",
            "[{id: a, minHealth: 0.7, maxHealth: 0.2}] | skills[0].maxHealth",
            "[{id: a, minHealth: .nan}] | skills[0].minHealth",
            "[{id: a, after: a}] | skills[0].windowTicks",
            "[{id: a, windowTicks: 1}] | skills[0].windowTicks",
            "[{id: a, after: c, windowTicks: 0}] | skills[0].windowTicks",
            "[{id: a, after: a, windowTicks: 10}] | skills[0].after",
            "[{id: a, after: b, windowTicks: 10}, {id: b, after: a, windowTicks: 20}] | skills[0].after",
            "[{id: a, after: b, windowTicks: 10}, {id: b, after: c, windowTicks: 20}] | skills[1].after",
            "[{id: a, typo: 1}] | skills[0].typo"
    })
    void rejectsInvalidRules(String rules, String field) {
        var ex = assertThrows(InvalidConfigurationException.class, () -> phase("skills: " + rules));
        assertTrue(ex.getMessage().contains("phases[0]." + field), ex::getMessage);
    }
}
