package dev.tickstage.mobs.ai;

public record Weights(double melee, double cast, double approach, double retreat, double waitWeight) {
    public static final Weights DEFAULT = new Weights(1, 1, 1, 1, 1);

    public Weights {
        check("melee", melee);
        check("cast", cast);
        check("approach", approach);
        check("retreat", retreat);
        check("wait", waitWeight);
    }

    private static void check(String key, double value) {
        if (!Double.isFinite(value) || value < 0 || value > 10)
            throw new IllegalArgumentException("weights." + key + " must be in [0, 10]");
    }
}
