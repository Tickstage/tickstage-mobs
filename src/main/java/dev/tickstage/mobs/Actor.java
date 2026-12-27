package dev.tickstage.mobs;

import dev.tickstage.mobs.ai.Brain;
import dev.tickstage.mobs.ai.Patrol;
import dev.tickstage.mobs.ai.CombatControl;
import dev.tickstage.mobs.ai.LiveTuning;
import dev.tickstage.mobs.ai.PhaseMachine;
import dev.tickstage.mobs.ai.SkillPlanner;
import dev.tickstage.mobs.ai.SquadBoard;
import org.bukkit.boss.*;
import dev.tickstage.mobs.config.*;
import dev.tickstage.mobs.skill.SkillBridge;
import dev.tickstage.mobs.skill.TemplateSkills;
import org.bukkit.*;
import org.bukkit.entity.*;
import java.util.*;

final class Actor {
    final Mob mob;
    final CombatControl control = new CombatControl();
    private final Patrol patrol = new Patrol();
    final Appearance appearance;
    private final CombatFacing facing;
    final Memory memory = new Memory();
    final MobTemplate spec;
    final MobsApi.Traits traits;
    private final String displayName;
    final String spawner;
    final Brain brain;
    final Reaction reaction;
    final CombatFeedback feedback;
    final EventRules triggers;
    private long triggerEpoch;
    private boolean triggered, triggerBlocked;
    private Object triggerService, triggerSnapshot;
    private String skillProblem;
    final dev.tickstage.mobs.reward.Contribution contribution;
    final Encounter encounterGroup;
    boolean enraged, phaseSummon;
    final Location home;
    private final SkillBridge skills;
    private final SquadBoard board;
    private final dev.tickstage.mobs.ai.Summons summons;
    private final Map<UUID, Actor> actors;
    private UUID focus;
    private long flankUntil;
    private Brain.Decision last;
    private long nextAttack, nextCast, returnSince, encounter, engagedAt;
    private final Navigation navigation;
    private Location lastSeen;
    private final PhaseMachine phases;
    private final BossBar bar;
    private final LinkHudBridge hud;
    private final float[] markers;
    private final Map<Player, LinkHudBridge.Status> modViewers = new HashMap<>();
    private final SkillPlanner planner = new SkillPlanner();
    private SkillBridge.Ticket ticket;
    private SkillRule selected;
    private CastSpec pending;
    private boolean reactiveCast;
    private long submitted, pausedReturn = -1;
    private long generation, breaks, immuneUntil;
    private BreakWindow breakWindow;
    private int castFailures;
    private long lastBreak = -1, staggerUntil = -1;
    private final List<SkillBridge.Ticket> residual = new ArrayList<>();
    long releases;
    private String lastRelease = "-", lastAttempt = "-";
    private String castResult = "-";
    final dev.tickstage.mobs.ai.Cadence cadence;
    final int lane;
    private boolean previouslyNear;
    long attacks, casts;

    Actor(Mob mob, MobTemplate spec, String spawner, SkillBridge skills, MobsApi.Traits traits, SquadBoard board, dev.tickstage.mobs.model.ModelBridge models, Encounter group, dev.tickstage.mobs.ai.Summons summons, Map<UUID, Actor> actors, long firstTick, LinkHudBridge hud) {
        this.hud = hud;
        markers = spec.bossBar() ? LinkHudBridge.markers(spec.phases()) : null;
        cadence = new dev.tickstage.mobs.ai.Cadence(firstTick);
        lane = (int)(firstTick % 5);
        encounterGroup = group;
        contribution = group == null ? new dev.tickstage.mobs.reward.Contribution() : group.contribution;
        this.mob = mob;
        this.spec = spec;
        this.traits = traits;
        displayName = display(spec.name(), traits);
        this.spawner = spawner;
        this.skills = skills;
        this.board = board;
        this.summons = summons;
        this.actors = actors;
        home = mob.getLocation();
        navigation = spec.movement().mode().equals("ground")
                ? new GroundNavigation(mob, home, spec) : new SpatialNavigation(mob, home, spec);
        phases = new PhaseMachine(spec.phases());
        bar = spec.bossBar() ? Bukkit.createBossBar(displayName, BarColor.RED, BarStyle.SOLID) : null;
        reaction = new Reaction(spec.behavior());
        triggers = spec.rules().isEmpty() ? null : new EventRules(spec.rules());
        feedback = spec.phases().stream().anyMatch(p -> !p.fx().isEmpty()) || !spec.combat().cues().isEmpty()
                ? new CombatFeedback() : null;
        appearance = new Appearance(spec.model(), mob, models, navigation instanceof GroundNavigation);
        facing = spec.model() != null && spec.model().provider().equals("tickstage") ? new CombatFacing() : null;
        brain = new Brain(spec.threatDecay());
    }

    private void applyScale() {
        var scale = mob.getAttribute(org.bukkit.attribute.Attribute.SCALE);
        if (scale != null && spec.phases().stream().anyMatch(p -> p.scale() != 1))
            scale.setBaseValue(phases.current().scale());
    }

