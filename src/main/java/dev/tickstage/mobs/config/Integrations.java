package dev.tickstage.mobs.config;

public record Integrations(String region, String attributes) {
    public static final Integrations DEFAULT = new Integrations("", "");
}
