package dev.tickstage.mobs.config;

import org.bukkit.Material;

/** A table-local reward id. Zero pity disables guaranteed rolls. */
public record Reward(String id, Material material, int amount, double chance, int pity) {}
