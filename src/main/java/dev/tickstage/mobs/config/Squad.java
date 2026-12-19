package dev.tickstage.mobs.config;

/** Scope a squad by world and faction. Distances use blocks and lifetimes use server ticks. */
public record Squad(String id, String role, double radius, int ttlTicks) {}