    boolean control(String kind, int ticks, long now) {
        if ("clear".equals(kind)) control.clear();
        else if (!control.apply(kind, ticks, now)) return false;
        if (control.active("stun", now) || control.active("root", now)) stop();
        if (control.active("stun", now) || control.active("silence", now)) {
            pollCast(now);
            if (ticket != null && pending != null) {
                generation++;
                skills.interruptCast(ticket);
            }
        }
        cadence.wake(now);
        return true;
    }

    void onPlayerStrike(long tick, double damage, boolean melee) {
        if (!(pending instanceof SkillRule rule)) return;
        int stagger = rule.staggerTicks();
        if (stagger == 0 || tick < immuneUntil || breakWindow == null || ticket == null
                || control.active("unstoppable", tick) || !allowed(generation)) return;
        double remaining = mob.getHealth() - damage;
        int next = phases.index() + 1;
        if (remaining <= 0 || next < spec.phases().size() && remaining <= spec.phases().get(next).threshold() * traits.maxHealth())
            return;
        var current = ticket;
        var status = skills.status(current);
        if (!breakWindow.hit(status, damage, melee, rule.breakDamage()) || !skills.interruptCast(current)
                || ticket != current) return;
        breakWindow = null;
        generation++;
        breaks++;
        lastBreak = tick;
        staggerUntil = tick + stagger;
        immuneUntil = staggerUntil + rule.breakImmunityTicks();
        control.apply("stun", stagger, tick);
        nextCast = tick + stagger;
        stop();
        cadence.wake(tick);
        pollCast(tick);
        mob.getWorld().spawnParticle(Particle.CRIT, mob.getEyeLocation(), 18, .4, .3, .4, .12);
    }

    int stacks(UUID target, String status) {
        return skills.stacks(id(), target, status);
    }

    Actor nearestSummon(String template, double range) {
        Actor nearest = null;
        double best = range * range;
        Location at = mob.getLocation();
        for (var id : summons.children(id())) {
            var child = actors.get(id);
            if (child == null || !child.spec.id().equals(template) || child.mob.getWorld() != at.getWorld()
                    || !child.mob.isValid() || child.mob.isDead()) continue;
            double distance = at.distanceSquared(child.mob.getLocation());
            if (distance <= best) {
                nearest = child;
                best = distance;
            }
        }
        return nearest;
    }

    private static double fraction(Entity target) {
        if (!(target instanceof LivingEntity entity)) return Double.NaN;
        var max = entity.getAttribute(org.bukkit.attribute.Attribute.MAX_HEALTH);
        return max == null || max.getValue() <= 0 ? Double.NaN : entity.getHealth() / max.getValue();
    }

    double multiplier(String event, Entity other, long tick) {
        var combat = spec.combat();
        if (combat.modifiers().isEmpty()) return 1;
        String kind = other instanceof Player ? "player" : other instanceof LivingEntity ? "mob" : "environment";
        return combat.multiplier(event, kind, field -> fact(field, other == null ? null : other.getUniqueId(), tick));
    }

    private Runnable phaseStop;
    private void stopTimeline() {
        if (phaseStop!=null) {
            try { phaseStop.run(); }
            catch (RuntimeException | LinkageError ignored) {}
            phaseStop=null;
        }
    }
    private void playPhase() {
        stopTimeline();
        phaseStop=hud.play(phases.current().timeline(),mob,false);
    }
    void victory(Extensions hooks) {
        if (brain.state()!=Brain.State.COMBAT || phases.current().victoryTimeline().isEmpty()) return;
        for (var p:mob.getLocation().getNearbyPlayers(spec.leash())) if (participant(p,hooks))
            hud.play(phases.current().victoryTimeline(),p,true);
    }

    void stopEffects() {
        stopTimeline();
        triggerEpoch++;
        triggered = triggerBlocked = false;
        triggerService = triggerSnapshot = null;
        if (triggers != null) triggers.reset();
        if (feedback != null) feedback.clear();
    }

    boolean blocked() { return skillProblem != null || triggerBlocked; }

    void skillProblem(String problem) {
        if (Objects.equals(problem, skillProblem) || !mob.isValid() || mob.isDead()) return;
        skillProblem = problem;
        resetPlan();
        if (problem != null) {
            stop();
            if (feedback != null) feedback.clear();
            if (triggers != null && triggers.usesSkills) {
                triggerEpoch++;
                triggerSnapshot = null;
                triggers.invalidate();
                skills.resetEncounter(id());
            }
        }
    }

    void refreshRules(TemplateSkills watch) {
        if (triggers == null || !triggers.usesSkills || skillProblem != null) return;
        if (triggerSnapshot == watch.snapshot()) return;
        triggerSnapshot = watch.snapshot();
        Object service = watch.service();
        if (service != triggerService) {
            if (triggerService != null) triggers.invalidate();
            triggerService = service;
            triggerEpoch++;
        }
        boolean ready = triggers.refresh(watch::revision) && watch.triggersReady();
        if (!ready && !triggerBlocked) {
            triggers.clearPending();
            revoke();
            stop();
            if (feedback != null) feedback.clear();
        }
        triggerBlocked = !ready;
    }

    void hitBy(Player player, double damage, Extensions hooks) {
        if (triggers != null && !blocked() && participant(player, hooks))
            triggers.signal(new EventRules.Signal("damaged", player.getUniqueId(), damage,
                    player.getLocation().distance(mob.getLocation())));
    }

