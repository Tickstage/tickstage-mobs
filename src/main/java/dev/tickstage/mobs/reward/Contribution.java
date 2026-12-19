package dev.tickstage.mobs.reward;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** One combat's attribution. The caller supplies actual, capped player damage. */
public final class Contribution {
    private final Map<UUID, BigDecimal> damage = new LinkedHashMap<>();
    private BigDecimal total = BigDecimal.ZERO;

    public void add(UUID player, double amount) {
        if (!Double.isFinite(amount) || amount <= 0) return;
        var value = BigDecimal.valueOf(amount);
        damage.merge(Objects.requireNonNull(player), value, BigDecimal::add);
        total = total.add(value);
    }

    /** First-hit order is stable for reward rolls. Neither aggregation nor division can overflow a double sum. */
    public Map<UUID, Double> shares() {
        var result = new LinkedHashMap<UUID, Double>();
        damage.forEach((id, amount) ->
                result.put(id, amount.divide(total, MathContext.DECIMAL128).doubleValue()));
        return Collections.unmodifiableMap(result);
    }

    public void clear() {
        damage.clear();
        total = BigDecimal.ZERO;
    }
}
