package dev.tickstage.mobs.config;

import org.bukkit.Material;

public record Reward(String id, Material material, int amount, double chance, int pity) {}
