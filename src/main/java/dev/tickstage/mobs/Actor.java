package dev.tickstage.mobs;

import dev.tickstage.mobs.ai.Brain;
import dev.tickstage.mobs.config.*;
import dev.tickstage.mobs.skill.SkillBridge;
import org.bukkit.*;
import org.bukkit.entity.*;
import java.util.*;

final class Actor {
    final Mob mob;
    final MobTemplate spec;
    final String spawner;
    final Brain brain;
    final Location home;
    private final SkillBridge skills;
    private Brain.Decision last;
    private long nextAttack, nextCast, nextPath, returnSince, encounter;
    private int phase;
    private String castResult = "-";
    long nextStep;
    long paths, attacks, casts;

    Actor(Mob mob, MobTemplate spec, String spawner, SkillBridge skills) {
        this.mob = mob;
        this.spec = spec;
        this.spawner = spawner;
        this.skills = skills;
        home = mob.getLocation();
        brain = new Brain(spec.threatDecay());
    }

    UUID id() { return mob.getUniqueId(); }
    MobsApi.Snapshot snapshot() {
        return new MobsApi.Snapshot(id(), spec.id(), brain.state().name(), spec.phases().get(phase).id(),
                brain.target(), mob.getHealth(), encounter, last == null ? "-" : last.action().name(), castResult);
    }

    String trace() {
        return snapshot() + " scores=" + (last == null ? "[]" : last.trace()) + " threat=" + brain.threat()
                + " paths=" + paths + " attacks=" + attacks + " casts=" + casts;
    }

    static boolean eligible(Player p) {
        return p != null && p.isOnline() && !p.isDead() && !p.isInvulnerable()
                && (p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE);
    }

    void reset() {
        brain.reset();
        stop();
        skills.clearOwned(id());
        restore();
    }

    private void restore() {
        phase = 0;
        nextAttack = nextCast = nextPath = 0;
        mob.setHealth(spec.health());
    }

    void stop() {
        mob.getPathfinder().stopPathfinding();
    }

    private void navigate(Location to, double speed, long tick) {
        if (tick < nextPath) return;
        nextPath = tick + 10;
        paths++;
        if (!mob.getPathfinder().moveTo(to, speed)) nextPath = tick + 20;
    }

    // False requests safe retirement, never a forced chunk load or an unverified teleport.
    boolean step(long tick) {
        if (!mob.isValid() || mob.isDead() || mob.getWorld() != home.getWorld()) return false;
        Location at = mob.getLocation();
        var before = brain.state();
        if (before != Brain.State.RETURNING) {
            int old = phase;
            while (phase + 1 < spec.phases().size() &&
                    mob.getHealth() / spec.health() <= spec.phases().get(phase + 1).threshold()) phase++;
            if (phase != old) skills.cancel(id());
        }
        var current = spec.phases().get(phase);
        boolean usesSkill = !current.skill().isEmpty();
        boolean ready = usesSkill && tick >= nextCast && skills.cooldownRemaining(id(), current.skill()) == 0;
        List<Brain.Seen> observed = new ArrayList<>();
        if (before != Brain.State.RETURNING) {
            for (Player p : at.getNearbyPlayers(spec.leash())) {
                if (!eligible(p)) continue;
                double distance = at.distance(p.getLocation());
                if (distance > spec.leash()) continue;
                observed.add(new Brain.Seen(p.getUniqueId(), distance, mob.hasLineOfSight(p)));
            }
        }
        var policy = new Brain.Policy(spec.sight(), spec.leash(), spec.loseSightTicks(), spec.reach(),
                0, current.skillRange(), tick >= nextAttack, ready, spec.threatDecay(), spec.switchRatio());
        last = brain.step(tick, at.distance(home), observed, policy);
        var state = brain.state();
        if (before != state) {
            nextPath = 0;
            if (state == Brain.State.COMBAT) encounter++;
            if (before == Brain.State.COMBAT) skills.clearOwned(id());
            if (state == Brain.State.RETURNING) returnSince = tick;
            if (state == Brain.State.IDLE) restore();
        }
        double speed = spec.speed() * current.speedMultiplier();
        if (state == Brain.State.RETURNING) {
            if (tick - returnSince > 400 || !home.isChunkLoaded()) return false;
            navigate(home, spec.speed(), tick);
            return true;
        }
        Player target = last.target() == null ? null : Bukkit.getPlayer(last.target());
        if (last.action() == Brain.Action.WAIT || !eligible(target) || target.getWorld() != mob.getWorld()
                || !mob.hasLineOfSight(target)) {
            stop();
            return true;
        }
        mob.lookAt(target, 90, 60);
        if (last.action() == Brain.Action.APPROACH) {
            navigate(target.getLocation(), speed, tick);
            return true;
        }
        stop();
        double distance = mob.getLocation().distance(target.getLocation());
        if (last.action() == Brain.Action.MELEE && distance <= spec.reach() && tick >= nextAttack) {
            nextAttack = tick + spec.attackTicks();
            attacks++;
            target.damage(spec.damage(), mob);
        } else if (last.action() == Brain.Action.CAST && distance <= current.skillRange() && ready) {
            nextCast = tick + 10;
            casts++;
            castResult = skills.cast(id(), target.getUniqueId(), current.skill(), current.skillLevel());
            if (castResult.equals("ERROR")) nextCast = Long.MAX_VALUE;
        }
        return true;
    }
}
