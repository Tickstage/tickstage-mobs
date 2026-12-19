package dev.tickstage.mobs.ai;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * One mutable decision engine per mob, confined to its host thread. The host supplies a
 * monotonic tick clock and authoritative observations. Decisions request actions only:
 * the host must recheck eligibility before executing, then report readiness next step.
 */
public final class Brain {
    public enum State { IDLE, COMBAT, RETURNING, DEAD, REMOVED }
    public enum Action { WAIT, APPROACH, RETREAT, MELEE, CAST, RETURN_HOME }

    /** Include occluded targets, but omit invalid, disconnected and friendly actors. */
    public record Seen(UUID id, double distance, boolean visible) {
        public Seen {
            Objects.requireNonNull(id, "id");
            nonNegative(distance, "distance");
        }
    }

    /** Distances in blocks. Decay is the fraction lost per 20 ticks; 1.25 means a 25% switch margin. */
    public record Policy(double aggroRadius, double leashRadius, int loseSightTicks,
                         double meleeReach, double keepDistance, double castRange,
                         boolean meleeReady, boolean castReady, double threatDecay, double switchRatio) {
        public Policy {
            nonNegative(aggroRadius, "aggroRadius");
            nonNegative(leashRadius, "leashRadius");
            nonNegative(meleeReach, "meleeReach");
            nonNegative(keepDistance, "keepDistance");
            nonNegative(castRange, "castRange");
            checkDecay(threatDecay);
            if (loseSightTicks < 0 || !Double.isFinite(switchRatio) || switchRatio < 1)
                throw new IllegalArgumentException("loseSightTicks must be >= 0 and switchRatio >= 1");
        }

        public Policy(double aggroRadius, double leashRadius, int loseSightTicks,
                      double meleeReach, double keepDistance, double castRange,
                      boolean meleeReady, boolean castReady) {
            this(aggroRadius, leashRadius, loseSightTicks, meleeReach, keepDistance, castRange,
                    meleeReady, castReady, 0.05, 1.25);
        }
    }

    /** Blocked actions score zero. The first highest score wins. */
    public record Score(Action action, double value, String reason) {}
    public record Decision(Action action, UUID target, List<Score> trace) {
        public Decision {
            trace = List.copyOf(trace);
        }
    }

    private static final double HOME_TOLERANCE = 1.5;
    private final Map<UUID, Double> threat = new HashMap<>();
    private State state = State.IDLE;
    private UUID target;
    private boolean directed;
    private long lastVisible;
    private long clock;
    private double decay;

    public Brain() { this(0.05); }

    public Brain(double threatDecay) {
        checkDecay(threatDecay);
        decay = threatDecay;
    }

    public State state() { return state; }
    public UUID target() { return target; }
    public Map<UUID, Double> threat() { return Map.copyOf(threat); }

    /** Report actual damage, once per hit. Attackers still need a valid observation to be selected. */
    public void damage(long tick, UUID attacker, double actualDamage) {
        Objects.requireNonNull(attacker, "attacker");
        nonNegative(actualDamage, "actualDamage");
        if (terminal() || state == State.RETURNING || actualDamage == 0) return;
        advance(tick);
        threat.merge(attacker, actualDamage, (a, b) -> Math.min(Double.MAX_VALUE, a + b));
    }

    public Decision step(long tick, double homeDistance, List<Seen> observations, Policy policy) {
        return step(tick, homeDistance, observations, policy, Weights.DEFAULT);
    }

    public Decision step(long tick, double homeDistance, List<Seen> observations, Policy policy, Weights weights) {
        return step(tick, homeDistance, observations, policy, weights, ignored -> policy.castReady());
    }

    /** Evaluate the pool once, for the winner of threat selection, never a stale target. */
    public Decision step(long tick, double homeDistance, List<Seen> observations, Policy policy,
                         Weights weights, Predicate<Seen> canCast) {
        return step(tick, homeDistance, observations, policy, weights, canCast, null, false);
    }

    public Decision step(long tick, double homeDistance, List<Seen> observations, Policy policy,
                         Weights weights, Predicate<Seen> canCast, UUID focus, boolean guard) {
        if (terminal()) return fixed(Action.WAIT, "terminal");
        Objects.requireNonNull(weights, "weights");
        nonNegative(homeDistance, "homeDistance");
        Objects.requireNonNull(observations, "observations");
        Objects.requireNonNull(policy, "policy");
        advance(tick);
        decay = policy.threatDecay();
        if (state == State.RETURNING || homeDistance > policy.leashRadius()) return goHome(homeDistance);

        Seen current = null;
        Seen best = null;
        Seen order = null;
        for (Seen seen : observations) {
            if (seen.distance() > policy.leashRadius()) continue;
            boolean tracked = seen.id().equals(target);
            if (tracked) current = seen;
            if (!seen.visible()) continue;
            if (!tracked && seen.distance() > policy.aggroRadius() && !threat.containsKey(seen.id())) continue;
            if (seen.id().equals(focus) && seen.distance() <= policy.aggroRadius()) order = seen;
            if (best == null || preferred(seen, best)) best = seen;
        }
        if (!directed && current != null && current.visible() && best != null &&
                threatOf(best) <= threatOf(current) * policy.switchRatio()) {
            best = current;
        }
        // Orders cannot create threat. Once a directive ends, ordinary selection starts fresh.
        directed = order != null && (!guard || threatOf(best) == 0);
        if (directed) best = order;
        if (best == null) {
            if (current != null && tick - lastVisible < policy.loseSightTicks()) {
                return fixed(Action.WAIT, "lost_sight");
            }
            if (state == State.COMBAT) return goHome(homeDistance);
            return fixed(Action.WAIT, "no_target");
        }

        state = State.COMBAT;
        target = best.id();
        lastVisible = tick;
        return choose(best, policy, weights, canCast.test(best));
    }