    private void signal(String event) {
        reaction.signal(event);
        if (triggers != null && !blocked()) triggers.signal(new EventRules.Signal(event));
    }

    private double fact(String field, UUID target, long tick) {
        if (field.equals("health")) return Math.min(1, mob.getHealth() / traits.maxHealth());
        if (field.equals("targetHealth")) return target == null ? Double.NaN : fraction(Bukkit.getEntity(target));
        if (field.equals("threat")) return target == null ? Double.NaN : brain.threat(target);
        if (field.equals("distance")) {
            Entity other = target == null ? null : Bukkit.getEntity(target);
            return other == null || other.getWorld() != mob.getWorld() ? Double.NaN : other.getLocation().distance(mob.getLocation());
        }
        if (field.startsWith("summonDistance.")) {
            Actor child = nearestSummon(field.substring("summonDistance.".length()), Double.POSITIVE_INFINITY);
            return child == null ? Double.NaN : child.mob.getLocation().distance(mob.getLocation());
        }
        if (field.equals("summonCount")) return summons.children(id()).size();
        if (field.equals("ownerDistance")) {
            UUID owner = summons.owner(id());
            Entity source = owner == null ? null : Bukkit.getEntity(owner);
            return source == null || source.getWorld() != mob.getWorld()
                    ? Double.NaN : source.getLocation().distance(mob.getLocation());
        }
        if (field.equals("phaseIndex")) return phases.index();
        if (field.equals("combatTicks")) return Math.max(0, tick - engagedAt);
        if (field.startsWith("targetStacks.")) {
            int count = target == null ? -1 : stacks(target, field.substring("targetStacks.".length()));
            return count < 0 ? Double.NaN : count;
        }
        return memory.read(field);
    }

    private void runRules(long tick, Extensions hooks) {
        if (triggers == null || blocked()) return;
        if (brain.state() == Brain.State.COMBAT) triggered = true;
        if (!triggered) {
            triggers.clearPending();
            return;
        }
        UUID focus = brain.target();
        triggers.run(tick, memory, field -> fact(field, focus, tick),
                (trigger, attacker) -> dispatch(trigger, attacker, tick, hooks));
    }

    private UUID select(EventRule.Selection selector, double reach, Extensions hooks, long tick) {
        var ranking = new TargetRanking(selector);
        var at = mob.getLocation();
        double radius = Math.min(reach, selector.range());
        for (var player : at.getNearbyPlayers(radius)) {
            double distance = at.distance(player.getLocation());
            if (distance > radius || distance < selector.minRange() || !participant(player, hooks)) continue;
            UUID id = player.getUniqueId();
            if (!dev.tickstage.mobs.ai.BehaviorTree.matches(selector.filters(), field -> fact(field, id, tick))
                    || !mob.hasLineOfSight(player)) continue;
            ranking.offer(id, distance, fraction(player), brain.threat(id));
        }
        return ranking.selected();
    }

    private String dispatch(EventRule.Trigger trigger, UUID attacker, long tick, Extensions hooks) {
        if (trigger.directed()) {
            if (ticket != null || control.pending() != null) return "BUSY";
            if (control.active("stun", tick) || control.active("silence", tick)) return "CONTROLLED";
            if (control.recovering(tick)) return "RECOVERING";
            if (!allowed(generation)) return "INVALID_TARGET";
            var rule = skills.aimedRule(trigger);
            if (rule == null) return "UNAVAILABLE";
            UUID victim = switch (trigger.target()) {
                case "participant" -> select(trigger.selection(), rule.range(), hooks, tick);
                case "attacker" -> attacker;
                default -> brain.target();
            };
            if (victim == null) return "INVALID_TARGET";
            if (!(Bukkit.getEntity(victim) instanceof LivingEntity target)
                    || (target instanceof Player player ? !participant(player, hooks) : !hostile(actors.get(victim)))
                    || target.getLocation().distanceSquared(mob.getLocation()) > rule.range() * rule.range()
                    || !mob.hasLineOfSight(target)) return "INVALID_TARGET";
            return cast(rule, target, tick, hooks);
        }
        long epoch = triggerEpoch;
        Location at = trigger.target().equals("home") ? home.clone().add(trigger.x(), 0, trigger.z()) : null;
        return skills.trigger(id(), at, trigger, () -> epoch == triggerEpoch && mob.isValid()
                && !mob.isDead() && mob.getWorld() == home.getWorld() && triggered && !blocked(),
                uuid -> participant(Bukkit.getPlayer(uuid), hooks));
    }

    boolean needsEffects() {
        return feedback != null || triggers != null || facing != null && (facing.active() || appearance.walking());
    }

    void effects(long tick, Extensions hooks) {
        if (blocked() || !mob.isValid() || mob.isDead() || mob.getWorld() != home.getWorld()) return;
        runRules(tick, hooks);
        appearance.motion(tick);
        if (facing != null && !control.active("stun", tick)) facing.update(mob);
        if (feedback != null) feedback.update(this, tick, hooks, pending == null ? "" : pending.id(),
                pending == null || ticket == null ? 0 : ticket.windupTicks(), submitted, lastBreak, staggerUntil);
    }

