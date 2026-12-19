package dev.tickstage.mobs.ai;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Main-thread ownership forest. Entity lifetimes and actual despawning belong to the host. */
public final class Summons {
    public static final int MAX_DEPTH = 3;
    public static final int MAX_CHILDREN = 8;

    private final Map<UUID, UUID> owners = new HashMap<>();
    private final Map<UUID, LinkedHashSet<UUID>> families = new HashMap<>();

    /** The root is at depth zero. A failed link leaves both trees unchanged. */
    public boolean register(UUID owner, UUID child) {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(child, "child");
        if (owners.containsKey(child)) return false;
        var children = families.get(owner);
        if (children != null && children.size() >= MAX_CHILDREN) return false;

        int depth = 0;
        for (UUID cursor = owner; cursor != null; cursor = owners.get(cursor)) {
            if (child.equals(cursor)) return false;
            depth++;
        }
        // The proposed child may already own summoners. Check all its descendants too.
        if (!fits(child, depth)) return false;
        families.computeIfAbsent(owner, ignored -> new LinkedHashSet<>()).add(child);
        owners.put(child, owner);
        return true;
    }

    private boolean fits(UUID id, int depth) {
        if (depth > MAX_DEPTH) return false;
        var children = families.get(id);
        if (children != null) {
            for (UUID child : children) if (!fits(child, depth + 1)) return false;
        }
        return true;
    }

    /** Returns null for roots and unknown IDs. */
    public UUID owner(UUID child) { return owners.get(Objects.requireNonNull(child, "child")); }

    /** Direct children in registration order. */
    public List<UUID> children(UUID owner) {
        var children = families.get(Objects.requireNonNull(owner, "owner"));
        return children == null ? List.of() : List.copyOf(children);
    }

    /**
     * Detach this ID and erase its whole subtree before the host starts despawning.
     * Descendants are returned in postorder, excluding the supplied ID. Repeating removal is safe.
     */
    public List<UUID> remove(UUID id) {
        Objects.requireNonNull(id, "id");
        UUID owner = owners.remove(id);
        if (owner != null) {
            var siblings = families.get(owner);
            siblings.remove(id);
            if (siblings.isEmpty()) families.remove(owner);
        }
        if (!families.containsKey(id)) return List.of();
        var result = new ArrayList<UUID>();
        collect(id, result);
        return List.copyOf(result);
    }

    private void collect(UUID id, List<UUID> result) {
        var children = families.remove(id);
        if (children == null) return;
        for (UUID child : children) {
            owners.remove(child);
            collect(child, result);
            result.add(child);
        }
    }
}