    public boolean directed() { return directed; }

    public void reset() { if (!terminal()) enter(State.IDLE); }
    public void die() { if (!terminal()) enter(State.DEAD); }
    public void remove() { enter(State.REMOVED); }

    private void enter(State next) {
        directed = false;
        state = next;
        target = null;
        threat.clear();
    }

    private boolean terminal() { return state == State.REMOVED || state == State.DEAD; }

    private void advance(long tick) {
        if (tick < clock) throw new IllegalArgumentException("backwards tick");
        if (tick > clock && decay > 0 && !threat.isEmpty()) {
            double factor = Math.pow(1 - decay, (tick - clock) / 20.0);
            threat.replaceAll((id, value) -> value * factor);
            threat.values().removeIf(value -> value < 1e-9);
        }
        clock = tick;
    }

    private double threatOf(Seen actor) { return threat.getOrDefault(actor.id(), 0.0); }

    private boolean preferred(Seen candidate, Seen incumbent) {
        int byThreat = Double.compare(threatOf(candidate), threatOf(incumbent));
        if (byThreat != 0) return byThreat > 0;
        int byRange = Double.compare(candidate.distance(), incumbent.distance());
        if (byRange != 0) return byRange < 0;
        return candidate.id().compareTo(incumbent.id()) < 0;
    }

    private Decision goHome(double distance) {
        if (distance <= HOME_TOLERANCE) {
            enter(State.IDLE);
            return fixed(Action.WAIT, "home");
        }
        enter(State.RETURNING);
        return fixed(Action.RETURN_HOME, "leash_or_no_target");
    }

    private Decision fixed(Action action, String reason) {
        return new Decision(action, target, List.of(new Score(action, 1, reason)));
    }

    private static Score score(Action action, double base, double weight, String reason) {
        if (weight == 0) return new Score(action, 0, "disabled");
        if (base == 0 || weight == 1) return new Score(action, base, reason);
        return new Score(action, base * weight, reason + "*" + weight);
    }

    private Decision choose(Seen selected, Policy p, Weights weights, boolean castReady) {
        double distance = selected.distance();
        boolean tooClose = distance < p.keepDistance();
        boolean meleeRange = distance <= p.meleeReach();
        boolean castRange = p.castRange() > 0 && distance <= p.castRange();
        boolean holdForCast = weights.cast() > 0 && castRange && (castReady || p.keepDistance() > 0);
        boolean moveCloser = !tooClose && !meleeRange && !holdForCast;
        var scores = List.of(
                score(Action.RETREAT, tooClose ? 1 : 0, weights.retreat(),
                        tooClose ? "inside_buffer" : "safe_distance"),
                score(Action.CAST, castRange && castReady ? 0.95 : 0, weights.cast(),
                        !castRange ? "out_of_range" : castReady ? "cast_ready" : "unavailable"),
                score(Action.MELEE, meleeRange && p.meleeReady() ? 0.9 : 0, weights.melee(),
                        !meleeRange ? "out_of_range" : p.meleeReady() ? "melee_ready" : "cooldown"),
                score(Action.APPROACH, moveCloser ? 0.5 + 0.3 * distance / Math.max(1, p.leashRadius()) : 0,
                        weights.approach(), moveCloser ? "close_distance" : "in_position"),
                score(Action.WAIT, 0.1, weights.waitWeight(), "fallback"));
        Score winner = scores.getFirst();
        for (var candidate : scores) if (candidate.value() > winner.value()) winner = candidate;
        // A compulsory no-op remains safe even when the author disabled voluntary waiting.
        return new Decision(winner.value() > 0 ? winner.action() : Action.WAIT, target, scores);
    }

    private static void checkDecay(double value) {
        nonNegative(value, "threatDecay");
        if (value > 1) throw new IllegalArgumentException("threatDecay > 1");
    }

    private static void nonNegative(double value, String name) {
        if (!Double.isFinite(value) || value < 0) throw new IllegalArgumentException("Invalid " + name);
    }
}
