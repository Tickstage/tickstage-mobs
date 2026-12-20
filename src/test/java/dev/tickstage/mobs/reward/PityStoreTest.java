package dev.tickstage.mobs.reward;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.random.RandomGenerator;
import java.util.zip.CRC32;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class PityStoreTest {
    private static final UUID A = new UUID(0, 1), B = new UUID(0, 2);
    private static final String TABLE = "ruins:main", ENTRY = "loot:shard";
    private static final RandomGenerator NO_DRAW = () -> {
        throw new AssertionError("Certainties should not consume random draws");
    };
    private Path path;
    private PityStore store;

    @BeforeEach void start(@TempDir Path dir) throws IOException {
        path = dir.resolve("pity.tsv");
        store = new PityStore(path);
        store.load();
    }

    private boolean missOrGuarantee(int pity) {
        return store.roll(A, TABLE, ENTRY, 0, pity, NO_DRAW);
    }

    @Test void checkpointPreservesLaterRollsAndRetriesRefusedWrites() throws IOException {
        store.snapshot(false).write();
        assertFalse(Files.exists(path));
        assertFalse(missOrGuarantee(3));
        var snapshot = store.snapshot(false);
        assertFalse(missOrGuarantee(3));
        snapshot.write();
        var reader = new PityStore(path);
        reader.load();
        assertEquals(1, reader.misses(A, TABLE, ENTRY));
        String old = Files.readString(path);
        Files.writeString(path, "external");
        assertThrows(IOException.class, store.snapshot(false)::write);
        assertEquals("external", Files.readString(path));
        Files.writeString(path, old);
        store.snapshot(false).write();
        reader.load();
        assertEquals(2, reader.misses(A, TABLE, ENTRY));
        assertTrue(missOrGuarantee(3));
        store.snapshot(false).write();
        reader.load();
        assertEquals(0, reader.misses(A, TABLE, ENTRY));
    }

    @Test void guaranteedOnNthAttemptAndRepeatsFromZero() {
        for (int cycle = 0; cycle < 2; cycle++) {
            assertFalse(missOrGuarantee(3));
            assertFalse(missOrGuarantee(3));
            assertTrue(store.roll(A, TABLE, ENTRY, .1, 3, NO_DRAW));
            assertEquals(0, store.misses(A, TABLE, ENTRY));
        }
        assertTrue(missOrGuarantee(1));
    }

    @Test void normalWinResetsAndStrictProbabilityThreshold() {
        RandomGenerator half = new RandomGenerator() {
            public long nextLong() { throw new AssertionError(); }
            public double nextDouble() { return .5; }
        };
        assertFalse(store.roll(A, TABLE, ENTRY, .5, 5, half));
        assertTrue(store.roll(A, TABLE, ENTRY, .6, 5, half));
        assertEquals(0, store.misses(A, TABLE, ENTRY));
        assertFalse(missOrGuarantee(2));
        assertTrue(store.roll(A, TABLE, ENTRY, 1, 4, NO_DRAW));
        assertFalse(missOrGuarantee(2));
    }

    @Test void disabledPityDropsPriorMissesWithoutGuaranteeing() {
        assertFalse(missOrGuarantee(2));
        assertFalse(missOrGuarantee(0));
        assertEquals(0, store.misses(A, TABLE, ENTRY));
        assertFalse(missOrGuarantee(2));
        assertTrue(missOrGuarantee(1));
        assertTrue(store.roll(A, TABLE, ENTRY, 1, 0, NO_DRAW));
    }

    @Test void tupleIsolationSurvivesRestart() throws IOException {
        assertFalse(missOrGuarantee(3));
        assertFalse(missOrGuarantee(3));
        assertFalse(store.roll(B, TABLE, ENTRY, 0, 3, NO_DRAW));
        assertFalse(store.roll(A, "other", ENTRY, 0, 3, NO_DRAW));
        assertFalse(store.roll(A, TABLE, "other", 0, 3, NO_DRAW));
        store.save();
        store = new PityStore(path);
        store.load();
        assertTrue(missOrGuarantee(3));
        assertEquals(1, store.misses(B, TABLE, ENTRY));
        assertEquals(1, store.misses(A, "other", ENTRY));
        assertEquals(1, store.misses(A, TABLE, "other"));
        store.save();
        store.load();
        assertEquals(0, store.misses(A, TABLE, ENTRY));
    }

    @Test void invalidInputsDoNotChangeCounters() {
        assertFalse(missOrGuarantee(3));
        for (double chance : new double[]{-1, 1.1, Double.NaN, Double.POSITIVE_INFINITY})
            assertThrows(IllegalArgumentException.class, () -> store.roll(A, TABLE, ENTRY, chance, 1, NO_DRAW));
        assertThrows(IllegalArgumentException.class, () -> missOrGuarantee(-1));
        assertThrows(IllegalArgumentException.class, () -> missOrGuarantee(10001));
        assertThrows(IllegalArgumentException.class, () -> store.roll(A, "bad\tkey", ENTRY, 0, 3, NO_DRAW));
        assertEquals(1, store.misses(A, TABLE, ENTRY));
    }

    @Test void failedLoadPreventsWritesAndRolls() throws IOException {
        missOrGuarantee(2);
        store.save();
        String good = Files.readString(path);
        for (String bad : new String[] {"", "bad\n", good.replace("main", "changed"), good.stripTrailing()}) {
            Files.writeString(path, bad);
            assertThrows(IOException.class, store::load);
            assertThrows(IOException.class, store::save);
            assertThrows(IllegalStateException.class, () -> missOrGuarantee(2));
            assertEquals(bad, Files.readString(path));
        }
    }

    @Test void rejectsDuplicateOrMalformedRowsEvenWithCorrectChecksum() throws IOException {
        String row = A + "\t" + TABLE + "\t" + ENTRY + "\t1\n";
        for (String body : new String[] {row + row, row.replace("\t1\n", "\t0\n"), "broken\n"}) {
            var crc = new CRC32();
            crc.update(body.getBytes(StandardCharsets.UTF_8));
            Files.writeString(path, "tickstage-pity-v1\t" + crc.getValue() + "\n" + body);
            assertThrows(IOException.class, store::load);
        }
    }

    @Test void externalWriterAndUnloadedStoreAreProtected() throws IOException {
        assertThrows(IOException.class, () -> new PityStore(path).save());
        store.save();
        store.load();
        assertEquals(0, store.misses(A, TABLE, ENTRY));
        Files.writeString(path, "another writer");
        assertThrows(IOException.class, store::save);
        assertEquals("another writer", Files.readString(path));
        try (var list = Files.list(path.getParent())) {
            assertEquals(1, list.count());
        }
    }
}
