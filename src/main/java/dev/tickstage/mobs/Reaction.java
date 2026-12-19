package dev.tickstage.mobs;

import dev.tickstage.mobs.ai.BehaviorTree;
import dev.tickstage.mobs.ai.Brain;
import dev.tickstage.mobs.ai.RoutineRunner;

import java.util.LinkedHashSet;
import java.util.Set;

/** Coalesce inputs arriving between decisions. Never replay an old event on a later target. */
final class Reaction {
    private final BehaviorTree tree;
    private final EventRules rules;
    private final RoutineRunner runner = new RoutineRunner();
    private final Set<String> pending = new LinkedHashSet<>();
    private String reason = "default";
    private String lastMatch = "-";
    private long matches;

    Reaction(BehaviorTree tree) { this(tree, null); }

    Reaction(BehaviorTree tree, EventRules rules) {
        this.tree = tree;
        this.rules = rules;
    }

    void signal(String event) {
        if (event.equals("phaseChange") || event.equals("targetChange")) runner.reset();
        if (tree != null || rules != null) pending.add(event);
    }

    void reset() {
        runner.reset();
        pending.clear();
        reason = "default";
        lastMatch = "-";
        matches = 0;
        if (rules != null) rules.reset();
    }

    Brain.Decision apply(Brain.Decision original, double health, double distance, long elapsed, Memory memory) {
        return apply(original, health, distance, elapsed, memory, elapsed, true);
    }

    Brain.Decision apply(Brain.Decision original, double health, double distance, long elapsed, Memory memory,
                         long tick, boolean allowTree) {
        reason = "default";
        if (rules != null) {
            pending.add("pulse");
            rules.apply(tick, pending, health, distance, elapsed, memory);
            pending.remove("pulse");
        }
        if (tree == null || !allowTree) {
            runner.interruptIfDamaged(pending, tick);
            pending.clear();
            return original;
        }
        var result = runner.apply(tree, original, field -> switch (field) {
            case "health" -> health;
            case "distance" -> distance;
            case "combatTicks" -> elapsed;
            default -> memory.read(field);
        }, pending, tick);
        if (result != original) {
            reason = "tree";
            lastMatch = elapsed + "/" + result.action() + "/" + pending;
            matches++;
        }
        pending.clear();
        return result;
    }

    void skip() {
        runner.reset();
        reason = "inactive";
        pending.clear();
    }

    String routine() { return runner.summary(); }

    String trace() {
        return " source=" + reason + " treeMatches=" + matches + " lastTree=" + lastMatch + runner.trace() + (rules == null ? "" : rules.trace());
    }
}
