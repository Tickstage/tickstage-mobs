package dev.tickstage.mobs.config;

import java.util.Map;

/** Optional presentation only. Model and animation availability depend on the server provider. */
public record ModelSpec(String id, Map<String, String> animations, double yawOffset) {
    public ModelSpec(String id, Map<String, String> animations) {
        this(id, animations, 0);
    }

    public ModelSpec {
        animations = Map.copyOf(animations);
        if (!Double.isFinite(yawOffset) || yawOffset < -180 || yawOffset > 180)
            throw new IllegalArgumentException("yawOffset must be in [-180, 180]");
    }
}
