package dev.tickstage.mobs.config;

import dev.tickstage.mobs.ai.BehaviorTree;
import java.util.List;

/** Conditions are evaluated before applying the ordered variable writes. */
public record EventRule(String event, List<BehaviorTree.Condition> conditions, List<EventRule.Write> actions,
                        int cooldownTicks) {
    public EventRule {
        conditions = List.copyOf(conditions);
        actions = List.copyOf(actions);
    }

    public record Write(String op, String key, double value) {}
}
