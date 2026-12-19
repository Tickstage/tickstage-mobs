package dev.tickstage.mobs.ai;

import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Main-thread focus orders. The observer must supply its own current, eligible visible targets. */
public final class SquadBoard {
    private record Order(long tick, UUID world, String faction, String squad, UUID target,
                         double x, double y, double z, int ttlTicks) {
        boolean expired(long now) {
            // Subtraction avoids overflowing an absolute expiry near Long.MAX_VALUE.
            return now - tick >= ttlTicks;
        }
    }

    private final Map<UUID, Order> orders = new HashMap<>();

    /** Replaces this leader's previous order, even if its squad or world changed. */
    public void publish(long tick, UUID world, String faction, String squad, UUID leader, UUID target,
                        double x, double y, double z, int ttlTicks) {
        validate(tick, world, faction, squad, x, y, z);
        Objects.requireNonNull(leader, "leader");
        Objects.requireNonNull(target, "target");
        if (ttlTicks < 1) throw new IllegalArgumentException("Expected positive ttlTicks");
        orders.put(leader, new Order(tick, world, faction, squad, target, x, y, z, ttlTicks));
    }

    /** Nearest eligible leader, with stable UUID tie-breaking. Null leaves local targeting in charge. */
    public UUID focus(long tick, UUID world, String faction, String squad, double x, double y, double z,
                      double radius, Set<UUID> visible) {
        validate(tick, world, faction, squad, x, y, z);
        if (!Double.isFinite(radius) || radius < 0) throw new IllegalArgumentException("Invalid radius");
        if (visible.isEmpty()) return null;
        UUID best = null;
        UUID target = null;
        double nearest = radius * radius;
        for (var entry : orders.entrySet()) {
            Order order = entry.getValue();
            if (tick < order.tick || order.expired(tick) || !world.equals(order.world)
                    || !faction.equals(order.faction) || !squad.equals(order.squad)
                    || !visible.contains(order.target)) continue;
            double dx = x - order.x, dy = y - order.y, dz = z - order.z;
            double distance = dx * dx + dy * dy + dz * dz;
            if (distance > nearest) continue;
            if (distance == nearest && best != null && entry.getKey().compareTo(best) >= 0) continue;
            nearest = distance;
            best = entry.getKey();
            target = order.target;
        }
        return target;
    }

    public void remove(UUID leader) { orders.remove(leader); }

    public void expire(long tick) {
        if (tick < 0) throw new IllegalArgumentException("Invalid tick");
        orders.values().removeIf(order -> order.expired(tick));
    }

    /** Stored orders, including expired entries until the next explicit sweep. */
    public int size() { return orders.size(); }

    private static void validate(long tick, UUID world, String faction, String squad,
                                 double x, double y, double z) {
        Objects.requireNonNull(world, "world");
        if (faction.isBlank() || squad.isBlank()) throw new IllegalArgumentException("Expected faction and squad");
        if (tick < 0 || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z))
            throw new IllegalArgumentException("Invalid tick or position");
    }
}
