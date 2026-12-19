package dev.tickstage.mobs.config;

import org.bukkit.entity.EntityType;

/** At most one rule can match a natural spawn in a given world for a given source type. */
public record NaturalRule(String id, String world, EntityType source, String mob, double chance, int limit) {}
