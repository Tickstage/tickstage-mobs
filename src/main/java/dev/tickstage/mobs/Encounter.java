package dev.tickstage.mobs;

import dev.tickstage.mobs.ai.BossFight;
import dev.tickstage.mobs.reward.Contribution;
import java.util.*;
import org.bukkit.entity.Player;

final class Encounter {
    record Key(UUID world, String group, String room) {}
    final Key key;
    final BossFight fight = new BossFight();
    final Contribution contribution = new Contribution();
    private final Map<UUID, Double> applied = new HashMap<>();

    Encounter(Key key) { this.key = key; }

    void join(Actor actor) {
        fight.join(actor.id());
        synchronize(actor);
    }

    void leave(UUID id) {
        applied.remove(id);
        fight.leave(id);
    }

    private void synchronize(Actor actor) {
        if (fight.fraction() <= 0 || actor.mob.isDead() || actor.mob.getHealth() <= 0) return;
        double value = Math.max(.0001, fight.fraction() * actor.traits.maxHealth());
        if (Math.abs(actor.mob.getHealth() - value) > .00001) actor.mob.setHealth(value);
        applied.put(actor.id(), actor.mob.getHealth());
    }

    void reconcile(long tick, Map<UUID, Actor> actors) {
        if (fight.fraction() <= 0) return;
        Actor lastHit = null;
        double netLoss = 0;
        for (UUID id : fight.members()) {
            Actor actor = actors.get(id);
            if (actor == null || !actor.mob.isValid() || actor.mob.isDead()) continue;
            double current = actor.mob.getHealth();
            if (current <= 0 || !Double.isFinite(current)) continue;
            double max = actor.traits.maxHealth();
            double loss = (Math.min(max, applied.getOrDefault(id, current)) - Math.min(max, current)) / max;
            netLoss += loss;
            if (loss > 0) lastHit = actor;
        }
        fight.settle(tick, netLoss);
        if (fight.fraction() <= 0) {
            if (lastHit != null) lastHit.mob.setHealth(0);
            return;
        }
        for (UUID id : fight.members()) {
            Actor actor = actors.get(id);
            if (actor != null && actor.mob.isValid() && !actor.mob.isDead()) synchronize(actor);
        }
    }

    boolean wiped(long tick, Map<UUID, Actor> actors, Extensions hooks) {
        if (!fight.active()) return false;
        boolean present = false;
        int grace = 0;
        for (UUID id : fight.members()) {
            Actor actor = actors.get(id);
            if (actor == null) continue;
            grace = Math.max(grace, actor.spec.boss().wipeTicks());
            if (present) continue;
            for (Player p : actor.home.getWorld().getPlayers()) {
                if (actor.participant(p, hooks)) {
                    present = true;
                    break;
                }
            }
        }
        return grace > 0 && fight.shouldReset(tick, present, grace);
    }

    boolean reset(Map<UUID, Actor> actors) {
        var members = new ArrayList<Actor>();
        for (var id : fight.members()) {
            var actor = actors.get(id);
            if (actor == null || !actor.mob.isValid() || !actor.home.isChunkLoaded()) return false;
            members.add(actor);
        }
        for (var actor : members)
            if (!actor.returnHome()) return false;
        for (var actor : members)
            if (actors.get(actor.id()) != actor || !actor.mob.isValid()) return false;
        fight.reset();
        contribution.clear();
        for (var actor : members) {
            actor.reset();
            synchronize(actor);
        }
        return true;
    }
}
