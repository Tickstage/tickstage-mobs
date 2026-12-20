package dev.tickstage.mobs;

import dev.tickstage.mobs.MobsApi.Scope;
import dev.tickstage.mobs.config.EventRule;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

final class Memory {
    private static final Pattern KEY = Pattern.compile("[a-z][a-z0-9_.-]{0,47}");
    private final Map<Scope, Map<String, Double>> values = new EnumMap<>(Scope.class);

    Map<String, Double> snapshot(Scope scope) {
        return Map.copyOf(values.getOrDefault(scope, Map.of()));
    }

    private static Scope scope(String path, int dot) {
        if (dot < 1) return null;
        return switch (path.substring(0, dot)) {
            case "mob" -> Scope.MOB;
            case "combat" -> Scope.COMBAT;
            case "phase" -> Scope.PHASE;
            default -> null;
        };
    }

    double read(String path) {
        int dot = path.indexOf('.');
        Scope scope = scope(path, dot);
        if (scope == null) return Double.NaN;
        String key = path.substring(dot + 1);
        if (!KEY.matcher(key).matches()) return Double.NaN;
        return values.getOrDefault(scope, Map.of()).getOrDefault(key, 0.0);
    }

    boolean write(Scope scope, String key, double value) {
        return update(values.computeIfAbsent(scope, ignored -> new HashMap<>()), key, value);
    }

    private static boolean update(Map<String, Double> data, String key, double value) {
        if (key == null || !KEY.matcher(key).matches() || !Double.isFinite(value)) return false;
        if (value == 0) data.remove(key);
        else if (data.size() >= 64 && !data.containsKey(key)) return false;
        else data.put(key, value);
        return true;
    }

    boolean apply(List<EventRule.Write> actions) {
        return "ACCEPTED".equals(apply(actions, () -> "ACCEPTED"));
    }

    String apply(List<EventRule.Write> actions, java.util.function.Supplier<String> accept) {
        if (actions.isEmpty()) return accept.get();
        var staged = new EnumMap<Scope, Map<String, Double>>(Scope.class);
        for (var action : actions) {
            String path = action.key();
            int dot = path.indexOf('.');
            Scope scope = scope(path, dot);
            if (scope == null) return "INVALID_WRITE";
            var data = staged.computeIfAbsent(scope, s -> new HashMap<>(values.getOrDefault(s, Map.of())));
            String key = path.substring(dot + 1);
            double before = data.getOrDefault(key, 0.0);
            double result = switch (action.op()) {
                case "set" -> action.value();
                case "add" -> before + action.value();
                case "multiply" -> before * action.value();
                default -> Double.NaN;
            };
            if (!update(data, key, result)) return "INVALID_WRITE";
        }
        String result = accept.get();
        if ("ACCEPTED".equals(result)) values.putAll(staged);
        return result;
    }

    void nextPhase() { values.remove(Scope.PHASE); }
    void endCombat() {
        nextPhase();
        values.remove(Scope.COMBAT);
    }
}
