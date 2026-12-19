package dev.tickstage.mobs;

import dev.tickstage.mobs.ai.BehaviorTree;
import dev.tickstage.mobs.ai.Brain;

import java.util.LinkedHashSet;
import java.util.Set;

/** Coalesce inputs arriving between decisions. Never replay an old event on a later target. */
final class Reaction {
    private final BehaviorTree tree;
    private final Set<String> pending = new LinkedHashSet<>();
    private String reason = "default";
    private String lastMatch = "-";
    private long matches;

    Reaction(BehaviorTree tree) { this.tree = tree; }

    void signal(String event) {
        if (tree != null) pending.add(event);
    }

    void reset() {
        pending.clear();
        reason = "default";
        lastMatch = "-";
        matches = 0;
    }

    Brain.Decision apply(Brain.Decision original, double health, double distance, long elapsed, Memory memory) {
        reason = "default";
        if (tree == null) return original;
        var result = BehaviorTree.apply(tree, original, field -> switch (field) {
            case "health" -> health;
            case "distance" -> distance;
            case "combatTicks" -> elapsed;
            default -> memory.read(field);
        }, pending);
        if (result != original) {
            reason = "tree";
            lastMatch = elapsed + "/" + result.action() + "/" + pending;
            matches++;
        }
        pending.clear();
        return result;
    }

    void skip() {
        reason = "inactive";
        pending.clear();
    }

    String trace() {
        return " source=" + reason + " treeMatches=" + matches + " lastTree=" + lastMatch;
    }
}
