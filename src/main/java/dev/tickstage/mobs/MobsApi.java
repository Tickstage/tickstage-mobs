package dev.tickstage.mobs;

import java.util.*;
import org.bukkit.Location;

/** Main-thread service. Handles are entity UUIDs, valid only for the lifetime of an instance. */
public interface MobsApi {
    record Snapshot(UUID id, String template, String state, String phase, UUID target,
                    double health, long encounter, String action, String castResult) {}
    Set<String> templates();
    UUID spawn(String template, Location location);
    Optional<Snapshot> inspect(UUID id);
    boolean remove(UUID id);
    boolean reset(UUID id);
    boolean addThreat(UUID id, UUID player, double value);
}
