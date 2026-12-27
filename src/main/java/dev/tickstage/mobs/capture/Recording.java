package dev.tickstage.mobs.capture;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import static java.nio.file.StandardOpenOption.WRITE;

public final class Recording {
    private static final int LIMIT = 1200;
    private static final Gson JSON = new GsonBuilder().serializeNulls().create();

    private record Frame(long tick, double x, double y, double z, double health,
                         String state, String phase, String action, String tier, String target,
                         Double targetX, Double targetY, Double targetZ, String routine, String trace) {}
    private record Event(long tick, String type, String value, double amount) {}
    private record Replay(String format, String template, double maxHealth, List<Frame> frames) {}

    private final String template;
    private final double maxHealth;
    private final long startTick;
    private final List<Frame> frames = new ArrayList<>();

    public Recording(String template, double maxHealth, long startTick) {
        this.template = Objects.requireNonNull(template);
        if (!Double.isFinite(maxHealth) || maxHealth <= 0 || startTick < 0)
            throw new IllegalArgumentException("Expected positive maxHealth and nonnegative startTick");
        this.maxHealth = maxHealth;
        this.startTick = startTick;
    }

    public synchronized void add(long now, double x, double y, double z, double health, String state,
                                 String phase, String action, String tier, String target,
                                 Double targetX, Double targetZ, String trace) {
        add(now, x, y, z, health, state, phase, action, tier, target, targetX, null, targetZ, null, trace);
    }

    public synchronized void add(long now, double x, double y, double z, double health, String state,
                                 String phase, String action, String tier, String target,
                                 Double targetX, Double targetY, Double targetZ, String routine, String trace) {
        if (frames.size() >= LIMIT || now < startTick || !Double.isFinite(x) || !Double.isFinite(y)
                || !Double.isFinite(z) || !Double.isFinite(health)) return;
        long tick = now - startTick;
        if (!frames.isEmpty() && tick < frames.getLast().tick) return;
        if (targetX == null || targetZ == null || !Double.isFinite(targetX) || !Double.isFinite(targetZ)) {
            targetX = null;
            targetZ = null;
        }
        if (!frames.isEmpty() && frames.getLast().tick == tick) frames.removeLast();
        if (targetX == null || targetY == null || !Double.isFinite(targetY)) targetY = null;
        frames.add(new Frame(tick, x, y, z, health, state, phase, action, tier, target, targetX, targetY, targetZ, routine, trace));
    }

    public synchronized int size() { return frames.size(); }
    public synchronized boolean full() { return frames.size() == LIMIT; }

    public String json() {
        List<Frame> snapshot;
        synchronized (this) {
            snapshot = List.copyOf(frames);
        }
        return JSON.toJson(new Replay("tickstage.mobs.replay.v1", template, maxHealth, snapshot));
    }

    public synchronized String traceJson() {
        var snapshot = List.copyOf(frames);
        var events = new ArrayList<Event>();
        Frame previous = null;
        for (var f : snapshot) {
            if (previous == null || !Objects.equals(previous.phase,f.phase))
                events.add(new Event(f.tick,"phase_change",f.phase,0));
            if (previous != null && previous.health > f.health)
                events.add(new Event(f.tick,"health_loss",template,previous.health-f.health));
            if (previous != null && !Objects.equals(previous.target,f.target))
                events.add(new Event(f.tick,"target_switch",f.target,0));
            previous = f;
        }
        return JSON.toJson(events);
    }

    public Path save(Path directory) throws IOException {
        String payload = json();
        Files.createDirectories(directory);
        Path temporary = Files.createTempFile(directory, "replay-", ".part");
        try {
            Files.writeString(temporary, payload, WRITE);
            String name = temporary.getFileName().toString();
            Path path = temporary.resolveSibling(name.substring(0, name.length() - ".part".length()) + ".json");
            return Files.move(temporary, path);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