    private void strike(LivingEntity target, long tick) {
        nextAttack = tick + spec.attackTicks();
        control.recover(tick, spec.combat().recoveryTicks());
        attacks++;
        appearance.cue("melee");
        mob.swingMainHand();
        double multiplier = multiplier("melee", target, tick);
        target.damage(traits.meleeDamage() * multiplier * (enraged ? spec.boss().enrageDamage() : 1), mob);
    }

    static String display(String pattern, MobsApi.Traits traits) {
        return pattern.replace("{level}", Integer.toString(traits.level()))
                .replace("{elite}", traits.elite() ? "★" : "");
    }

    boolean ready(long tick, List<Location> players) {
        if (cadence.due(tick)) return true;
        if (tick % 5 != lane || cadence.tier() == dev.tickstage.mobs.ai.Cadence.Tier.ACTIVE) return false;
        boolean near = nearby(players, spec.sight());
        if (near && !previouslyNear) cadence.wake(tick);
        previouslyNear = near;
        return cadence.due(tick);
    }

    private boolean nearby(List<Location> players, double radius) {
        if (players.isEmpty()) return false;
        var at = mob.getLocation();
        for (var point : players)
            if (at.getWorld() == point.getWorld() && at.distanceSquared(point) <= radius * radius) return true;
        return false;
    }

    void schedule(long tick, List<Location> players) {
        var policy = spec.cadence();
        boolean active = brain.state() != Brain.State.IDLE || ticket != null
                || (!spec.awareness().patrol().isEmpty() && !spec.movement().mode().equals("ground"))
                || encounterGroup != null && encounterGroup.fight.active();
        previouslyNear = !active && nearby(players, spec.sight());
        cadence.schedule(tick, active, previouslyNear || (!active && nearby(players, policy.sleepRadius())),
                policy.idleTicks(), policy.sleepTicks());
    }

    String describe() { return snapshot() + " tier=" + cadence.tier() + " " + traits + appearance.trace() + (encounterGroup == null ? "" :
                " pool=" + encounterGroup.key.group() + " room=" + encounterGroup.key.room() + " shield=" + mob.getAbsorptionAmount()
                        + " enraged=" + enraged + " members=" + encounterGroup.fight.members().size()); }

    int phaseIndex() { return phases.index(); }

    UUID id() { return mob.getUniqueId(); }
    MobsApi.Snapshot snapshot() {
        return new MobsApi.Snapshot(id(), spec.id(), brain.state().name(), phases.current().id(),
                brain.target(), mob.getHealth(), encounter, last == null ? "-" : last.action().name(), castResult);
    }

    private Map<String, Double> variables() {
        Map<String, Double> values = new TreeMap<>();
        for (var scope : MobsApi.Scope.values()) {
            String prefix = scope.name().toLowerCase(Locale.ROOT) + ".";
            memory.snapshot(scope).forEach((k, v) -> values.put(prefix + k, v));
        }
        return values;
    }

    final LiveTuning tuning = new LiveTuning();

    String routine() { return reaction.routine(); }

    String trace(long tick) {
        return describe() + (skillProblem == null ? "" : " skillBlocked=" + skillProblem) + (triggers == null ? "" : " triggerBlocked=" + triggerBlocked + triggers.trace()) + " breaks=" + breaks + " breakDamage=" + (breakWindow == null ? 0 : breakWindow.damage())
                + " immuneUntil=" + immuneUntil + " lastBreak=" + lastBreak + " staggerUntil=" + staggerUntil + " control=" + control.describe(tick) + " windup=" + (control.pending() != null)
                + " recovery=" + control.recovering(tick) + " tuning=" + tuning.describe(tick) + (spec.squad() == null ? "" : " squad=" + spec.squad().id() + " role="
                + spec.squad().role() + " focus=" + focus + " directed=" + brain.directed()) + reaction.trace() + " variables=" + variables() + " scores=" + (last == null ? "[]" : last.trace()) + " threat=" + brain.threat()
                + navigation.trace() + " attacks=" + attacks + " casts=" + casts
                + " lastAttempt=" + lastAttempt + " releases=" + releases + " lastRelease=" + lastRelease
                + " pool=" + planner.trace() + " shares=" + contribution.shares();
    }

    static boolean eligible(Player p) {
        return p != null && p.isOnline() && !p.isDead() && !p.isInvulnerable()
                && (p.getGameMode() == GameMode.SURVIVAL || p.getGameMode() == GameMode.ADVENTURE);
    }

    boolean participant(Player player, Extensions hooks) {
        return spec.awareness().players() && eligible(player) && player.getWorld() == home.getWorld()
                && player.getLocation().distanceSquared(home) <= spec.leash() * spec.leash()
                && hooks.combatAllowed(spec, player);
    }

    boolean returnHome() {
        Location spot = SpawnArea.returnSpot(this);
        if (spot == null) return false;
        stop();
        return mob.teleport(spot);
    }

    void reset() {
        if (encounterGroup == null) contribution.clear();
        enraged = false;
        control.clear();
        immuneUntil = 0;
        patrol.reset();
        brain.reset();
        last = null;
        stop();
        restore();
    }

