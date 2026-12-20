package dev.tickstage.mobs.config;

import dev.tickstage.mobs.ai.BehaviorTree;
import java.util.List;

public record EventRule(String event, List<BehaviorTree.Condition> conditions, List<EventRule.Write> actions,
                        int cooldownTicks, Trigger trigger) {
    public EventRule(String event, List<BehaviorTree.Condition> conditions, List<Write> actions, int cooldownTicks) {
        this(event, conditions, actions, cooldownTicks, null);
    }

    public record Selection(String sort, int rank, double minRange, double range, List<BehaviorTree.Condition> filters) {
        public Selection { filters = List.copyOf(filters); }
    }

    public record Trigger(String skill, int level, String target, double x, double z, Selection selection) {
        public Trigger(String skill, int level, String target, double x, double z) {
            this(skill, level, target, x, z, null);
        }

        public boolean directed() { return !target.equals("home") && !target.equals("self"); }
    }
    public EventRule {
        conditions = List.copyOf(conditions);
        actions = List.copyOf(actions);
    }

    public record Write(String op, String key, double value) {}
}
