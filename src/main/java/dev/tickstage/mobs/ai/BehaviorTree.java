package dev.tickstage.mobs.ai;

import java.util.List;
import java.util.Set;
import java.util.function.ToDoubleFunction;
import java.util.function.Function;

/** Immutable, reactive behavior tree. Each decision starts at the root. */
public sealed interface BehaviorTree {
    record Selector(List<BehaviorTree> children) implements BehaviorTree {
        public Selector { children = List.copyOf(children); }
    }
    record Sequence(List<BehaviorTree> children) implements BehaviorTree {
        public Sequence { children = List.copyOf(children); }
    }
    record Condition(String field, String op, double value) implements BehaviorTree {}
    record Event(String name) implements BehaviorTree {}
    record Action(String name) implements BehaviorTree {}
    record Routine(List<Track> parallel, boolean interruptOnDamage) implements BehaviorTree {
        public Routine {
            parallel = List.copyOf(parallel);
            if (parallel.isEmpty()) throw new IllegalArgumentException("Expected at least one track");
        }
    }
    record Track(int repeat, List<Step> steps) {
        public Track {
            steps = List.copyOf(steps);
            if (repeat < 1 || steps.isEmpty()) throw new IllegalArgumentException("Expected positive repeat and steps");
        }
    }
    record Step(int delayTicks, String action) {
        public Step {
            if (delayTicks < 0 || action == null) throw new IllegalArgumentException("Invalid routine step");
        }
    }

    /**
     * Apply only to visible combat choices. Returning the same instance signals fallback.
     * A successful explicit wait is distinct from a scored wait, which may permit strafing.
     */
    static Brain.Decision apply(BehaviorTree tree, Brain.Decision original,
                                ToDoubleFunction<String> facts, Set<String> events) {
        return apply(tree, original, facts, events, routine -> null);
    }

    static boolean eligible(Brain.Decision original) {
        return original.target() != null && original.action() != Brain.Action.RETURN_HOME
                && !(original.trace().size() == 1 && "lost_sight".equals(original.trace().getFirst().reason()));
    }

    static Brain.Decision apply(BehaviorTree tree, Brain.Decision original,
                                ToDoubleFunction<String> facts, Set<String> events,
                                Function<Routine, Brain.Action> start) {
        if (tree == null || !eligible(original)) return original;
        Brain.Action chosen = choose(tree, original.trace(), facts, events, start);
        return chosen == null ? original : new Brain.Decision(chosen, original.target(), original.trace());
    }

    private static Brain.Action choose(BehaviorTree node, List<Brain.Score> scores,
                                       ToDoubleFunction<String> facts, Set<String> events,
                                       Function<Routine, Brain.Action> start) {
        if (node instanceof Selector selector) {
            for (BehaviorTree child : selector.children()) {
                var action = choose(child, scores, facts, events, start);
                if (action != null) return action;
            }
        } else if (node instanceof Sequence sequence) {
            var children = sequence.children();
            if (children.isEmpty()) return null;
            for (int i = 0; i < children.size() - 1; i++) {
                var guard = children.get(i);
                boolean passed = switch (guard) {
                    case Condition c -> compare(facts.applyAsDouble(c.field()), c.op(), c.value());
                    case Event e -> events.contains(e.name());
                    default -> false;
                };
                if (!passed) return null;
            }
            return choose(children.getLast(), scores, facts, events, start);
        } else if (node instanceof Action action) {
            return allowed(action.name(), scores);
        } else if (node instanceof Routine routine) {
            return start.apply(routine);
        }
        return null;
    }

    /** Both reactive leaves and timed steps must honor this decision's hard gates. */
    static Brain.Action allowed(String name, List<Brain.Score> scores) {
        Brain.Action requested = switch (name) {
            case "melee" -> Brain.Action.MELEE;
            case "cast" -> Brain.Action.CAST;
            case "approach" -> Brain.Action.APPROACH;
            case "retreat" -> Brain.Action.RETREAT;
            case "wait" -> Brain.Action.WAIT;
            default -> null;
        };
        if (requested == Brain.Action.WAIT) return requested;
        for (var score : scores) {
            if (score.action() == requested && score.value() > 0) return requested;
        }
        return null;
    }

    static boolean compare(double actual, String op, double value) {
        if (!Double.isFinite(actual) || !Double.isFinite(value)) return false;
        return switch (op) {
            case "lt" -> actual < value;
            case "le" -> actual <= value;
            case "eq" -> actual == value;
            case "ne" -> actual != value;
            case "ge" -> actual >= value;
            case "gt" -> actual > value;
            default -> false;
        };
    }
}
