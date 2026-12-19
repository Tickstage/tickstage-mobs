package dev.tickstage.mobs.config;

/** Empty IDs mean that the corresponding service is not requested. */
public record Integrations(String region, String attributes) {
    public static final Integrations DEFAULT = new Integrations("", "");
}
