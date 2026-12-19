package dev.tickstage.mobs.config;

/** Zero strafe radius disables lateral movement. Times use server ticks. */
public record Movement(double strafeRadius, int switchTicks, boolean investigate, int repathTicks,
                       String mode, double hoverHeight) {
    public static final Movement DEFAULT = new Movement(0, 60, false, 10);

    public Movement(double strafeRadius, int switchTicks, boolean investigate, int repathTicks) {
        this(strafeRadius, switchTicks, investigate, repathTicks, "ground", 0);
    }
}
