package dev.tickstage.mobs.config;

import dev.tickstage.mobs.StateWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.zip.CRC32;

public final class SpawnStore {
    private static final String VERSION = "tickstage-spawns-v1";
    private static final Pattern ROW = Pattern.compile(
            "([a-z][a-z0-9_.-]*(?::[a-z][a-z0-9_.-]*)?)\\t([0-9]{1,7})\\t([0-9]{1,3})");
    private final Path path;
    private String baseline;
    private boolean loaded;

    public SpawnStore(Path path) {
        this.path = path.toAbsolutePath();
    }

    public void load(SpawnScheduler scheduler, long tick) throws IOException {
        loaded = false;
        String source = read();
        scheduler.restore(tick, source == null ? Map.of() : decode(source));
        baseline = source;
        loaded = true;
    }

    public void save(SpawnScheduler scheduler, long tick) throws IOException {
        snapshot(scheduler, tick).write();
    }

    public StateWriter.Snapshot snapshot(SpawnScheduler scheduler, long tick) {
        var timers = scheduler.snapshot(tick);
        return () -> write(timers);
    }

    private void write(Map<String, SpawnScheduler.State> timers) throws IOException {
        if (!loaded) throw new IOException("Spawn state not loaded successfully: " + path);
        var body = new StringBuilder();
        new TreeMap<>(timers).forEach((id, state) -> body.append(id).append('\t')
                .append(state.remainingTicks()).append('\t').append(state.pending()).append('\n'));
        String content = VERSION + "\t" + checksum(body.toString()) + "\n" + body;
        if (content.equals(baseline) && content.equals(read())) return;
        Files.createDirectories(path.getParent());
        Path temp = Files.createTempFile(path.getParent(), ".spawn-", ".tmp");
        try {
            Files.writeString(temp, content);
            if (!Objects.equals(read(), baseline))
                throw new IOException("Spawn state changed since load, refusing to replace " + path);
            Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            baseline = content;
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private String read() throws IOException {
        if (Files.notExists(path, LinkOption.NOFOLLOW_LINKS)) return null;
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Expected regular spawn state file: " + path);
        return Files.readString(path);
    }

    private Map<String, SpawnScheduler.State> decode(String source) throws IOException {
        int split = source.indexOf('\n');
        if (split < 0 || !source.endsWith("\n")) throw new IOException("Truncated spawn state: " + path);
        String body = source.substring(split + 1);
        if (!source.substring(0, split).equals(VERSION + "\t" + checksum(body)))
            throw new IOException("Invalid spawn state header or checksum: " + path);
        var result = new HashMap<String, SpawnScheduler.State>();
        if (!body.isEmpty()) {
            for (String line : body.substring(0, body.length() - 1).split("\n", -1)) {
                var row = ROW.matcher(line);
                if (!row.matches() || row.group(1).length() > 96)
                    throw new IOException("Invalid spawn state row: " + path);
                int delay = Integer.parseInt(row.group(2));
                int pending = Integer.parseInt(row.group(3));
                if (delay > 1728000 || pending > 128 ||
                        result.put(row.group(1), new SpawnScheduler.State(delay, pending)) != null)
                    throw new IOException("Duplicate or invalid spawn state for " + row.group(1));
            }
        }
        return result;
    }

    private static long checksum(String body) {
        var crc = new CRC32();
        crc.update(body.getBytes(StandardCharsets.UTF_8));
        return crc.getValue();
    }
}
