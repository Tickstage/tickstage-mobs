package dev.tickstage.mobs.config;

/** Zero strafe radius disables lateral movement. Times use server ticks. */
public record Movement(double strafeRadius, int switchTicks, boolean investigate, int repathTicks) {
    public static final Movement DEFAULT = new Movement(0, 60, false, 10);
}
