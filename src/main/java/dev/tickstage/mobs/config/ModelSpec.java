package dev.tickstage.mobs.config;

import java.util.Map;

public record ModelSpec(String id, Map<String, String> animations, double yawOffset, String provider, String headBone) {
    public ModelSpec(String id, Map<String, String> animations, double yawOffset, String provider) {
        this(id, animations, yawOffset, provider, null);
    }

    public ModelSpec(String id, Map<String, String> animations, double yawOffset) {
        this(id, animations, yawOffset, "modelengine");
    }

    public ModelSpec(String id, Map<String, String> animations) {
        this(id, animations, 0);
    }

    public ModelSpec {
        animations = Map.copyOf(animations);
        if (headBone != null && (headBone.isBlank() || headBone.length() > 96))
            throw new IllegalArgumentException("Invalid headBone");
        if (!"tickstage".equals(provider) && (headBone != null || animations.containsKey("castWindup")))
            throw new IllegalArgumentException("headBone and castWindup require provider tickstage");
        if (!"modelengine".equals(provider) && !"tickstage".equals(provider))
            throw new IllegalArgumentException("Invalid model provider");
        if ("tickstage".equals(provider) && yawOffset != 0)
            throw new IllegalArgumentException("TickstageModel follows host yaw");
        if (!Double.isFinite(yawOffset) || yawOffset < -180 || yawOffset > 180)
            throw new IllegalArgumentException("yawOffset must be in [-180, 180]");
    }
}
