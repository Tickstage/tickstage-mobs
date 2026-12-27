package dev.tickstage.mobs;

import dev.tickstage.mobs.config.EventRule.Selection;
import java.util.Comparator;
import java.util.PriorityQueue;
import java.util.UUID;

final class TargetRanking {
    private record Entry(UUID id, double score, double distance) {}
    private static final Comparator<Entry> ORDER = Comparator.comparingDouble(Entry::score)
            .thenComparingDouble(Entry::distance).thenComparing(Entry::id);
    private final PriorityQueue<Entry> best;
    private final Selection selection;

    TargetRanking(Selection selection) {
        this.selection = selection;
        best = new PriorityQueue<>(selection.rank(), ORDER.reversed());
    }

    void offer(UUID id, double distance, double health, double threat) {
        offer(id,distance,health,threat,false);
    }

    void offer(UUID id,double distance,double health,double threat,boolean boss) {
        if (!Double.isFinite(distance) || distance < selection.minRange() || distance > selection.range()) return;
        double score = switch (selection.sort()) {
            case "nearest", "nearest_enemy" -> distance;
            case "boss_focus" -> boss ? 0 : 1;
            case "highest_threat" -> -threat;
            case "farthest" -> -distance;
            case "lowestHealth", "lowest_hp_ally" -> health;
            case "threat" -> threat > 0 ? -threat : Double.NaN;
            default -> Double.NaN;
        };
        if (!Double.isFinite(score)) return;
        var item = new Entry(id, score, distance);
        if (best.size() >= selection.rank()) {
            if (ORDER.compare(item, best.element()) >= 0) return;
            best.remove();
        }
        best.add(item);
    }

    UUID selected() {
        return best.size() == selection.rank() ? best.element().id() : null;
    }
}
