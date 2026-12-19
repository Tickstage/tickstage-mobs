package dev.tickstage.mobs;

import java.util.*;

final class Memory {
    private final Map<MobsApi.Scope, Map<String, Double>> values = new EnumMap<>(MobsApi.Scope.class);

    Map<String, Double> snapshot(MobsApi.Scope scope) {
        return Map.copyOf(values.getOrDefault(scope, Map.of()));
    }

    double read(String path) {
        int dot = path.indexOf('.');
        if (dot < 1) return Double.NaN;
        var scope = switch (path.substring(0, dot)) {
            case "mob" -> MobsApi.Scope.MOB;
            case "combat" -> MobsApi.Scope.COMBAT;
            case "phase" -> MobsApi.Scope.PHASE;
            default -> null;
        };
        if (scope == null) return Double.NaN;
        return values.getOrDefault(scope, Map.of()).getOrDefault(path.substring(dot + 1), 0.0);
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
