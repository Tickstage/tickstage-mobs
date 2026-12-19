package dev.tickstage.mobs;

import dev.tickstage.mobs.ai.Brain;
import dev.tickstage.mobs.ai.PhaseMachine;
import org.bukkit.boss.*;
import dev.tickstage.mobs.config.*;
import dev.tickstage.mobs.skill.SkillBridge;
import org.bukkit.*;
import org.bukkit.entity.*;
import java.util.*;

final class Actor {
    final Mob mob;
    final Memory memory = new Memory();
    final MobTemplate spec;
    final String spawner;
    final Brain brain;
    final Location home;
    private final SkillBridge skills;
    private Brain.Decision last;
    private long nextAttack, nextCast, nextPath, returnSince, encounter;
    private final PhaseMachine phases;
    private final BossBar bar;
    private SkillBridge.Ticket ticket;
    private String castResult = "-";
    long nextStep;
    long paths, attacks, casts;

    Actor(Mob mob, MobTemplate spec, String spawner, SkillBridge skills) {
        this.mob = mob;
        this.spec = spec;
        this.spawner = spawner;
        this.skills = skills;
        home = mob.getLocation();
        phases = new PhaseMachine(spec.phases());
        bar = spec.bossBar() ? Bukkit.createBossBar(spec.name(), BarColor.RED, BarStyle.SOLID) : null;
        brain = new Brain(spec.threatDecay());
    }

    UUID id() { return mob.getUniqueId(); }
    MobsApi.Snapshot snapshot() {
        return new MobsApi.Snapshot(id(), spec.id(), brain.state().name(), phases.current().id(),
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
        last = null;
        stop();
        skills.clearOwned(id());
        restore();
    }

    private void restore() {
        memory.endCombat();
        phases.reset();
        hide();
        ticket = null;
        castResult = "-";
        nextAttack = nextCast = nextPath = 0;
        mob.setHealth(spec.health());
    }

    void hide() {
        if (bar != null) bar.removeAll();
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
        if (before != Brain.State.RETURNING && phases.update(mob.getHealth(), spec.health())) {
            memory.nextPhase();
            skills.cancel(id());
            ticket = null;
        }
        if (ticket != null) {
            var status = skills.status(ticket);
            if (status != null && !status.finished()) {
                castResult = status.phase();
            } else {
                castResult = status == null ? "UNKNOWN" : status.phase() + "/" + status.result();
                ticket = null;
            }
        }
        var current = phases.current();
        boolean usesSkill = !current.skill().isEmpty();
        boolean ready = ticket == null && usesSkill && tick >= nextCast && skills.cooldownRemaining(id(), current.skill()) == 0;
        if (usesSkill && !skills.hasSkill(current.skill())) {
            stop();
            castResult = "UNAVAILABLE";
            ready = false;
        }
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
                spec.keepDistance(), current.skillRange(), ticket == null && tick >= nextAttack, ready, spec.threatDecay(), spec.switchRatio());
        last = brain.step(tick, at.distance(home), observed, policy, current.weights());
        var state = brain.state();
        if (before != state) {
            nextPath = 0;
            if (state == Brain.State.COMBAT) encounter++;
            if (before == Brain.State.COMBAT) {
                memory.endCombat();
                skills.clearOwned(id());
                ticket = null;
                hide();
            }
            if (state == Brain.State.RETURNING) returnSince = tick;
            if (state == Brain.State.IDLE) restore();
        }
        double speed = spec.speed() * current.speedMultiplier();
        if (state == Brain.State.RETURNING) {
            if (tick - returnSince > 400 || !home.isChunkLoaded()) return false;
            navigate(home, spec.speed(), tick);
            return true;
        }
        if (bar != null && state == Brain.State.COMBAT) {
            bar.setTitle(spec.name() + " · " + current.id());
            bar.setProgress(Math.clamp(mob.getHealth() / spec.health(), 0, 1));
            Set<Player> viewers = new HashSet<>(at.getNearbyPlayers(spec.leash()));
            for (Player previous : bar.getPlayers()) if (!viewers.contains(previous)) bar.removePlayer(previous);
            for (Player player : viewers) if (!bar.getPlayers().contains(player)) bar.addPlayer(player);
        }
        if (ticket != null || (usesSkill && !skills.hasSkill(current.skill()))) {
            stop();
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
        if (last.action() == Brain.Action.RETREAT) {
            var delta = at.toVector().subtract(target.getLocation().toVector()).setY(0);
            if (delta.lengthSquared() > 0.001) {
                Location away = at.clone().add(delta.normalize().multiply(3));
                if (away.isChunkLoaded() && away.distance(home) <= spec.leash()) navigate(away, speed, tick);
                else stop();
            } else stop();
            return true;
        }
        stop();
        double distance = mob.getLocation().distance(target.getLocation());
        if (last.action() == Brain.Action.MELEE && distance <= spec.reach() && tick >= nextAttack) {
            nextAttack = tick + spec.attackTicks();
            attacks++;
            mob.swingMainHand();
            target.damage(spec.damage(), mob);
        } else if (last.action() == Brain.Action.CAST && distance <= current.skillRange() && ready) {
            nextCast = tick + 10;
            casts++;
            var admission = switch (current.target()) {
                case "point" -> skills.castAtTracked(id(), target.getLocation(), current.skill(), current.skillLevel());
                case "self" -> skills.castTracked(id(), null, current.skill(), current.skillLevel());
                default -> skills.castTracked(id(), target.getUniqueId(), current.skill(), current.skillLevel());
            };
            ticket = admission.ticket();
            castResult = admission.result();
            if (castResult.equals("ERROR")) nextCast = Long.MAX_VALUE;
        }
        return true;
    }
}
