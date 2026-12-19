package dev.tickstage.mobs.config;

/** Idle decision periods in ticks. Combat and return-home periods are independent. */
public record CadenceSpec(int idleTicks, int sleepTicks, double sleepRadius) {
    public static CadenceSpec defaults(double leash) {
        return new CadenceSpec(15, 60, leash);
    }
}
