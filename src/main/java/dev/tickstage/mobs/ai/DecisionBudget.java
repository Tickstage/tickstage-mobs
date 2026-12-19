package dev.tickstage.mobs.ai;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.LongSupplier;

/**
 * Main-thread, work-conserving FIFO. Supply every currently due actor once per tick.
 * Previously deferred IDs precede new arrivals. Actor references never outlive a run.
 */
public final class DecisionBudget<T> {
    public record Result(int executed, int deferred, boolean countLimited, boolean timeLimited) {}

    private final Function<T, UUID> id;
    private final LongSupplier nanoClock;
    private final LinkedHashSet<UUID> waiting = new LinkedHashSet<>();
    private final List<UUID> served = new ArrayList<>();
    private boolean running;

    public DecisionBudget(Function<T, UUID> id) {
        this(id, System::nanoTime);
    }

    public DecisionBudget(Function<T, UUID> id, LongSupplier nanoClock) {
        this.id = Objects.requireNonNull(id);
        this.nanoClock = Objects.requireNonNull(nanoClock);
    }

    public Result run(List<T> due, int maxDecisions, long maxNanos, Consumer<T> decision) {
        return run(due, maxDecisions, maxNanos, nanoClock.getAsLong(), decision);
    }

    /**
     * Zero disables the respective limit. Time is checked between decisions, allowing
     * at least one per nonempty batch even if pre-work already used the time allowance.
     * A callback may remove another actor, so it must verify liveness before execution.
     */
    public Result run(List<T> due, int maxDecisions, long maxNanos, long startNanos, Consumer<T> decision) {
        if (maxDecisions < 0 || maxNanos < 0) throw new IllegalArgumentException("Negative decision budget");
        Objects.requireNonNull(decision);
        if (running) throw new IllegalStateException("Recursive decision scheduling");
        if (due.isEmpty()) {
            waiting.clear();
            served.clear();
            return new Result(0, 0, false, false);
        }
        running = true;
        try {
            var current = HashMap.<UUID, T>newHashMap(due.size());
            for (T actor : due) {
                UUID key = Objects.requireNonNull(id.apply(Objects.requireNonNull(actor)));
                if (current.putIfAbsent(key, actor) == null) waiting.add(key);
            }
            // Keep the previous order even when the host supplies a different list order.
            if (waiting.size() > current.size()) waiting.retainAll(current.keySet());
            // A batch that wraps around the end of the input must retain its service
            // order. Re-appending that batch in input order would bias the first IDs.
            for (UUID key : served) if (current.containsKey(key)) waiting.addLast(key);
            served.clear();
            int executed = 0;
            var queue = waiting.iterator();
            while (queue.hasNext()) {
                boolean byCount = maxDecisions > 0 && executed >= maxDecisions;
                boolean byTime = maxNanos > 0 && executed > 0 && nanoClock.getAsLong() - startNanos >= maxNanos;
                if (byCount || byTime) return new Result(executed, waiting.size(), byCount, byTime);
                UUID key = queue.next();
                queue.remove();
                served.add(key);
                decision.accept(current.get(key));
                executed++;
            }
            served.clear();
            return new Result(executed, 0, false, false);
        } finally {
            running = false;
        }
    }
}