    private void restore() {
        board.remove(id());
        focus = null;
        flankUntil = 0;
        memory.endCombat();
        reaction.reset();
        phases.reset();
        applyScale();
        if (bar != null) hide();
        resetPlan();
        stopEffects();
        skills.resetEncounter(id());
        nextAttack = nextCast = 0;
        lastSeen = null;
        mob.setHealth(traits.maxHealth());
        if (spec.boss() != null) mob.setAbsorptionAmount(spec.boss().shield());
    }

    void hide() {
        if (bar != null) bar.removeAll();
        hideMod(modViewers.keySet());
        modViewers.clear();
    }

    private void hideMod(Collection<Player> players) {
        if (bar == null) hud.hidePlate(id(), players);
        else hud.hide(id(), players);
    }

    void forget(Player player) {
        if (modViewers.containsKey(player)) {
            hideMod(List.of(player));
            modViewers.remove(player);
        }
        if (bar != null && bar.getPlayers().contains(player)) bar.removePlayer(player);
    }

    void refreshBar() {
        if (!mob.isValid() || mob.isDead()) {
            hide();
            return;
        }
        // Link may have reset its client-side widgets while retaining the same player.
        modViewers.replaceAll((player, previous) -> null);
        if (bar == null) updatePlate();
        else if (brain.state() == Brain.State.COMBAT) updateBar(mob.getLocation());
    }

    void updatePlate() {
        if (bar != null) return;
        if (!hud.supportsPlates() || !mob.isValid() || mob.isDead()) {
            if (!modViewers.isEmpty()) hide();
            return;
        }
        updateBar(mob.getLocation());
    }

    private void updateBar(Location at) {
        boolean plate = bar == null;
        String subtitle = plate ? "" : phases.current().id() + (enraged ? " · 狂暴" : "");
        double maxShield = spec.boss() == null ? 0 : spec.boss().shield();
        double absorption = mob.getAbsorptionAmount();
        if (plate && absorption > 0 && maxShield <= 0) {
            var attr = mob.getAttribute(org.bukkit.attribute.Attribute.MAX_ABSORPTION);
            maxShield = attr == null || attr.getValue() <= 0 ? traits.maxHealth() : attr.getValue();
        }
        var status = LinkHudBridge.Status.of(subtitle, mob.getHealth(), traits.maxHealth(),
                absorption, maxShield, plate ? mob.getHeight() : 0);
        Set<Player> viewers = new HashSet<>(at.getNearbyPlayers(plate ? 32 : spec.leash()));
        if (plate) viewers.removeIf(p -> p.getLocation().distanceSquared(at) > 32 * 32 || !p.canSee(mob));
        Set<Player> vanilla = plate ? Set.of() : new HashSet<>(bar.getPlayers());
        if (!plate) {
            bar.setTitle(displayName + " · " + subtitle);
            bar.setProgress(status.hp());
            for (Player previous : vanilla) if (!viewers.contains(previous)) bar.removePlayer(previous);
        }
        for (Player previous : List.copyOf(modViewers.keySet()))
            if (!viewers.contains(previous)) forget(previous);
        for (Player player : viewers) {
            if (plate ? hud.canRenderPlate(player) : hud.canRenderHud(player)) {
                if (!plate && vanilla.remove(player)) bar.removePlayer(player);
                if (status.equals(modViewers.get(player))) continue;
                if (plate ? hud.showPlate(id(), player, displayName, status)
                          : hud.show(id(), player, displayName, status, markers)) {
                    modViewers.put(player, status);
                    continue;
                }
            }
            if (modViewers.containsKey(player)) forget(player);
            if (!plate && !vanilla.contains(player)) bar.addPlayer(player);
        }
    }

    private void stop() {
        navigation.stop();
    }

    void revoke() {
        generation++;
        if (facing != null) facing.clear();
        appearance.preparing(false);
        if (ticket != null) skills.clearCast(ticket);
        for (var prior : residual) skills.clearCast(prior);
        residual.clear();
        breakWindow = null;
        ticket = null;
        pending = null;
    }

    private boolean allowed(long epoch) {
        if (blocked() || epoch != generation || !mob.isValid() || mob.isDead() || brain.state() != Brain.State.COMBAT
                || mob.getWorld() != home.getWorld() || mob.getLocation().distanceSquared(home) > spec.leash() * spec.leash())
            return false;
        int next = phases.index() + 1;
        return next >= spec.phases().size() || mob.getHealth() > spec.phases().get(next).threshold() * traits.maxHealth();
    }

    private void resetPlan() {
        control.interrupt();
        revoke();
        planner.reset();
        selected = null;
        lastAttempt = lastRelease = castResult = "-";
        nextCast = 0;
        castFailures = 0;
    }

    private void deferCast(long tick) {
        nextCast = tick + Math.min(100, 10 << Math.min(4, ++castFailures));
    }

    private void pollCast(long tick) {
        if (ticket == null) return;
        var status = skills.status(ticket);
        if (status == null) {
            castResult = "UNKNOWN";
            revoke();
            deferCast(tick);
            return;
        }
        appearance.preparing(ticket.animation() == null && pending != null && status.releasedAt() < 0 && !status.finished()
                && "PREPARING".equals(status.phase()));
        if (pending != null && status.releasedAt() >= 0) {
            planner.released(pending, ticket.releaseTick(submitted, tick, status));
            lastRelease = pending.id();
            castFailures = 0;
            releases++;
            // A keyed skill owns its clip from admission through recovery.
            if (ticket.animation() == null) appearance.cue("cast");
            if (feedback != null) feedback.release(pending.id());
            if (reactiveCast) reaction.signal("released");
            else signal("released");
            pending = null;
            breakWindow = null;
        }
        castResult = status.phase();
        if (status.finished()) {
            castResult += "/" + status.result();
            breakWindow = null;
            if (!status.drained()) residual.add(ticket);
            if (facing != null) facing.clear();
            ticket = null;
            pending = null;
        }
    }

