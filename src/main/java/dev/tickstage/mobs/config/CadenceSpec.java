package dev.tickstage.mobs.config;

public record CadenceSpec(int idleTicks, int sleepTicks, double sleepRadius) {
    public static CadenceSpec defaults(double leash) {
        return new CadenceSpec(15, 60, leash);
    }
}
