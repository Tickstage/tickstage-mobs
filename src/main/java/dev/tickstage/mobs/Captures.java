package dev.tickstage.mobs;

import dev.tickstage.mobs.capture.Recording;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.logging.Level;
import org.bukkit.*;
import org.bukkit.entity.Player;

final class Captures implements AutoCloseable {
    private final MobsPlugin plugin;
    private final Path directory;
    private final Map<UUID, Recording> active = new LinkedHashMap<>();
    private final ThreadPoolExecutor writer = new ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(8), task -> new Thread(task, "TickstageMobs-Replay"));

    Captures(MobsPlugin plugin) {
        this.plugin = plugin;
        directory = plugin.getDataFolder().toPath().resolve("replays");
    }

    String start(Actor actor, long now) {
        if (active.containsKey(actor.id())) throw new IllegalArgumentException("Already recording");
        if (active.size() >= 4 || active.size() + writer.getQueue().size() >= 8)
            throw new IllegalArgumentException("Replay capacity reached");
        active.put(actor.id(), new Recording(actor.spec.id(), actor.traits.maxHealth(), now));
        sample(actor, now);
        return "Recording " + actor.id();
    }

    void sample(Actor actor, long now) {
        Recording recording = active.get(actor.id());
        if (recording == null) return;
        try {
            var state = actor.snapshot();
            var at = actor.mob.getLocation();
            var target = state.target() == null ? null : Bukkit.getEntity(state.target());
            Location point = target != null && target.isValid() && !target.isDead()
                    && (!(target instanceof Player p) || Actor.eligible(p)) && target.getWorld() == at.getWorld()
                    && actor.mob.hasLineOfSight(target) ? target.getLocation() : null;
            String trace = actor.trace(now);
            recording.add(now, at.getX(), at.getY(), at.getZ(), state.health(), state.state(),
                    state.phase(), state.action(), actor.cadence.tier().name(),
                    state.target() == null ? null : state.target().toString(),
                    point == null ? null : point.getX(), point == null ? null : point.getY(),
                    point == null ? null : point.getZ(), actor.routine(),
                    trace.substring(0, Math.min(8192, trace.length())));
            if (recording.full()) stop(actor.id());
        } catch (RuntimeException failure) {
            active.remove(actor.id());
            plugin.getLogger().log(Level.WARNING, "Replay stopped for " + actor.id(), failure);
        }
    }

    void finish(Actor actor, long now) {
        if (!active.containsKey(actor.id())) return;
        if (actor.mob.isValid() || actor.mob.isDead()) sample(actor, now);
        stop(actor.id());
    }

    String stop(UUID id) {
        Recording recording = active.remove(id);
        if (recording == null) return "No active recording for " + id;
        writer.execute(() -> {
            try {
                Path saved = recording.save(directory);
                java.nio.file.Files.writeString(saved.resolveSibling(saved.getFileName()+".events.json"),
                        recording.traceJson(), java.nio.file.StandardOpenOption.CREATE_NEW);
                plugin.getLogger().info("Replay " + id + " saved to " + saved.getFileName());
            } catch (Exception error) {
                plugin.getLogger().log(Level.SEVERE, "Cannot save replay for " + id, error);
            }
        });
        return "Saving " + recording.size() + " frames for " + id + " in replays/";
    }

    @Override public void close() {
        for (UUID id : Set.copyOf(active.keySet())) stop(id);
        writer.shutdown();
        try {
            if (!writer.awaitTermination(5, TimeUnit.SECONDS)) plugin.getLogger().warning("Replay writes still pending");
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