    private boolean hostile(Actor other) {
        return other != null && other != this && other.mob.getWorld() == mob.getWorld()
                && (encounterGroup == null || other.encounterGroup != encounterGroup)
                && spec.awareness().enemies().contains(other.spec.faction())
                && other.mob.isValid() && !other.mob.isDead() && !other.mob.isInvulnerable();
    }

    private void observe(Location at, LivingEntity candidate, List<Brain.Seen> observed) {
        Location point = candidate.getLocation();
        double distance = at.distance(point);
        if (distance > spec.leash()) return;
        var senses = spec.awareness();
        UUID key = candidate.getUniqueId();
        if (!key.equals(brain.target()) && !Patrol.detects(at.getYaw(), point.getX() - at.getX(),
                point.getZ() - at.getZ(), distance, senses.fov(), senses.hearing())) return;
        observed.add(new Brain.Seen(key, distance, mob.hasLineOfSight(candidate)));
    }

    private void patrol(Location at, long tick, double speed) {
        var route = spec.awareness().patrol();
        var point = route.get(patrol.index());
        boolean reached = at.distanceSquared(home.clone().add(point.x(), 0, point.z())) <= 1.5;
        int index = patrol.step(tick, route.size(), reached, spec.awareness().pauseTicks());
        if (index < 0) {
            stop();
            return;
        }
        point = route.get(index);
        Location destination = home.clone().add(point.x(), 0, point.z());
        if (destination.isChunkLoaded() && destination.getWorld().getWorldBorder().isInside(destination))
            navigation.toward("PATROL", destination, speed, tick);
        else stop();
    }

