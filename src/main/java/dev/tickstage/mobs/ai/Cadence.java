package dev.tickstage.mobs.ai;

/** Main-thread cadence for one actor. All times use the same absolute server tick clock. */
public final class Cadence {
    public enum Tier { ACTIVE, IDLE, SLEEP }

    private Tier tier = Tier.IDLE;
    private long next;

    public Cadence(long firstTick) {
        if (firstTick < 0) throw new IllegalArgumentException("Negative first tick");
        next = firstTick;
    }

    public Tier tier() { return tier; }
    public long next() { return next; }

    public boolean due(long now) {
        return now >= next;
    }

    /** Repeated events coalesce at the earliest deadline. Only a decision changes the tier. */
    public void wake(long now) {
        if (now < 0) throw new IllegalArgumentException("Negative wake tick");
        next = Math.min(next, now);
    }

    /** Schedule from the actual decision, without accumulating missed decisions or deferring on early polls. */
    public void schedule(long now, boolean active, boolean near, int idleTicks, int sleepTicks) {
        if (now < 0 || idleTicks < 1 || sleepTicks < 1)
            throw new IllegalArgumentException("Expected nonnegative tick and positive intervals");
        if (!due(now)) return;
        tier = active ? Tier.ACTIVE : near ? Tier.IDLE : Tier.SLEEP;
        int interval = switch (tier) {
            case ACTIVE -> 5;
            case IDLE -> idleTicks;
            case SLEEP -> sleepTicks;
        };
        next = now > Long.MAX_VALUE - interval ? Long.MAX_VALUE : now + interval;
    }
}
