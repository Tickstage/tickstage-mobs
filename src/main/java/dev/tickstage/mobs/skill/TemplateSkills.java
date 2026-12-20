package dev.tickstage.mobs.skill;

import dev.tickstage.mobs.config.EventRule;
import dev.tickstage.mobs.config.Phase;
import java.lang.ref.WeakReference;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public final class TemplateSkills {
    private final List<Phase> phases;
    private final List<EventRule.Trigger> triggers;
    private final Map<String, Long> versions = new LinkedHashMap<>();
    private WeakReference<Object> service = new WeakReference<>(null);
    private Object snapshot;
    private long checked = -1;
    private String phaseProblem, triggerProblem;

    public TemplateSkills(List<Phase> phases, List<EventRule> rules) {
        this.phases = phases;
        triggers = rules.stream().map(EventRule::trigger).filter(Objects::nonNull).distinct().toList();
        for (var phase : phases) for (var rule : phase.skills()) versions.put(rule.id(), 0L);
        for (var trigger : triggers) versions.put(trigger.skill(), 0L);
    }

    public boolean empty() { return versions.isEmpty(); }
    public String problem() { return phaseProblem != null ? phaseProblem : triggerProblem; }
    public String phaseProblem() { return phaseProblem; }
    public boolean triggersReady() { return triggerProblem == null; }
    public Object service() { return service.get(); }
    public Object snapshot() { return snapshot; }
    public long revision(String skill) { return versions.getOrDefault(skill, 0L); }

    public boolean refresh(SkillBridge skills, long tick) {
        if (empty() || checked == tick) return false;
        Object current = skills.eventService();
        boolean changed = checked < 0 || current != service.get();
        checked = tick;
        if (changed) service = new WeakReference<>(current);
        for (var entry : versions.entrySet()) {
            long revision = current == null ? 0 : skills.revision(entry.getKey());
            if (revision == entry.getValue()) continue;
            entry.setValue(revision);
            changed = true;
        }
        if (!changed && (problem() == null || tick % 100 != 0)) return false;
        snapshot = new Object();
        String previous = problem();
        phaseProblem = validatePhases(skills);
        triggerProblem = validateTriggers(skills);
        return !Objects.equals(previous, problem());
    }

    private String validatePhases(SkillBridge skills) {
        for (var phase : phases) for (var rule : phase.skills()) {
            if (service.get() == null) return "missing Skill revision service for " + rule.id();
            if (revision(rule.id()) <= 0) return rule.id() + " (missing skill or revision)";
            String issue = skills.problem(rule);
            if (issue != null) return phase.id() + "/" + rule.id() + " (" + issue + ")";
        }
        return null;
    }

    private String validateTriggers(SkillBridge skills) {
        for (var trigger : triggers) {
            if (revision(trigger.skill()) <= 0) return trigger.skill() + " (missing skill or revision)";
            String issue = skills.triggerProblem(trigger);
            if (issue != null) return trigger.skill() + " (" + issue + ")";
        }
        return null;
    }
}
