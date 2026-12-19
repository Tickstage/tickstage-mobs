package dev.tickstage.mobs;

import java.util.*;

final class Memory {
    private final Map<MobsApi.Scope, Map<String, Double>> values = new EnumMap<>(MobsApi.Scope.class);

    Map<String, Double> snapshot(MobsApi.Scope scope) {
        return Map.copyOf(values.getOrDefault(scope, Map.of()));
    }

    boolean write(MobsApi.Scope scope, String key, double value) {
        if (key == null || !key.matches("[a-z][a-z0-9_.-]{0,47}") || !Double.isFinite(value)) return false;
        var data = values.computeIfAbsent(scope, ignored -> new HashMap<>());
        if (value == 0) data.remove(key);
        else if (data.size() >= 64 && !data.containsKey(key)) return false;
        else data.put(key, value);
        return true;
    }

    void nextPhase() { values.remove(MobsApi.Scope.PHASE); }
    void endCombat() {
        nextPhase();
        values.remove(MobsApi.Scope.COMBAT);
    }
}
