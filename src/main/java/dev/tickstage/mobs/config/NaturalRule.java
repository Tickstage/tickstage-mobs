package dev.tickstage.mobs.config;

import org.bukkit.entity.EntityType;

public record NaturalRule(String id, String world, EntityType source, String mob, double chance, int limit) {}
