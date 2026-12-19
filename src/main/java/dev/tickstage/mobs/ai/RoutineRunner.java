package dev.tickstage.mobs.ai;

import dev.tickstage.mobs.ai.BehaviorTree.Routine;
import dev.tickstage.mobs.ai.BehaviorTree.Track;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.ToDoubleFunction;

/** One actor's running behavior leaf. Tracks share one action slot but have independent clocks. */
public final class RoutineRunner {
    private static final class Cursor {
        final Track track;
        int index;
        int remaining;
        long anchor;

        Cursor(Track track, long tick) {
            this.track = track;
            remaining = track.repeat();
            anchor = tick;
        }

        void advance() {
            if (++index == track.steps().size()) {
                index = 0;
                remaining--;
            }
        }
    }

    private Routine active;
    private Cursor[] tracks;
    private UUID target;
    private int next;
    private long lastRound = -1;
    private long steps, skipped;
    private String reason = "-";

    public boolean running() { return active != null; }

    public void reset() {
        if (running()) end("reset");
    }

    /** Also usable while the host blocks decisions for an in-flight skill. */
    public void interruptIfDamaged(Set<String> events, long tick) {
        if (running() && active.interruptOnDamage() && events.contains("damaged")) {
            end("damaged");
            lastRound = tick;
        }
    }

    public Brain.Decision apply(BehaviorTree tree, Brain.Decision original, ToDoubleFunction<String> facts,
                                Set<String> events, long tick) {
        if (tick < 0) throw new IllegalArgumentException("Negative decision tick");
        if (tree == null || !BehaviorTree.eligible(original)) {
            if (running()) end("inactive");
            return original;
        }
        if (running() && !target.equals(original.target())) end("targetChanged");
        interruptIfDamaged(events, tick);
        if (lastRound >= tick) return new Brain.Decision(Brain.Action.WAIT, original.target(), original.trace());
        if (running()) return new Brain.Decision(advance(original.trace(), tick), original.target(), original.trace());
        return BehaviorTree.apply(tree, original, facts, events, routine -> {
            active = routine;
            target = original.target();
            next = 0;
            tracks = new Cursor[routine.parallel().size()];
            for (int i = 0; i < tracks.length; i++) tracks[i] = new Cursor(routine.parallel().get(i), tick);
            return advance(original.trace(), tick);
        });
    }

    private Brain.Action advance(List<Brain.Score> scores, long tick) {
        lastRound = tick;
        Brain.Action chosen = Brain.Action.WAIT;
        reason = "waiting";
        // Inspect at most one step per track, including zero-delay loops and blocked actions.
        for (int offset = 0; offset < tracks.length; offset++) {
            int i = (next + offset) % tracks.length;
            Cursor cursor = tracks[i];
            if (cursor.remaining == 0) continue;
            var step = cursor.track.steps().get(cursor.index);
            if (tick - cursor.anchor < step.delayTicks()) continue;
            Brain.Action action = BehaviorTree.allowed(step.action(), scores);
            cursor.advance();
            if (action == null) {
                skipped++;
                reason = "blocked";
                continue;
            }
            cursor.anchor = tick;
            next = (i + 1) % tracks.length;
            chosen = action;
            steps++;
            reason = "selected";
            break;
        }
        for (Cursor cursor : tracks) if (cursor.remaining > 0) return chosen;
        end("completed");
        return chosen;
    }

    private void end(String cause) {
        active = null;
        target = null;
        tracks = null;
        reason = cause;
    }

    public String trace() { return " routine=" + summary(); }

    public String summary() {
        return (running() ? "RUNNING" : "IDLE") + " routineSteps=" + steps
                + " routineSkipped=" + skipped + " routineReason=" + reason;
    }
}
