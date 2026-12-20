package dev.tickstage.mobs.config;

import org.bukkit.Material;
import org.bukkit.inventory.EquipmentSlot;
import java.util.Map;

public record BossSpec(String pool, String room, double shield, int enrageTicks, double enrageDamage,
                       double enrageSpeed, int wipeTicks, Map<EquipmentSlot,Material> equipment, Double knockbackResistance) {
    public BossSpec(String pool, double shield, int enrageTicks, double enrageDamage, double enrageSpeed, int wipeTicks) {
        this(pool, "", shield, enrageTicks, enrageDamage, enrageSpeed, wipeTicks, Map.of(), null);
    }

    public BossSpec { equipment = Map.copyOf(equipment); }
}
