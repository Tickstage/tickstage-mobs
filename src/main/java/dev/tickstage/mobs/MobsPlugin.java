package dev.tickstage.mobs;

import dev.tickstage.mobs.config.*;
import dev.tickstage.mobs.skill.SkillBridge;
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
    private final Map<UUID,Actor> actors = new LinkedHashMap<>();
    private final Set<UUID> pendingCleanup = new LinkedHashSet<>();
    private final SpawnScheduler spawns = new SpawnScheduler();
    private MobCatalog catalog;
    private SkillBridge skills;
    private long tick, decisions, peakMicros;
    private static final int LIMIT = 512;

    @Override public void onEnable() {
        saveResourceIfAbsent();
        skills = new SkillBridge(getServer().getServicesManager());
        try {
            load(true);
        } catch (Exception e) {
            getLogger().log(Level.SEVERE, "Invalid mobs.yml", e);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        getServer().getPluginManager().registerEvents(this, this);
        getServer().getServicesManager().register(MobsApi.class, this, this, ServicePriority.Normal);
        Objects.requireNonNull(getCommand("tmobs")).setExecutor(new Commands(this));
        getServer().getScheduler().runTaskTimer(this, this::pulse, 1, 1);
    }

    private void saveResourceIfAbsent() {
        if (!new File(getDataFolder(), "mobs.yml").exists()) saveResource("mobs.yml", false);
    }

    String load(boolean apply) throws Exception {
        var next = MobCatalog.load(new File(getDataFolder(), "mobs.yml"));
        next.validateItems();
        List<String> unavailable = new ArrayList<>();
        for (var spec : next.mobs().values()) {
            String error = missing(spec);
            if (error != null) unavailable.add(spec.id() + "/" + error);
        }
        if (apply) {
            catalog = next;
            spawns.reload(next.spawns());
            if (!unavailable.isEmpty()) getLogger().warning("Skill unavailable for " + unavailable);
        }
        return "templates=" + next.mobs().size() + " spawns=" + next.spawns().size() + " unavailable=" + unavailable;
    }

    private String missing(MobTemplate spec) {
        for (Phase p : spec.phases())
            if (!p.skill().isEmpty() && skills.maxLevel(p.skill()) < p.skillLevel()) return p.skill();
        return null;
    }

    @Override public Set<String> templates() { return catalog.mobs().keySet(); }
    @Override public UUID spawn(String template, Location location) { return create(template, location, null); }

    private UUID create(String template, Location at, String point) {
        var spec = catalog.mobs().get(template);
        if (spec == null) throw new IllegalArgumentException("Unknown template " + template);
        if (actors.size() >= LIMIT) throw new IllegalArgumentException("Instance limit reached");
        String error = missing(spec);
        if (error != null) throw new IllegalArgumentException("Unavailable skill or level: " + error);
        at.checkFinite();
        if (!at.isWorldLoaded() || !at.isChunkLoaded() || !at.getWorld().getWorldBorder().isInside(at)
                || at.getY() < at.getWorld().getMinHeight() || at.getY() >= at.getWorld().getMaxHeight())
            throw new IllegalArgumentException("Expected a loaded position inside the world");
        Class<? extends Mob> type = Objects.requireNonNull(spec.entity().getEntityClass()).asSubclass(Mob.class);
        Mob mob = at.getWorld().spawn(at, type, entity -> {
            entity.setPersistent(false);
            entity.setRemoveWhenFarAway(false);
            entity.setCanPickupItems(false);
            entity.customName(Component.text(spec.name()));
            entity.setCustomNameVisible(true);
            Objects.requireNonNull(entity.getAttribute(Attribute.MAX_HEALTH)).setBaseValue(spec.health());
            entity.setHealth(spec.health());
            if (entity instanceof Zombie zombie) zombie.setAdult();
        });
        if (!mob.isValid()) throw new IllegalArgumentException("Spawn cancelled");
        try {
            Bukkit.getMobGoals().removeAllGoals(mob);
            mob.setTarget(null);
            var actor = new Actor(mob, spec, point, skills);
            actor.nextStep = tick + actors.size() % 5;
            actors.put(actor.id(), actor);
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
        if (!at.isChunkLoaded()) return false;
        return at.getNearbyPlayers(point.activationRange()).stream().anyMatch(p ->
                Actor.eligible(p) && at.distanceSquared(p.getLocation()) <= point.activationRange() * point.activationRange());
    }

    private boolean trySpawn(SpawnPoint point) {
        try {
            create(point.mob(), new Location(Bukkit.getWorld(point.world()), point.x(), point.y(), point.z()), point.id());
            return true;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private void pulse() {
        tick++;
        long start = System.nanoTime();
        flushCleanup();
        if (!catalog.spawns().isEmpty() && actors.size() < LIMIT) {
            spawns.tick(tick, this::active,
                    point -> (int) actors.values().stream().filter(a -> point.id().equals(a.spawner)).count(),
                    this::trySpawn);
        }
        for (Actor actor : List.copyOf(actors.values())) {
            if (actor.nextStep > tick || actors.get(actor.id()) != actor) continue;
            actor.nextStep = tick + 5;
            decisions++;
            try {
                if (!actor.step(tick)) remove(actor.id());
            } catch (RuntimeException e) {
                getLogger().log(Level.WARNING, "Retiring " + actor.id(), e);
                remove(actor.id());
            }
        }
        peakMicros = Math.max(peakMicros, (System.nanoTime() - start) / 1000);
    }

    private void flushCleanup() {
        for (UUID id : Set.copyOf(pendingCleanup)) {
            pendingCleanup.remove(id);
            skills.clearOwned(id);
        }
    }

    @Override public Optional<Snapshot> inspect(UUID id) {
        return Optional.ofNullable(actors.get(id)).map(Actor::snapshot);
    }

    Collection<Actor> live() { return List.copyOf(actors.values()); }
    String performance() {
        return "active=" + actors.size() + " decisions=" + decisions + " peakMicros=" + peakMicros
                + " pending=" + pendingCleanup.size() + " skill=" + skills.available();
    }

    @Override public boolean remove(UUID id) {
        Actor actor = actors.remove(id);
        if (actor == null) return false;
        actor.hide();
        actor.brain.remove();
        pendingCleanup.add(id);
        actor.mob.remove();
        return true;
    }

    @Override public boolean reset(UUID id) {
        Actor actor = actors.get(id);
        if (actor == null || !actor.home.isChunkLoaded() || !actor.mob.teleport(actor.home)) return false;
        actor.reset();
        return true;
    }

    @Override public boolean addThreat(UUID id, UUID player, double value) {
        var actor = actors.get(id);
        if (actor == null || !Actor.eligible(Bukkit.getPlayer(player))) return false;
        actor.brain.damage(tick, player, value);
        int radius = actor.spec.assistRadius();
        if (radius > 0 && !actor.spec.faction().equals("neutral")) {
            Location at = actor.mob.getLocation();
            for (Actor ally : actors.values()) {
                if (ally == actor || !actor.spec.faction().equals(ally.spec.faction())) continue;
                if (ally.mob.getWorld() == at.getWorld() && ally.mob.getLocation().distanceSquared(at) <= radius * radius)
                    ally.brain.damage(tick, player, value * 0.5);
            }
        }
        return true;
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void hit(EntityDamageByEntityEvent event) {
        if (event.getDamageSource().getCausingEntity() instanceof Player player
                && actors.containsKey(event.getEntity().getUniqueId()) && event.getFinalDamage() > 0)
            addThreat(event.getEntity().getUniqueId(), player.getUniqueId(), event.getFinalDamage());
    }

    @EventHandler(priority = EventPriority.HIGHEST, ignoreCancelled = true)
    public void death(EntityDeathEvent event) {
        Actor actor = actors.remove(event.getEntity().getUniqueId());
        if (actor == null) return;
        actor.hide();
        actor.brain.die();
        pendingCleanup.add(actor.id());
        event.getDrops().clear();
        event.setDroppedExp(0);
        for (Drop drop : actor.spec.drops()) {
            if (ThreadLocalRandom.current().nextDouble() < drop.chance())
                event.getDrops().add(new ItemStack(drop.material(), drop.amount()));
        }
    }

    @EventHandler public void unload(EntitiesUnloadEvent event) {
        for (Entity entity : event.getEntities()) {
            UUID id = entity.getUniqueId();
            Actor actor = actors.remove(id);
            if (actor != null) {
                actor.hide();
                pendingCleanup.add(id);
            }
        }
    }

    @Override public void onDisable() {
        for (UUID id : Set.copyOf(actors.keySet())) remove(id);
        flushCleanup();
    }
}
