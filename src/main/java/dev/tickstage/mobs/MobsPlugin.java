package dev.tickstage.mobs;

import dev.tickstage.mobs.config.*;
import dev.tickstage.mobs.ai.Summons;
import dev.tickstage.mobs.ai.DecisionBudget;
import dev.tickstage.mobs.ai.Brain;
import dev.tickstage.mobs.reward.PityStore;
import dev.tickstage.mobs.ai.SquadBoard;
import dev.tickstage.mobs.model.ModelBridge;
import static dev.tickstage.mobs.MobLifecycleEvent.Kind.*;
import dev.tickstage.mobs.skill.SkillBridge;
import dev.tickstage.mobs.skill.TemplateSkills;
import java.io.*;
import java.util.*;
import java.util.concurrent.ThreadLocalRandom;
import java.util.logging.Level;
import net.kyori.adventure.text.Component;
import org.bukkit.*;
import org.bukkit.attribute.Attribute;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.world.EntitiesUnloadEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

public final class MobsPlugin extends JavaPlugin implements Listener, MobsApi {
    private final ModelBridge models = new ModelBridge();
    private final SquadBoard board = new SquadBoard();
    private final Summons summons = new Summons();
    private final Queue<MobLifecycleEvent> events = new ArrayDeque<>();
    private PulseStats stats = new PulseStats();
    private long picking, creation;
    private final Map<UUID,Actor> actors = new LinkedHashMap<>();
    private final Set<UUID> pendingCleanup = new LinkedHashSet<>();
    private final Map<Encounter.Key, Encounter> fights = new LinkedHashMap<>();
    private final SpawnScheduler spawns = new SpawnScheduler();
    private MobCatalog catalog;
    private SpawnStore store;
    private StateWriter writer;
    private PityStore pity;
    private final Extensions hooks = new Extensions();
    private long awarded, deposits, customItems, rewardFailures;
    private long replacements;
    private SkillBridge skills;
    private LinkHudBridge hud;
    private final Map<String, TemplateSkills> templateSkills = new HashMap<>();
    private Captures captures;
    private long tick, decisions;
    private int lastBatch, peakBatch, waiting;
    private long countStops, timeStops, delayed, maxDelay;
    private final DecisionBudget<Actor> budget = new DecisionBudget<>(Actor::id);
    private final Map<String,Integer> population = new HashMap<>();
    private static final int LIMIT = 512;

