package dev.tickstage.mobs.config;

import static org.junit.jupiter.api.Assertions.*;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SpawnStoreTest {
    @TempDir Path directory;

    private SpawnScheduler scheduler(int size) {
        var scheduler = new SpawnScheduler();
        scheduler.reload(Map.of("ruins:gate", new SpawnPoint("ruins:gate", "guard", "world",
                10, 64, 8, 100, 20, 16, 0, size)));
        return scheduler;
    }

    private static int spawn(SpawnScheduler scheduler, long tick) {
        return scheduler.tick(tick, p -> true, p -> 0, p -> true);
    }

    @Test void checkpointKeepsCountdownAtCaptureTime() throws IOException {
        var file = directory.resolve("spawn-state.tsv");
        var store = new SpawnStore(file);
        var source = scheduler(1);
        store.load(source, 0);
        assertEquals(1, spawn(source, 0));
        var checkpoint = store.snapshot(source, 80);
        assertEquals(1, spawn(source, 100));
        checkpoint.write();
        var next = scheduler(1);
        new SpawnStore(file).load(next, 0);
        assertEquals(0, spawn(next, 19));
        assertEquals(1, spawn(next, 20));
    }

    @Test void restartUsesRemainingDelayAndIgnoresUnrelatedPoints() throws IOException {
        var file = directory.resolve("nested/spawn-state.tsv");
        var writer = new SpawnStore(file);
        var old = scheduler(3);
        writer.load(old, 0);
        assertEquals(3, spawn(old, 100));
        writer.save(old, 145);
        var next = scheduler(3);
        var reader = new SpawnStore(file);
        reader.load(next, 1000);
        assertEquals(0, spawn(next, 1054));
        assertEquals(3, spawn(next, 1055));
        reader.save(next, 1055);
        var removed = new SpawnScheduler();
        new SpawnStore(file).load(removed, 0);
        removed.reload(Map.of("ruins:gate", new SpawnPoint("ruins:gate", "guard", "world",
                10, 64, 8, 100, 20, 16)));
        assertEquals(1, spawn(removed, 1));
    }

    @Test void restartResumesPartialWaveAndFailureBackoff() throws IOException {
        var file = directory.resolve("spawn-state.tsv");
        var writer = new SpawnStore(file);
        var old = scheduler(13);
        writer.load(old, 0);
        assertEquals(8, spawn(old, 12));
        writer.save(old, 12);
        var second = scheduler(13);
        var reader = new SpawnStore(file);
        reader.load(second, 0);
        assertEquals(0, second.tick(1, p -> true, p -> 0, p -> false));
        reader.save(second, 10);
        var third = scheduler(13);
        new SpawnStore(file).load(third, 0);
        assertEquals(0, spawn(third, 10));
        assertEquals(5, spawn(third, 11));
        assertEquals(0, spawn(third, 12));
    }

    @Test void corruptedInputNeverOverwritten() throws IOException {
        var file = directory.resolve("spawn-state.tsv");
        var scheduler = scheduler(1);
        var store = new SpawnStore(file);
        store.load(scheduler, 0);
        spawn(scheduler, 3);
        store.save(scheduler, 10);
        String good = Files.readString(file);
        for (String bad : new String[] {"", "invalid\n", good.replace("gate", "door"), good.substring(0, good.length() - 1)}) {
            Files.writeString(file, bad);
            assertThrows(IOException.class, () -> store.load(scheduler(1), 0));
            assertThrows(IOException.class, () -> store.save(scheduler, 10));
            assertEquals(bad, Files.readString(file));
        }
    }

    @Test void refusesToClobberAnExternalChangeAndCleansTemporaryFile() throws IOException {
        var file = directory.resolve("spawn-state.tsv");
        var store = new SpawnStore(file);
        var scheduler = scheduler(1);
        assertThrows(IOException.class, () -> store.save(scheduler, 0));
        store.load(scheduler, 0);
        Files.writeString(file, "external");
        assertThrows(IOException.class, () -> store.save(scheduler, 1));
        assertEquals("external", Files.readString(file));
        try (var list = Files.list(directory)) {
            assertEquals(1, list.count());
        }
    }

    @Test void emptyFileFormatRoundTrips() throws IOException {
        var file = directory.resolve("spawn-state.tsv");
        var store = new SpawnStore(file);
        var scheduler = scheduler(1);
        store.load(scheduler, 0);
        store.save(scheduler, 0);
        store.save(scheduler, 1);
        var next = scheduler(1);
        new SpawnStore(file).load(next, 0);
        assertEquals(1, spawn(next, 0));
    }
}