    boolean step(long tick, Extensions hooks) {
        if (!mob.isValid() || mob.isDead() || mob.getWorld() != home.getWorld()) return false;
        Location at = mob.getLocation();
        var before = brain.state();
        if ((encounterGroup != null || before != Brain.State.RETURNING) && phases.update(mob.getHealth(), traits.maxHealth())) {
            applyScale();
            memory.nextPhase();
            if (before==Brain.State.COMBAT) playPhase();
            appearance.cue("phaseChange");
            signal("phaseChange");
            resetPlan();
        }
        pollCast(tick);
        residual.removeIf(prior -> {
            var status = skills.status(prior);
            return status == null || status.drained();
        });
        boolean stunned = blocked() || control.active("stun", tick);
        boolean rooted = control.active("root", tick);
        boolean busy = stunned || control.pending() != null || control.recovering(tick);
        var current = phases.current();
        double range = 0;
        for (var rule : current.skills()) range = Math.max(range, rule.range());
        selected = null;
        List<Brain.Seen> observed = new ArrayList<>();
        if (before != Brain.State.RETURNING) {
            var awareness = spec.awareness();
            if (awareness.players() && !spec.faction().equals("player_ally")) {
                for (Player p : at.getNearbyPlayers(spec.leash())) {
                    if (encounterGroup != null ? participant(p, hooks) : eligible(p) && hooks.combatAllowed(spec, p))
                        observe(at, p, observed);
                }
            }
            if (!awareness.enemies().isEmpty()) {
                for (var other : actors.values())
                    if (hostile(other)) observe(at, other.mob, observed);
            }
        }
        var policy = new Brain.Policy(spec.sight(), spec.leash(), spec.loseSightTicks(), spec.reach(),
                spec.keepDistance(), range, !busy && ticket == null && tick >= nextAttack, false, spec.threatDecay(), spec.switchRatio());
        Squad squad = spec.squad();
        boolean leader = squad != null && squad.role().equals("leader");
        UUID previousFocus = focus;
        focus = null;
        if (squad != null && !leader && !observed.isEmpty()) {
            var visibleTargets = new HashSet<UUID>();
            for (var seen : observed)
                if (seen.visible() && seen.distance() <= spec.sight()) visibleTargets.add(seen.id());
            focus = board.focus(tick, at.getWorld().getUID(), spec.faction(), squad.id(),
                    at.getX(), at.getY(), at.getZ(), squad.radius(), visibleTargets);
        }
        if (!spec.awareness().selector().equals("default")) {
            var selector = spec.awareness().selector();
            var ranking = new TargetRanking(new EventRule.Selection(selector,1,0,spec.sight(),List.of()));
            for (var seen : observed) if (seen.visible()) {
                var other = actors.get(seen.id());
                ranking.offer(seen.id(),seen.distance(),0,brain.threat(seen.id()),other != null && other.spec.bossBar());
            }
            focus = ranking.selected();
        }
        UUID previousTarget = brain.target();
        var weights = tuning.apply(current.weights(), tick);
        last = brain.step(tick, at.distance(home), observed, policy, weights, seen -> {
            if (busy || control.active("silence", tick) || ticket != null || tick < nextCast || current.skills().isEmpty() || weights.cast() == 0)
                return false;
            selected = planner.select(tick, seen.distance(), Math.min(1, mob.getHealth() / traits.maxHealth()),
                    current.skills(), skill -> skills.cooldownRemaining(id(), skill), field -> fact(field, seen.id(), tick));
            return selected != null;
        }, focus, squad != null && squad.role().equals("guard"));
        var state = brain.state();
        if (leader) {
            if (state != Brain.State.COMBAT) board.remove(id());
            else for (var seen : observed) {
                if (seen.visible() && seen.id().equals(last.target())) {
                    board.publish(tick, at.getWorld().getUID(), spec.faction(), squad.id(), id(), seen.id(),
                            at.getX(), at.getY(), at.getZ(), squad.ttlTicks());
                    break;
                }
            }
        }
        if (brain.directed() && !Objects.equals(previousFocus, focus)) flankUntil = tick + 20;
        if (before != state) {
            stop();
            engagedAt = tick;
            if (state == Brain.State.COMBAT) {
                encounter++;
                if (encounterGroup != null) encounterGroup.fight.engage(tick);
                reaction.signal("engage");
                playPhase();
            }
            if (before == Brain.State.COMBAT) {
                stopTimeline();
                if (encounterGroup == null) {
                    contribution.clear();
                    stopEffects();
                    if (triggers != null && triggers.usesSkills) skills.resetEncounter(id());
                    memory.endCombat();
                    reaction.reset();
                    resetPlan();
                } else {
                    control.interrupt();
                    revoke();
                    reaction.skip();
                }
                if (bar != null) hide();
            }
            pausedReturn = -1;
            if (state == Brain.State.RETURNING) returnSince = tick;
            if (state == Brain.State.IDLE && encounterGroup == null) restore();
        }
        if (last.target() != null && !Objects.equals(previousTarget, last.target())) signal("targetChange");
        runRules(tick, hooks);
        boolean explicitWait = false;
        if (spec.behavior() != null && state == Brain.State.COMBAT && last.target() != null) {
            var original = last;
            boolean evaluated = false;
            for (var seen : observed) {
                if (seen.visible() && seen.id().equals(original.target())) {
                    evaluated = true;
                    last = reaction.apply(original, Math.min(1, mob.getHealth() / traits.maxHealth()),
                            seen.distance(), tick - engagedAt, memory, tick, !busy && ticket == null);
                    explicitWait = last != original && last.action() == Brain.Action.WAIT;
                    break;
                }
            }
            if (!evaluated) reaction.skip();
        } else reaction.skip();
        enraged = encounterGroup != null && encounterGroup.fight.enraged(tick, spec.boss().enrageTicks());
        double speed = spec.speed() * current.speedMultiplier() * (enraged ? spec.boss().enrageSpeed() : 1);
        if (facing != null && ticket == null && control.pending() == null && !control.recovering(tick))
            facing.clear();
        if (state == Brain.State.RETURNING) {
            if (stunned || rooted || control.recovering(tick)) {
                if (pausedReturn < 0) pausedReturn = tick;
                stop();
                return true;
            }
            if (pausedReturn >= 0) {
                returnSince += tick - pausedReturn;
                pausedReturn = -1;
            }
            if (tick - returnSince > 400 || !home.isChunkLoaded()) {
                if (encounterGroup == null) return false;
                stop();
                if (home.isChunkLoaded() && returnHome()) brain.reset();
                returnSince = tick;
                return true;
            }
            navigation.toward("HOME", home, spec.speed(), tick);
            return true;
        }
        if (bar != null && state == Brain.State.COMBAT) updateBar(at);
        if (stunned || control.recovering(tick) || (rooted && state == Brain.State.IDLE)) {
            stop();
            return true;
        }
        if (state == Brain.State.IDLE && !spec.awareness().patrol().isEmpty()) {
            patrol(at, tick, speed);
            return true;
        }
        if (state != Brain.State.IDLE) patrol.reset();
        var rival = last.target() == null ? null : actors.get(last.target());
        LivingEntity target = last.target() == null ? null :
                rival == null ? Bukkit.getPlayer(last.target()) : rival.mob;
        if (!Objects.equals(previousTarget, last.target())) {
            stop();
            lastSeen = null;
            control.interrupt();
        }
        if (target == null || target.getWorld() != mob.getWorld() ||
                (target instanceof Player player ? !eligible(player) || !hooks.combatAllowed(spec, player) : !hostile(rival))) {
            control.interrupt();
            stop();
            return true;
        }
        boolean visible = false;
        for (var seen : observed) {
            if (seen.id().equals(last.target())) {
                visible = seen.visible();
                break;
            }
        }
        if (visible && (control.pending() != null || last.action() == Brain.Action.MELEE || last.action() == Brain.Action.CAST))
            visible = mob.hasLineOfSight(target);
        if (visible) lastSeen = target.getLocation();
        if (control.pending() != null) {
            stop();
            if (!visible || !control.pending().equals(target.getUniqueId())) control.interrupt();
            else if (control.due(tick)) {
                control.interrupt();
                if (at.distance(lastSeen) <= spec.reach()) strike(target, tick);
            }
            return true;
        }
        if (rooted && (!visible || (last.action() != Brain.Action.MELEE && last.action() != Brain.Action.CAST))) {
            stop();
            return true;
        }
        if (ticket != null || explicitWait || reactiveCast && submitted == tick) {
            stop();
            return true;
        }
        if (!visible) {
            if (spec.movement().investigate() && lastSeen != null && lastSeen.isChunkLoaded()
                    && lastSeen.distance(home) <= spec.leash() && at.distanceSquared(lastSeen) > 2.25) {
                navigation.toward("INVESTIGATE", lastSeen, speed, tick);
            } else stop();
            return true;
        }
        if (facing == null) mob.lookAt(target, 90, 60);
        else facing.track(target);
        double distance = at.distance(lastSeen);
        double radius = spec.movement().strafeRadius();
        boolean orbit = !rooted && radius > 0 && range > 0 && weights.cast() > 0
                && distance <= Math.min(range, radius + 3) && distance >= spec.keepDistance();
        if (last.action() == Brain.Action.RETREAT || (orbit && (last.action() == Brain.Action.WAIT
                || last.action() == Brain.Action.APPROACH))) {
            boolean clockwise = ((tick - engagedAt) / spec.movement().switchTicks()) % 2 == 0;
            navigation.maneuver(at, lastSeen, last.action() == Brain.Action.RETREAT, clockwise, speed, tick);
            return true;
        }
        if (last.action() == Brain.Action.APPROACH && brain.directed() && tick < flankUntil
                && squad != null && squad.role().equals("flank") && distance > spec.reach() + 1) {
            navigation.flank(at, lastSeen, (id().getLeastSignificantBits() & 1) == 0, speed, tick);
            return true;
        }
        if (last.action() == Brain.Action.APPROACH) {
            navigation.toward("APPROACH", lastSeen, speed, tick);
            return true;
        }
        stop();
        if (last.action() == Brain.Action.MELEE && distance <= spec.reach() && tick >= nextAttack) {
            if (spec.combat().windupTicks() == 0) strike(target, tick);
            else {
                control.begin(target.getUniqueId(), tick, spec.combat().windupTicks());
                if (facing != null) facing.lock(at, lastSeen);
                appearance.cue("windup");
                mob.getWorld().spawnParticle(Particle.CRIT, mob.getEyeLocation(), 6, .25, .1, .25, .02);
            }
        } else if (last.action() == Brain.Action.CAST && selected != null
                && distance >= selected.minRange() && distance <= selected.range()) {
            cast(selected, target, tick, hooks);
        }
        return true;
    }

