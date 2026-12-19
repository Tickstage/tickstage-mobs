package dev.tickstage.mobs;

import dev.tickstage.mobs.ai.BossFight;
import dev.tickstage.mobs.reward.Contribution;
import java.util.*;
import org.bukkit.entity.Player;

/** One encounter per world and explicit pool, or per independent boss instance. */
final class Encounter {
    record Key(UUID world, String group) {}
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
        double value = Math.max(.0001, fight.fraction() * actor.traits.maxHealth());
        if (Math.abs(actor.mob.getHealth() - value) > .00001) actor.mob.setHealth(value);
        applied.put(actor.id(), actor.mob.getHealth());
    }

    // Sample actual health after Paper has resolved armor, absorption, cancellations and damage immunity.
    void reconcile(long tick, Map<UUID, Actor> actors) {
        Actor lastHit = null;
        for (UUID id : fight.members()) {
            Actor actor = actors.get(id);
            if (actor == null || !actor.mob.isValid() || actor.mob.isDead()) continue;
            double loss = applied.get(id) - actor.mob.getHealth();
            if (loss > 0) {
                fight.damage(tick, loss, actor.traits.maxHealth());
                lastHit = actor;
            }
        }
        if (fight.fraction() <= 0 && lastHit != null) {
            lastHit.mob.setHealth(0);
            return;
        }
        for (UUID id : fight.members()) {
            Actor actor = actors.get(id);
            if (actor != null && actor.mob.isValid() && !actor.mob.isDead()) synchronize(actor);
        }
    }

    boolean wiped(long tick, Map<UUID, Actor> actors) {
        if (!fight.active()) return false;
        boolean present = false;
        int grace = 0;
        for (UUID id : fight.members()) {
            Actor actor = actors.get(id);
            if (actor == null) continue;
            grace = Math.max(grace, actor.spec.boss().wipeTicks());
            if (present) continue;
            double radius = actor.spec.leash();
            for (Player p : actor.home.getWorld().getPlayers()) {
                if (Actor.eligible(p) && p.getLocation().distanceSquared(actor.home) <= radius * radius) {
                    present = true;
                    break;
                }
            }
        }
        return grace > 0 && fight.shouldReset(tick, present, grace);
    }

    void reset() {
        fight.reset();
        contribution.clear();
    }
}
