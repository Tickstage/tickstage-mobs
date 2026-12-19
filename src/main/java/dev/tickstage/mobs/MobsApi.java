package dev.tickstage.mobs;

import java.util.*;
import org.bukkit.Location;

/** Main-thread service. Handles are entity UUIDs, valid only for the lifetime of an instance. */
public interface MobsApi {
    record Snapshot(UUID id, String template, String state, String phase, UUID target,
                    double health, long encounter, String action, String castResult) {}
    record Traits(int level, boolean elite, double maxHealth, double meleeDamage) {}
    Map<UUID, Double> contributionShares(UUID id);
    Optional<Traits> traits(UUID id);
    enum Scope { MOB, COMBAT, PHASE }
    Set<String> templates();
    UUID summon(UUID owner, String template, Location location);
    List<UUID> children(UUID owner);
    Map<String, Double> variables(UUID id, Scope scope);
    boolean write(UUID id, Scope scope, String key, double value);
    UUID spawn(String template, Location location);
    Optional<Snapshot> inspect(UUID id);
    boolean remove(UUID id);
    boolean reset(UUID id);
    /** stun, root, silence, unstoppable (1..1200 ticks) or clear. */
    default boolean control(UUID id, String kind, int ticks) { return false; }
    boolean addThreat(UUID id, UUID player, double value);
}