    private String cast(CastSpec rule, LivingEntity target, long tick, Extensions hooks) {
        boolean reactive = rule instanceof CastSpec.Reaction;
        Location at = mob.getLocation();
        submitted = tick;
        if (!reactive) nextCast = tick + 10;
        planner.attempted(rule);
        lastAttempt = rule.id();
        Location point = null;
        if (rule.target().equals("point")) {
            point = GroundTarget.project(mob.getEyeLocation(), target.getLocation(), rule.range());
            if (point == null || at.distance(point) > rule.range()) {
                castResult = "INVALID_GROUND";
                return castResult;
            }
        }
        if (rule.target().equals("aim")) {
            var direction = target.getEyeLocation().toVector().subtract(mob.getEyeLocation().toVector());
            direction.setY(0);
            if (direction.lengthSquared() < 1e-8) return "INVALID_TARGET";
            mob.setRotation(at.clone().setDirection(direction).getYaw(), 0);
        }
        long epoch = generation;
        java.util.function.BooleanSupplier permit = () -> allowed(epoch);
        java.util.function.Predicate<UUID> recipients = uuid -> {
            Player player = Bukkit.getPlayer(uuid);
            if (player == null) return hostile(actors.get(uuid));
            return reactive || encounterGroup != null ? participant(player, hooks)
                    : eligible(player) && player.getWorld() == mob.getWorld() && hooks.combatAllowed(spec, player);
        };
        casts++;
        var admission = switch (rule.target()) {
            case "point" -> skills.castAtTracked(id(), point, rule.id(), rule.level(), permit, recipients);
            case "self", "aim" -> skills.castTracked(id(), null, rule.id(), rule.level(), permit, recipients);
            default -> skills.castTracked(id(), target.getUniqueId(), rule.id(), rule.level(), permit, recipients);
        };
        ticket = admission.ticket();
        if (!allowed(epoch)) {
            revoke();
            return "REVOKED";
        }
        if (facing != null && ticket != null && ticket.animation() != null)
            facing.lock(at, point != null ? point : target.getLocation());
        castResult = admission.result();
        reactiveCast = reactive;
        pending = ticket == null ? null : rule;
        breakWindow = ticket != null && rule instanceof SkillRule option && option.staggerTicks() > 0 ? new BreakWindow() : null;
        if (!reactive && ticket == null && (castResult.equals("INVALID_TARGET") || castResult.equals("MODEL_UNAVAILABLE"))) deferCast(tick);
        if (ticket == null && (castResult.equals("ERROR") || castResult.equals("UNAVAILABLE"))) {
            generation++;
            deferCast(tick);
        }
        pollCast(tick);
        return admission.result();
    }
}
