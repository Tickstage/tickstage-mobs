package dev.tickstage.mobs.reward;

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
import java.util.UUID;
import java.util.random.RandomGenerator;
import java.util.regex.Pattern;
import java.util.zip.CRC32;

public final class PityStore {
    private static final String VERSION = "tickstage-pity-v1";
    private static final Pattern ID = Pattern.compile("[a-z][a-z0-9_.-]*(?::[a-z][a-z0-9_.-]*)?");
    private static final int MAX_PITY = 10000;

    private record Key(UUID player, String table, String entry) {
        Key {
            Objects.requireNonNull(player);
            if (!valid(table) || !valid(entry)) throw new IllegalArgumentException("Invalid reward key");
        }

        private static boolean valid(String id) {
            return id != null && id.length() <= 96 && ID.matcher(id).matches();
        }
    }

    private final Path path;
    private Map<Key, Integer> counters = new HashMap<>();
    private boolean loaded;
    private String baseline;
    private long changes, saved;

    public PityStore(Path path) {
        this.path = path.toAbsolutePath();
    }

    public int misses(UUID player, String table, String entry) {
        return counters.getOrDefault(new Key(player, table, entry), 0);
    }

    public boolean roll(UUID player, String table, String entry, double chance, int pity, RandomGenerator rng) {
        if (!loaded) throw new IllegalStateException("Load pity state before rolling rewards");
        if (!Double.isFinite(chance) || chance < 0 || chance > 1 || pity < 0 || pity > MAX_PITY)
            throw new IllegalArgumentException("Invalid reward chance or pity");
        var key = new Key(player, table, entry);
        int prior = counters.getOrDefault(key, 0);
        boolean guaranteed = pity > 0 && prior >= pity - 1;
        boolean won = guaranteed || chance == 1 || (chance > 0 && rng.nextDouble() < chance);
        if (won || pity == 0) counters.remove(key);
        else counters.put(key, prior + 1);
        if (prior != 0 || !won && pity > 0) changes++;
        return won;
    }

    public void load() throws IOException {
        loaded = false;
        String source = read();
        counters = source == null ? new HashMap<>() : decode(source);
        baseline = source;
        changes = saved = 0;
        loaded = true;
    }

    public void save() throws IOException {
        snapshot(true).write();
    }

    public StateWriter.Snapshot snapshot(boolean force) {
        if (loaded && !force && changes == saved) return () -> {};
        long version = changes;
        var copy = new HashMap<>(counters);
        return () -> {
            write(copy);
            saved = version;
        };
    }

    private void write(Map<Key, Integer> copy) throws IOException {
        if (!loaded) throw new IOException("Pity state not loaded successfully: " + path);
        var rows = new StringBuilder();
        copy.forEach((key, count) -> rows.append(key.player).append('\t').append(key.table)
                .append('\t').append(key.entry).append('\t').append(count).append('\n'));
        String body = rows.toString();
        String content = header(body) + "\n" + body;
        if (content.equals(baseline) && content.equals(read())) return;
        Files.createDirectories(path.getParent());
        Path temp = Files.createTempFile(path.getParent(), ".pity-", ".tmp");
        try {
            Files.writeString(temp, content);
            if (!Objects.equals(read(), baseline))
                throw new IOException("Pity file changed since load: " + path);
            Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            baseline = content;
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private String read() throws IOException {
        if (Files.notExists(path, LinkOption.NOFOLLOW_LINKS)) return null;
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
            throw new IOException("Expected regular pity state file: " + path);
        return Files.readString(path);
    }

    private static String header(String body) {
        var crc = new CRC32();
        crc.update(body.getBytes(StandardCharsets.UTF_8));
        return VERSION + "\t" + crc.getValue();
    }

    private Map<Key, Integer> decode(String source) throws IOException {
        int first = source.indexOf('\n');
        if (first < 0 || !source.endsWith("\n")) throw new IOException("Incomplete pity state: " + path);
        String body = source.substring(first + 1);
        if (!source.substring(0, first).equals(header(body)))
            throw new IOException("Invalid pity header or checksum: " + path);
        var result = new HashMap<Key, Integer>();
        if (body.isEmpty()) return result;
        int line = 1;
        for (String row : body.substring(0, body.length() - 1).split("\n", -1)) {
            line++;
            try {
                String[] fields = row.split("\t", -1);
                if (fields.length != 4) throw new IllegalArgumentException("Expected four fields");
                var player = UUID.fromString(fields[0]);
                var key = new Key(player, fields[1], fields[2]);
                int count = Integer.parseInt(fields[3]);
                if (!player.toString().equals(fields[0]) || count < 1 || count >= MAX_PITY
                        || !Integer.toString(count).equals(fields[3]) || result.put(key, count) != null)
                    throw new IllegalArgumentException("Invalid or duplicate pity record");
            } catch (IllegalArgumentException ex) {
                throw new IOException("Invalid pity state at " + path + ":" + line, ex);
            }
        }
        return result;
    }
}
