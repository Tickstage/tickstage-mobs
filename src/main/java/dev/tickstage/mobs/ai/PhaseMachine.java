package dev.tickstage.mobs.ai;

import dev.tickstage.mobs.config.Phase;
import java.util.List;

/** Combat-local, one-way health phases. The host applies exit/enter actions only on a true update. */
public final class PhaseMachine {
    private final List<Phase> phases;
    private int index;

    public PhaseMachine(List<Phase> phases) {
        this.phases = List.copyOf(phases);
        if (phases.isEmpty() || phases.getFirst().threshold() != 1)
            throw new IllegalArgumentException("Initial phase threshold must be 1");
        for (int i = 1; i < phases.size(); i++) {
            double threshold = phases.get(i).threshold();
            if (!(threshold > 0 && threshold < phases.get(i - 1).threshold()))
                throw new IllegalArgumentException("Phase thresholds must be positive and strictly decreasing");
        }
    }

    public Phase current() { return phases.get(index); }
    public int index() { return index; }
    public void reset() { index = 0; }

    /** A lethal hit never enters another phase. A large hit skips intermediate phases. */
    public boolean update(double health, double maxHealth) {
        if (!Double.isFinite(health) || !Double.isFinite(maxHealth) || maxHealth <= 0)
            throw new IllegalArgumentException("Expected finite health and positive max health");
        if (health <= 0) return false;
        int previous = index;
        double fraction = health / maxHealth;
        while (index + 1 < phases.size() && fraction <= phases.get(index + 1).threshold()) index++;
        return previous != index;
    }
}