    @Override public void onEnable() {
        saveResourceIfAbsent();
        captures = new Captures(this);
        hud = new LinkHudBridge(this, () -> actors.values().forEach(Actor::refreshBar));
        skills = new SkillBridge(getServer().getServicesManager());
        try {
            load(true);
            long start = System.nanoTime();
            SpawnArea.warmUpGroundCheck();
            getLogger().fine("Ground check warmup us=" + (System.nanoTime() - start) / 1000);
            var saved = new SpawnStore(getDataFolder().toPath().resolve("spawn-state.tsv"));
            saved.load(spawns, tick);
            var counters = new PityStore(getDataFolder().toPath().resolve("reward-state.tsv"));
            counters.load();
            store = saved;
            pity = counters;
            writer = new StateWriter(getLogger());
        } catch (Exception e) {
            getLogger().log(Level.SEVERE, "Cannot load templates or persistent state", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getServicesManager().register(MobsApi.class, this, this, ServicePriority.Normal);
        if (getServer().getPluginManager().isPluginEnabled("TickstageSkill")) {
            try { EncounterAdapter.bind(this); }
            catch (LinkageError unavailable) { getLogger().warning("Skill encounter service unavailable"); }
        }
        Objects.requireNonNull(getCommand("tmobs")).setExecutor(new Commands(this));
        getServer().getScheduler().runTaskTimer(this, this::pulse, 1, 1);
    }

    private void saveResourceIfAbsent() {
        if (!new File(getDataFolder(), "mobs.yml").exists()) saveResource("mobs.yml", false);
    }

    String load(boolean apply) throws Exception {
        var next = CatalogFiles.load(new File(getDataFolder(), "mobs.yml"));
        next.validateItems();
        List<String> unavailable = new ArrayList<>();
        var watches = new HashMap<String, TemplateSkills>();
        for (var spec : next.mobs().values()) {
            var watch = new TemplateSkills(spec.phases(), spec.rules());
            if (!watch.empty()) watches.put(spec.id(), watch);
            String error = missing(spec, watch);
            if (error != null) unavailable.add(spec.id() + "/" + error);
        }
        int before = actors.size();
        if (apply) {
            if (catalog != null) for (var actor : List.copyOf(actors.values())) {
                var replacement = next.mobs().get(actor.spec.id());
                if (!Objects.equals(replacement, catalog.mobs().get(actor.spec.id())) || hooks.missing(actor.spec) != null)
                    remove(actor.id());
            }
            templateSkills.clear();
            templateSkills.putAll(watches);
            catalog = next;
            spawns.reload(next.spawns());
            if (!unavailable.isEmpty()) getLogger().warning("Dependencies unavailable for " + unavailable);
        }
        return Commands.catalogReport(apply, next, unavailable) + (apply ? " removed=" + (before - actors.size()) : "");
    }

    private String missing(MobTemplate spec, TemplateSkills watch) {
        if (watch != null) {
            watch.refresh(skills, tick);
            if (watch.problem() != null) return watch.problem();
        }
        return hooks.missing(spec);
    }

    @Override public Set<String> templates() { return catalog.mobs().keySet(); }
    @Override public UUID spawn(String template, Location location) { return create(template, location, null); }

    private final Map<UUID,UUID> guardians = new HashMap<>();

    Actor encounter(Player p,String boss) {
        Actor result = null;
        double nearest = Double.POSITIVE_INFINITY;
        for (var actor : actors.values()) {
            if (!actor.spec.bossBar() || !actor.spec.faction().equals("boss_enemy")
                    || !boss.isEmpty() && !actor.spec.id().equals(boss) || !actor.mob.isValid() || actor.mob.isDead()
                    || actor.brain.state() != Brain.State.COMBAT || !actor.participant(p,hooks)) continue;
            double distance = actor.mob.getLocation().distanceSquared(p.getLocation());
            if (distance < nearest) { nearest = distance; result = actor; }
        }
        return result;
    }

    boolean guardian(Player p,String boss,String template,boolean spawn) {
        Actor owner = encounter(p,boss);
        var spec = catalog.mobs().get(template);
        if (owner == null || spec == null || !spec.faction().equals("player_ally")
                || guardians.containsKey(p.getUniqueId()) || actors.size() >= LIMIT
                || children(owner.id()).size() >= Summons.MAX_CHILDREN) return false;
        var at = p.getLocation();
        var forward = at.clone();
        forward.setPitch(0);
        var direction = forward.getDirection();
        Location spot = null;
        for (double lateral : new double[]{2,-2,1,-1}) {
            var point = new SpawnPoint("guardian",template,at.getWorld().getName(),
                    at.getX()+direction.getX()*2-direction.getZ()*lateral,at.getBlockY(),
                    at.getZ()+direction.getZ()*2+direction.getX()*lateral,20,1,16,0,1,SpawnConditions.DEFAULT,1);
            spot = SpawnArea.pick(at.getWorld(),point,spec,ThreadLocalRandom.current());
            if (spot != null) break;
        }
        if (spot == null) return false;
        if (spawn) {
            var id = summon(owner.id(),template,spot);
            guardians.put(p.getUniqueId(),id);
        }
        return true;
    }

    private Faction side(LivingEntity e) {
        var a = actors.get(e.getUniqueId());
        return e instanceof Player ? Faction.PLAYER_ALLY : a == null ? Faction.NEUTRAL : Faction.of(a.spec.faction());
    }

    Boolean permitsDamage(LivingEntity source,LivingEntity target) {
        var a = side(source);
        var b = side(target);
        if (source instanceof Player p && (target instanceof Player || b == Faction.NEUTRAL)) {
            if (encounter(p,"") == null) return null;
        } else if (target instanceof Player && a == Faction.NEUTRAL || a == Faction.NEUTRAL && b == Faction.NEUTRAL)
            return null;
        boolean allow = a.hostile(b);
        if (!allow) trace("faction_skip","from="+source.getUniqueId()+" to="+target.getUniqueId()+" sides="+a+"/"+b);
        return allow;
    }

    private void trace(String event,String detail) {
        if (Boolean.getBoolean("tickstage.traceCombat"))
            getLogger().info(event+" tick="+Bukkit.getCurrentTick()+" "+detail);
    }

    @Override public UUID summon(UUID owner, String template, Location at) {
        Actor parent = actors.get(owner);
        if (parent == null || parent.mob.getWorld() != at.getWorld())
            throw new IllegalArgumentException("Expected a live owner in the same world");
        UUID child = create(template, at, null);
        if (actors.get(owner) != parent || !summons.register(owner, child)) {
            remove(child);
            throw new IllegalArgumentException("Owner lost or summon limit reached");
        }
        trace("summon_spawn","owner="+owner+" id="+child+" template="+template);
        return child;
    }

    @Override public List<UUID> children(UUID owner) { return summons.children(owner); }
    @Override public Map<String, Double> variables(UUID id, Scope scope) {
        Actor actor = actors.get(id);
        return actor == null ? Map.of() : actor.memory.snapshot(scope);
    }
    @Override public boolean write(UUID id, Scope scope, String key, double value) {
        Actor actor = actors.get(id);
        return actor != null && actor.memory.write(scope, key, value);
    }

    private void notify(MobLifecycleEvent.Kind kind, Actor actor) {
        events.add(new MobLifecycleEvent(kind, actor.snapshot()));
    }

    private void detached(Actor actor, MobLifecycleEvent.Kind reason) {
        guardians.values().remove(actor.id());
        if (summons.owner(actor.id()) != null) trace("summon_despawn","id="+actor.id()+" reason="+reason);
        if (actor.encounterGroup != null) {
            Encounter group = actor.encounterGroup;
            group.leave(actor.id());
            if (group.fight.members().isEmpty()) fights.remove(group.key, group);
        }
        actor.stopEffects();
        actor.revoke();
        captures.finish(actor, tick);
        if (actor.spawner != null) population.computeIfPresent(actor.spawner, (key, n) -> n == 1 ? null : n - 1);
        board.remove(actor.id());
        actor.appearance.close(reason == DEATH);
        actor.hide();
        pendingCleanup.add(actor.id());
        notify(reason, actor);
        for (UUID child : summons.remove(actor.id())) {
            trace("summon_despawn","id="+child+" reason=owner_"+reason);
            remove(child);
        }
    }

    private UUID create(String template, Location at, String point) {
        var spec = catalog.mobs().get(template);
        if (spec == null) throw new IllegalArgumentException("Unknown template " + template);
        if (actors.size() >= LIMIT) throw new IllegalArgumentException("Instance limit reached");
        String error = missing(spec, templateSkills.get(spec.id()));
        if (error != null) throw new IllegalArgumentException("Unavailable dependency or skill level: " + error);
        at.checkFinite();
        if (!at.isWorldLoaded() || !at.isChunkLoaded() || !at.getWorld().getWorldBorder().isInside(at)
                || at.getY() < at.getWorld().getMinHeight() || at.getY() >= at.getWorld().getMaxHeight())
            throw new IllegalArgumentException("Expected a loaded position inside the world");
        Class<? extends Mob> type = Objects.requireNonNull(spec.entity().getEntityClass()).asSubclass(Mob.class);
        Growth.Roll roll = spec.growth().roll(spec.health(), spec.damage(), ThreadLocalRandom.current());
        var traits = hooks.prepare(spec, template, at, new Traits(roll.level(), roll.elite(), roll.health(), roll.damage()));
        Mob mob = at.getWorld().spawn(at, type, entity -> {
            if (!spec.movement().mode().equals("ground")) entity.setGravity(false);
            double initialScale = spec.phases().getFirst().scale();
            if (initialScale != 1)
                Objects.requireNonNull(entity.getAttribute(Attribute.SCALE)).setBaseValue(initialScale);
            entity.setPersistent(false);
            entity.setRemoveWhenFarAway(false);
            entity.setCanPickupItems(false);
            entity.customName(Component.text(Actor.display(spec.name(), traits)));
            entity.setCustomNameVisible(true);
            if (spec.boss() != null) {
                var boss = spec.boss();
                if (boss.knockbackResistance() != null)
                    Objects.requireNonNull(entity.getAttribute(Attribute.KNOCKBACK_RESISTANCE)).setBaseValue(boss.knockbackResistance());
                if (!boss.equipment().isEmpty()) {
                    var gear = Objects.requireNonNull(entity.getEquipment());
                    boss.equipment().forEach((slot, material) -> {
                        gear.setItem(slot, new ItemStack(material));
                        gear.setDropChance(slot, 0);
                    });
                    entity.setCustomNameVisible(false);
                }
            }
            Objects.requireNonNull(entity.getAttribute(Attribute.MAX_HEALTH)).setBaseValue(traits.maxHealth());
            entity.setHealth(traits.maxHealth());
            if (spec.boss() != null && spec.boss().shield() > 0) {
                Objects.requireNonNull(entity.getAttribute(Attribute.MAX_ABSORPTION)).setBaseValue(spec.boss().shield());
                entity.setAbsorptionAmount(spec.boss().shield());
            }
            if (entity instanceof Zombie zombie) zombie.setAdult();
        });
        if (!mob.isValid()) throw new IllegalArgumentException("Spawn cancelled");
        try {
            String mode = spec.movement().mode();
            if (!mode.equals("ground") && !SpatialNavigation.passable(mob.getWorld(), mob.getBoundingBox(), mode.equals("swim")))
                throw new IllegalArgumentException("Invalid spawn volume for " + mode);
            Bukkit.getMobGoals().removeAllGoals(mob);
            mob.setTarget(null);
            Encounter group = null;
            if (spec.boss() != null) {
                String pool = spec.boss().pool();
                var key = new Encounter.Key(mob.getWorld().getUID(), pool.isEmpty() ? "/" + mob.getUniqueId() : pool, spec.boss().room());
                group = fights.getOrDefault(key, new Encounter(key));
            }
            var actor = new Actor(mob, spec, point, skills, traits, board, models, group, summons, actors, tick + actors.size() % 5, hud);
            if (group != null) {
                group.join(actor);
                fights.put(group.key, group);
            }
            actor.appearance.sample(tick);
            actor.appearance.cue("spawn");
            if (spec.combat().spawnEffect())
                mob.getWorld().spawnParticle(Particle.END_ROD, mob.getLocation().add(0, 1, 0), 18, .35, .6, .35, .02);
            actors.put(actor.id(), actor);
            if (point != null) population.merge(point, 1, Integer::sum);
            notify(SPAWN, actor);
            return actor.id();
        } catch (RuntimeException e) {
            mob.remove();
            throw e;
        }
    }

    private boolean active(SpawnPoint point) {
        World world = Bukkit.getWorld(point.world());
        if (world == null) return false;
        Location at = new Location(world, point.x(), point.y(), point.z());
        if (!at.isChunkLoaded() || at.getBlockY() < world.getMinHeight() || at.getBlockY() >= world.getMaxHeight())
            return false;
        var conditions = point.conditions();
        int players = 0;
        double radius = point.activationRange();
        for (var player : at.getNearbyPlayers(radius)) {
            if (Actor.eligible(player) && at.distanceSquared(player.getLocation()) <= radius * radius
                    && ++players >= conditions.minPlayers()) break;
        }
        if (players < conditions.minPlayers()) return false;
        int light = conditions.minLight() == 0 && conditions.maxLight() == 15 ? 0 : at.getBlock().getLightLevel();
        String biome = conditions.biome().isEmpty() ? "" : at.getBlock().getBiome().getKey().toString();
        return conditions.matches(world.getTime(), world.hasStorm(), world.isThundering(), light, players, biome);
    }

    private boolean trySpawn(SpawnPoint point) {
        try {
            long began = System.nanoTime();
            var at = SpawnArea.pick(Bukkit.getWorld(point.world()), point, catalog.mobs().get(point.mob()), ThreadLocalRandom.current());
            long selected = System.nanoTime();
            picking += selected - began;
            if (at == null) return false;
            try { create(point.mob(), at, point.id()); }
            finally { creation += System.nanoTime() - selected; }
            return true;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void natural(CreatureSpawnEvent event) {
        if (event.getSpawnReason() != CreatureSpawnEvent.SpawnReason.NATURAL || catalog.natural().isEmpty()) return;
        LivingEntity source = event.getEntity();
        for (var rule : catalog.natural().values()) {
            if (rule.source() != source.getType() || !rule.world().equals(source.getWorld().getName())) continue;
            if (ThreadLocalRandom.current().nextDouble() < rule.chance())
                Bukkit.getScheduler().runTask(this, () -> replace(source, rule));
            return;
        }
    }

    private void replace(LivingEntity source, NaturalRule rule) {
        if (catalog.natural().get(rule.id()) != rule || !source.isValid() || source.isDead()
                || source.customName() != null || !source.getPassengers().isEmpty() || source.isInsideVehicle()
                || !source.getWorld().getName().equals(rule.world()) || actors.size() >= LIMIT) return;
        String key = "natural/" + rule.id();
        if (population.getOrDefault(key, 0) >= rule.limit()) return;
        try {
            UUID created = create(rule.mob(), source.getLocation(), key);
            if (!source.isValid()) { remove(created); return; }
            source.remove();
            replacements++;
        } catch (IllegalArgumentException unavailable) {
        }
    }

    private void pulse() {
        tick++;
        if (tick % 1200 == 0) {
            if (writer.ready()) writer.checkpoint(pity.snapshot(false), store.snapshot(spawns, tick));
            else getLogger().warning("Previous state save still running, skipping checkpoint");
        }
        long start = System.nanoTime();
        board.expire(tick);
        flushCleanup();
        for (Encounter group : List.copyOf(fights.values())) {
            group.reconcile(tick, actors);
            if (group.wiped(tick, actors, hooks)) resetGroup(group);
        }
        for (int n = events.size(); n > 0; n--) Bukkit.getPluginManager().callEvent(events.remove());
        long prepared = System.nanoTime();
        picking = creation = 0;
        if (!catalog.spawns().isEmpty() && actors.size() < LIMIT) {
            spawns.tick(tick, this::active,
                    point -> population.getOrDefault(point.id(), 0),
                    this::trySpawn);
        }
        long spawned = System.nanoTime();
        lastBatch = 0;
        List<Location> players = actors.isEmpty() ? List.of() :
                getServer().getOnlinePlayers().stream().filter(Actor::eligible).map(Player::getLocation).toList();
        var due = new ArrayList<Actor>();
        var effects = new ArrayList<Actor>();
        for (Actor actor : actors.values()) {
            var watch = templateSkills.get(actor.spec.id());
            if (watch != null) {
                if (watch.refresh(skills, tick)) {
                    if (watch.problem() == null) getLogger().info(actor.spec.id() + " Skill restored");
                    else getLogger().warning(actor.spec.id() + " paused: " + watch.problem());
                }
                actor.skillProblem(watch.phaseProblem());
                actor.refreshRules(watch);
            }
            // Plates also follow idle actors, independently of the AI decision budget.
            if (hud.supportsPlates() && tick % 5 == actor.lane) actor.updatePlate();
            if (actor.ready(tick, players)) due.add(actor);
            if (actor.needsEffects()) effects.add(actor);
        }
        var limits = catalog.budget();
        long ready = System.nanoTime();
        var result = budget.run(due, limits.maxDecisions(), limits.maxMicros() * 1000L, actor -> {
            if (actors.get(actor.id()) != actor) return;
            try {
                maxDelay = Math.max(maxDelay, tick - actor.cadence.next());
                decisions++;
                lastBatch++;
                var oldState = actor.brain.state();
                var oldTarget = actor.brain.target();
                int oldPhase = actor.phaseIndex();
                if (!actor.step(tick, hooks)) {
                    remove(actor.id());
                    return;
                }
                if (actors.get(actor.id()) != actor) return;
                actor.schedule(tick, players);
                actor.appearance.sample(tick);
                captures.sample(actor, tick);
                var state = actor.brain.state();
                if (oldState != state) {
                    if (state == Brain.State.COMBAT) notify(ENGAGE, actor);
                    if (oldState == Brain.State.COMBAT) {
                        notify(DISENGAGE, actor);
                        for (UUID child : children(actor.id())) {
                            var follower = actors.get(child);
                            if (actor.encounterGroup == null || follower == null || !follower.phaseSummon) remove(child);
                        }
                    }
                }
                if (!Objects.equals(oldTarget, actor.brain.target())) notify(TARGET, actor);
                if (state == Brain.State.COMBAT && (oldState != state || oldPhase != actor.phaseIndex())) {
                    if (oldPhase != actor.phaseIndex()) {
                        for (UUID child : children(actor.id())) {
                            var prior = actors.get(child);
                            if (prior != null && prior.phaseSummon) remove(child);
                        }
                        notify(PHASE, actor);
                    }
                    var phase = actor.spec.phases().get(actor.phaseIndex());
                    trace("phase_change","actor="+actor.id()+" phase="+phase.id()+" timeline="+phase.timeline());
                    spawnSummons(actor);
                }
            } catch (RuntimeException e) {
                getLogger().log(Level.WARNING, "Retiring " + actor.id(), e);
                remove(actor.id());
            }
        });
        for (Actor actor : effects) {
            if (actors.get(actor.id()) != actor) continue;
            try {
                actor.effects(tick, hooks);
            } catch (RuntimeException failure) {
                getLogger().log(Level.WARNING, "Encounter effect failed " + actor.id(), failure);
                remove(actor.id());
            }
        }
        waiting = result.deferred();
        delayed += waiting;
        if (result.countLimited()) countStops++;
        if (result.timeLimited()) timeStops++;
        peakBatch = Math.max(peakBatch, lastBatch);
        stats.record(tick, start, prepared, spawned, ready, System.nanoTime(), picking, creation,
                due.size(), lastBatch, limits.maxMicros());
    }

    private void spawnSummons(Actor owner) {
        var phase = owner.spec.phases().get(owner.phaseIndex());
        var summon = phase.summon();
        if (summon == null || owner.encounterGroup != null && !owner.encounterGroup.fight.claimSummons(phase.id())) return;
        var template = catalog.mobs().get(summon.mob());
        if (template == null) return;
        var at = owner.mob.getLocation();
        var point = new SpawnPoint("summon", summon.mob(), at.getWorld().getName(), at.getX(), at.getBlockY(),
                at.getZ(), 200, 1, 16, summon.radius(), 1, SpawnConditions.DEFAULT, 2);
        int count = Math.min(summon.count(), Summons.MAX_CHILDREN - children(owner.id()).size());
        for (int i = 0; i < count; i++) {
            var spot = SpawnArea.pick(at.getWorld(), point, template, ThreadLocalRandom.current());
            if (spot == null) continue;
            try {
                var child = actors.get(summon(owner.id(), summon.mob(), spot));
                child.phaseSummon = true;
                if (owner.brain.target() != null) addThreat(child.id(), owner.brain.target(),
                        template.awareness().selector().equals("highest_threat") ? 20 : 1);
            } catch (IllegalArgumentException failure) {
                getLogger().warning("Summon skipped: " + failure.getMessage());
            }
        }
    }

    private void flushCleanup() {
        for (UUID id : Set.copyOf(pendingCleanup)) {
            pendingCleanup.remove(id);
            skills.resetEncounter(id);
        }
    }

    @Override public Map<UUID, Double> contributionShares(UUID id) {
        Actor actor = actors.get(id);
        return actor == null ? Map.of() : actor.contribution.shares();
    }

    @Override public Optional<Traits> traits(UUID id) {
        return Optional.ofNullable(actors.get(id)).map(actor -> actor.traits);
    }

    @Override public Optional<Snapshot> inspect(UUID id) {
        return Optional.ofNullable(actors.get(id)).map(Actor::snapshot);
    }

    long currentTick() { return tick; }

    String tune(String[] args) {
        if (args.length < 2 || args.length > 5 || (args.length == 3 && !"clear".equals(args[2])))
            throw new IllegalArgumentException("/tmobs tune <uuid> [clear | <action> <weight> [ticks]]");
        var actor = actors.get(UUID.fromString(args[1]));
        if (actor == null) throw new IllegalArgumentException("Unknown instance");
        if (args.length == 3) actor.tuning.clear();
        if (args.length >= 4) actor.tuning.set(args[2], Double.parseDouble(args[3]), tick,
                args.length == 5 ? Integer.parseInt(args[4]) : 600);
        if (args.length > 2) actor.cadence.wake(tick);
        return "tuning=" + actor.tuning.describe(tick);
    }

    String recording(UUID id, boolean start) {
        if (!start) return captures.stop(id);
        Actor actor = actors.get(id);
        if (actor == null) throw new IllegalArgumentException("Unknown instance");
        return captures.start(actor, tick);
    }

    String exportCatalog() throws Exception {
        var path = getDataFolder().toPath();
        File main = path.resolve("mobs.yml").toFile();
        var merged = CatalogFiles.exportForServer(main);
        var out = java.nio.file.Files.createTempFile(path, "catalog-", ".json");
        java.nio.file.Files.writeString(out, new com.google.gson.GsonBuilder().setPrettyPrinting().create()
                .toJson(merged));
        return "Exported " + out.getFileName();
    }

    Collection<Actor> live() { return List.copyOf(actors.values()); }
    void resetStats() {
        stats = new PulseStats();
        peakBatch = lastBatch = 0;
        decisions = delayed = maxDelay = countStops = timeStops = 0;
    }

    String performance() {
        int busy = 0, idle = 0, sleeping = 0;
        for (Actor actor : actors.values()) switch (actor.cadence.tier()) {
            case ACTIVE -> busy++;
            case IDLE -> idle++;
            case SLEEP -> sleeping++;
        }
        long attempts = 0, casts = 0, releases = 0;
        for (Actor a : actors.values()) {
            attempts += a.attacks;
            casts += a.casts;
            releases += a.releases;
        }
        return "tick=" + tick + " busy=" + busy + " idle=" + idle + " sleeping=" + sleeping
                + " batch=" + lastBatch + " peakBatch=" + peakBatch + " " + stats.report()
                + " active=" + actors.size() + " decisions=" + decisions
                + " budget=" + catalog.budget().maxDecisions() + "/" + catalog.budget().maxMicros()
                + " waiting=" + waiting + " delayed=" + delayed + " maxDelayTicks=" + maxDelay
                + " countStops=" + countStops + " timeStops=" + timeStops
                + " attacks=" + attempts + " casts=" + casts + " releases=" + releases
                + " models=" + actors.values().stream().filter(a -> a.appearance.attached()).count() + " awards=" + awarded + " deposits=" + deposits
                + " customItems=" + customItems + " rewardFailures=" + rewardFailures + " hook=" + hooks.bridge.diagnostic()
                + " replacements=" + replacements + " orders=" + board.size() + " pending=" + pendingCleanup.size() + " skill=" + skills.available();
    }

    @Override public boolean remove(UUID id) {
        Actor actor = actors.remove(id);
        if (actor == null) return false;
        actor.brain.remove();
        detached(actor, REMOVE);
        actor.mob.remove();
        return true;
    }

    private boolean resetGroup(Encounter group) {
        if (!group.reset(actors)) return false;
        for (var id : group.fight.members()) {
            var actor = actors.get(id);
            if (actor != null) afterReset(actor);
        }
        return true;
    }

    @Override public boolean reset(UUID id) {
        Actor actor = actors.get(id);
        return actor != null && (actor.encounterGroup == null ? resetOne(id) : resetGroup(actor.encounterGroup));
    }

    private boolean resetOne(UUID id) {
        Actor actor = actors.get(id);
        if (actor == null || !actor.home.isChunkLoaded() || !actor.mob.teleport(actor.home)) return false;
        actor.reset();
        afterReset(actor);
        return true;
    }

    private void afterReset(Actor actor) {
        actor.cadence.wake(tick);
        for (UUID child : children(actor.id())) remove(child);
        notify(RESET, actor);
    }

    @Override public boolean control(UUID id, String kind, int ticks) {
        var actor = actors.get(id);
        return actor != null && actor.control(kind, ticks, tick);
    }

    @Override public boolean addThreat(UUID id, UUID player, double value) {
        var actor = actors.get(id);
        if (actor == null || !Actor.eligible(Bukkit.getPlayer(player))) return false;
        actor.cadence.wake(tick);
        actor.brain.damage(tick, player, value);
        int radius = actor.spec.assistRadius();
        if (radius > 0 && !actor.spec.faction().equals("neutral")) {
            Location at = actor.mob.getLocation();
            for (Actor ally : actors.values()) {
                if (ally == actor || !actor.spec.faction().equals(ally.spec.faction())) continue;
                if (ally.mob.getWorld() == at.getWorld() && ally.mob.getLocation().distanceSquared(at) <= radius * radius) {
                    ally.cadence.wake(tick);
                    ally.brain.damage(tick, player, value * 0.5);
                }
            }
        }
        return true;
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void protectBoss(EntityDamageEvent event) {
        if (event.getDamageSource().getCausingEntity() instanceof LivingEntity attacker
                && event.getEntity() instanceof LivingEntity victim && Boolean.FALSE.equals(permitsDamage(attacker,victim))) {
            event.setCancelled(true);
            return;
        }
        Actor actor = actors.get(event.getEntity().getUniqueId());
        if (actor == null) return;
        Entity source = event.getDamageSource().getCausingEntity();
        if (actor.encounterGroup != null && (actor.blocked() || actor.brain.state() == Brain.State.RETURNING
                || source instanceof Player p && !actor.participant(p, hooks))) {
            event.setCancelled(true);
            return;
        }
        double multiplier = actor.multiplier("incoming", source, tick);
        if (multiplier != 1) event.setDamage(event.getDamage() * multiplier);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void damaged(EntityDamageEvent event) {
        if (Boolean.getBoolean("tickstage.traceCombat") && event.getDamageSource().getCausingEntity() instanceof LivingEntity attacker
                && event.getEntity() instanceof LivingEntity victim && (actors.containsKey(attacker.getUniqueId())
                || actors.containsKey(victim.getUniqueId()))) trace("damage","from="+attacker.getUniqueId()+" to="+victim.getUniqueId()
                +" sides="+side(attacker)+"/"+side(victim)+" amount="+Math.min(event.getFinalDamage(),victim.getHealth()));
        Actor actor = actors.get(event.getEntity().getUniqueId());
        if (actor != null && actor.encounterGroup != null && event.getDamage() > 0)
            actor.encounterGroup.fight.engage(tick);
        if (actor != null && event.getFinalDamage() > 0) {
            actor.cadence.wake(tick);
            actor.reaction.signal("damaged");
            actor.appearance.cue("hurt");
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void hit(EntityDamageEvent event) {
        Actor actor = actors.get(event.getEntity().getUniqueId());
        if (actor == null || actor.mob.isInvulnerable() || actor.brain.state() == Brain.State.RETURNING
                || !(event.getDamageSource().getCausingEntity() instanceof Player player)
                || !Actor.eligible(player) || !Double.isFinite(event.getFinalDamage())
                || player.getWorld() != actor.mob.getWorld() || !hooks.combatAllowed(actor.spec, player)) return;
        double damage = Math.min(actor.mob.getHealth(), event.getFinalDamage());
        if (damage <= 0) return;
        boolean melee = event instanceof EntityDamageByEntityEvent hit && hit.getDamager() == player
                && event.getCause() == EntityDamageEvent.DamageCause.ENTITY_ATTACK;
        actor.hitBy(player, damage, hooks);
        actor.onPlayerStrike(tick, damage, melee);
        actor.contribution.add(player.getUniqueId(), damage);
        addThreat(actor.id(), player.getUniqueId(), damage);
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void drops(EntityDeathEvent event) {
        Actor actor = actors.get(event.getEntity().getUniqueId());
        if (actor == null) return;
        event.getDrops().clear();
        event.setDroppedExp(0);
        for (Drop drop : actor.spec.drops()) {
            if (ThreadLocalRandom.current().nextDouble() < drop.chance())
                event.getDrops().add(new ItemStack(drop.material(), drop.amount()));
        }
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void death(EntityDeathEvent event) {
        Actor actor = actors.remove(event.getEntity().getUniqueId());
        if (actor == null) return;
        if (actor.encounterGroup != null)
            for (UUID peer : actor.encounterGroup.fight.members()) if (!peer.equals(actor.id())) remove(peer);
        if (actor.feedback != null) actor.feedback.victory(actor, hooks);
        actor.victory(hooks);
        actor.brain.die();
        detached(actor, DEATH);
        if (actor.spec.combat().deathEffect())
            actor.mob.getWorld().spawnParticle(Particle.SOUL, actor.mob.getLocation().add(0, 1, 0), 12, .35, .5, .35, .02);
        PersonalRewards rewards = actor.spec.rewards();
        if (rewards == null) return;
        Location at = actor.mob.getLocation();
        for (var entry : actor.contribution.shares().entrySet()) {
            if (entry.getValue() < rewards.minShare()) continue;
            Player player = Bukkit.getPlayer(entry.getKey());
            if (!Actor.eligible(player) || player.getWorld() != at.getWorld()
                    || player.getLocation().distanceSquared(at) > rewards.radius() * rewards.radius()) continue;
            for (Reward reward : rewards.entries()) {
                if (!pity.roll(entry.getKey(), rewards.table(), reward.id(), reward.chance(),
                        reward.pity(), ThreadLocalRandom.current())) continue;
                give(player, new ItemStack(reward.material(), reward.amount()));
                awarded++;
            }
            if (!rewards.customItem().isEmpty()) {
                ItemStack item = hooks.item(rewards.customItem());
                if (item == null) rewardFailure(player, rewards.customItem());
                else {
                    for (int left = rewards.customAmount(); left > 0;) {
                        int count = Math.min(left, Math.max(1, item.getMaxStackSize()));
                        give(player, item.asQuantity(count));
                        left -= count;
                    }
                    customItems++;
                }
            }
            if (rewards.money() > 0) {
                if (hooks.bridge.deposit(player, rewards.money())) deposits++;
                else rewardFailure(player, hooks.bridge.diagnostic());
            }
        }
    }

    private static void give(Player player, ItemStack stack) {
        for (ItemStack extra : player.getInventory().addItem(stack).values())
            player.getWorld().dropItem(player.getLocation(), extra, item -> item.setOwner(player.getUniqueId()));
    }

    private void rewardFailure(Player player, String reason) {
        rewardFailures++;
        getLogger().warning("Reward failed for " + player.getUniqueId() + " (" + reason + "), no automatic retry");
    }

    @EventHandler public void worldChanged(org.bukkit.event.player.PlayerChangedWorldEvent event) {
        // Link clears world overlays even if a player returns before the next plate update.
        for (Actor actor : actors.values()) actor.forget(event.getPlayer());
    }

    @EventHandler public void quit(org.bukkit.event.player.PlayerQuitEvent event) {
        for (Actor actor : actors.values()) actor.forget(event.getPlayer());
    }

    @EventHandler public void unload(EntitiesUnloadEvent event) {
        for (Entity entity : event.getEntities()) {
            UUID id = entity.getUniqueId();
            Actor actor = actors.remove(id);
            if (actor != null) {
                detached(actor, UNLOAD);
            }
        }
    }

    @Override public void onDisable() {
        if (writer != null) {
            writer.await();
            writer.checkpoint(pity.snapshot(true), store.snapshot(spawns, tick));
            writer.await();
        }
        for (UUID id : Set.copyOf(actors.keySet())) remove(id);
        flushCleanup();
        if (captures != null) captures.close();
    }
}
