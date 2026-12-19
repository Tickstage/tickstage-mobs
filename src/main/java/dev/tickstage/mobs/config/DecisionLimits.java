package dev.tickstage.mobs.config;

/** Per-tick AI decision budget. Zero microseconds disables only the elapsed-time limit. */
public record DecisionLimits(int maxDecisions, int maxMicros) {
    public static final DecisionLimits DEFAULT = new DecisionLimits(128, 4000);

    public DecisionLimits {
        if (maxDecisions < 1 || maxDecisions > 512)
            throw new IllegalArgumentException("budget.maxDecisions must be in [1, 512]");
        if (maxMicros < 0 || maxMicros > 50000)
            throw new IllegalArgumentException("budget.maxMicros must be in [0, 50000]");
    }
}
