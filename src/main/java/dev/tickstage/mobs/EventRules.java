package dev.tickstage.mobs;

import dev.tickstage.mobs.ai.BehaviorTree;
import dev.tickstage.mobs.config.EventRule;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.ArrayDeque;
import java.util.function.ToDoubleFunction;

final class EventRules {
    record Signal(String event, UUID attacker, double damage, double attackerDistance) {
        Signal(String event) { this(event, null, Double.NaN, Double.NaN); }
    }

    interface Dispatch {
        String cast(EventRule.Trigger trigger, UUID attacker);
    }

    private final ArrayDeque<Signal> pending = new ArrayDeque<>();
    private static final Signal ENGAGE = new Signal("engage");
    private static final Signal PULSE = new Signal("pulse");
    private long periodicTick = -1;
    private final boolean[] engaged;
    private final boolean[] excluded;
    final boolean usesSkills;
    private long dropped;

    private final List<EventRule> rules;
    private final long[] lastApplied;
    private static final Set<String> RETRYABLE = Set.of("BUSY", "CONTROLLED", "CAPACITY", "RECOVERING", "COOLDOWN", "UNLOADED");
    private static final int[] RETRY_DELAYS = {10, 20, 40, 80, 100, 100};
    private final long[] revisions;
    private final int[] retries;
    private final long[] retryAt;
    private long hits, failures;
    private String last = "-";

    EventRules(List<EventRule> rules) {
        this.rules = List.copyOf(rules);
        usesSkills = rules.stream().anyMatch(r -> r.trigger() != null);
        engaged = new boolean[rules.size()];
        excluded = new boolean[rules.size()];
        lastApplied = new long[rules.size()];
        revisions = new long[rules.size()];
        retries = new int[rules.size()];
        retryAt = new long[rules.size()];
        reset();
    }

    void reset() {
        pending.clear();
        Arrays.fill(engaged, false);
        Arrays.fill(excluded, false);
        periodicTick = -1;
        Arrays.fill(lastApplied, -1);
        Arrays.fill(revisions, 0);
        Arrays.fill(retries, 0);
        Arrays.fill(retryAt, 0);
    }

    void clearPending() { pending.clear(); }

    void signal(Signal signal) {
        if (pending.size() >= 64) dropped++;
        else pending.addLast(signal);
    }

    void invalidate() {
        pending.clear();
        for (int i = 0; i < rules.size(); i++) {
            if (rules.get(i).trigger() == null) continue;
            revisions[i] = 0;
            lastApplied[i] = -1;
            retryAt[i] = retries[i] = 0;
        }
    }

    boolean refresh(java.util.function.ToLongFunction<String> lookup) {
        boolean ready = true;
        for (int i = 0; i < rules.size(); i++) {
            var trigger = rules.get(i).trigger();
            if (trigger == null) continue;
            long version = lookup.applyAsLong(trigger.skill());
            if (version != revisions[i]) {
                if (revisions[i] != 0) pending.clear();
                revisions[i] = version;
                lastApplied[i] = -1;
                retryAt[i] = 0;
                retries[i] = 0;
            }
            if (revisions[i] == 0) ready = false;
        }
        return ready;
    }

    void run(long tick, Memory memory, ToDoubleFunction<String> facts, Dispatch dispatch) {
        if (periodicTick == tick) return;
        periodicTick = tick;
        int remaining = pending.size();
        fire(tick, ENGAGE, memory, facts, dispatch);
        while (remaining-- > 0 && !pending.isEmpty()) fire(tick, pending.removeFirst(), memory, facts, dispatch);
        fire(tick, PULSE, memory, facts, dispatch);
    }

    void fire(long tick, Signal signal, Memory memory, ToDoubleFunction<String> facts, Dispatch dispatch) {
        boolean once = signal.event().equals("engage");
        for (int i = 0; i < rules.size(); i++) {
            EventRule rule = rules.get(i);
            if (!rule.event().equals(signal.event()) || tick < retryAt[i] || excluded[i]) continue;
            if (lastApplied[i] >= 0 && (once || tick - lastApplied[i] < rule.cooldownTicks())) continue;
            if (!engaged[i] && !matches(rule, signal, facts)) {
                if (once) excluded[i] = true;
                continue;
            }
            var actions = engaged[i] ? List.<EventRule.Write>of() : rule.actions();
            String result = memory.apply(actions, () -> rule.trigger() == null
                    ? "ACCEPTED" : dispatch.cast(rule.trigger(), signal.attacker()));
            last = tick + "/" + i + "/" + signal.event() + "/" +
                    (rule.trigger() == null ? ("ACCEPTED".equals(result) ? "ok" : "rejected") : rule.trigger().skill() + "/" + result);
            if ("ACCEPTED".equals(result)) {
                hits++;
                lastApplied[i] = tick;
                engaged[i] = once;
                retries[i] = 0;
                continue;
            }
            failures++;
            if (once && RETRYABLE.contains(result) && retries[i] < RETRY_DELAYS.length)
                retryAt[i] = tick + RETRY_DELAYS[retries[i]++];
            else if (once) retryAt[i] = Long.MAX_VALUE;
            else if (rule.trigger() != null) lastApplied[i] = tick;
        }
    }

    private static boolean matches(EventRule rule, Signal signal, ToDoubleFunction<String> facts) {
        for (var c : rule.conditions()) {
            double actual = switch (c.field()) {
                case "damage" -> signal.damage();
                case "attackerDistance" -> signal.attackerDistance();
                default -> facts.applyAsDouble(c.field());
            };
            if (!BehaviorTree.compare(actual, c.op(), c.value())) return false;
        }
        return true;
    }

    String trace() {
        return rules.isEmpty() ? "" : " ruleHits=" + hits + " ruleFailures=" + failures + " droppedEvents=" + dropped + " lastRule=" + last;
    }
}
