package dev.tickstage.mobs.capture;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class RecordingTest {
    private static final String TRACE = "首领 \"boss\"\n</script><script>test & trace";
    private final Recording recording = new Recording("demo:guardian", 120, 50);

    private static void frame(Recording log, long tick) {
        log.add(tick, 1, -60, 3, 74, "COMBAT", "patrol", "CAST", "ACTIVE",
                "target", 5.25, -.5, TRACE);
    }

    private JsonObject parsed() {
        return JsonParser.parseString(recording.json()).getAsJsonObject();
    }

    @Test void tracePreservesPhaseAndNetHealthChangesSeparately() {
        frame(recording,50);
        recording.add(54,1,-60,3,60,"COMBAT","fire","CAST","ACTIVE","target",5.25,-.5,TRACE);
        var events=JsonParser.parseString(recording.traceJson()).getAsJsonArray();
        assertEquals(3,events.size());
        assertEquals("fire",events.get(1).getAsJsonObject().get("value").getAsString());
        assertEquals(14,events.get(2).getAsJsonObject().get("amount").getAsDouble());
    }

    @Test void encodesRelativeTicksCompleteSchemaAndEscapedStrings() {
        frame(recording, 50);
        frame(recording, 68);
        var data = parsed();
        assertEquals(Set.of("format", "template", "maxHealth", "frames"), data.keySet());
        assertEquals("tickstage.mobs.replay.v1", data.get("format").getAsString());
        assertEquals("demo:guardian", data.get("template").getAsString());
        assertEquals(120, data.get("maxHealth").getAsDouble());
        var frames = data.getAsJsonArray("frames");
        assertEquals(0, frames.get(0).getAsJsonObject().get("tick").getAsLong());
        var second = frames.get(1).getAsJsonObject();
        assertEquals(Set.of("tick","x","y","z","health","state","phase","action","tier","target",
                "targetX","targetY","targetZ","routine","trace"), second.keySet());
        assertEquals(18, second.get("tick").getAsLong());
        assertEquals("ACTIVE", second.get("tier").getAsString());
        assertEquals(5.25, second.get("targetX").getAsDouble());
        assertEquals(-.5, second.get("targetZ").getAsDouble());
        assertEquals(TRACE, second.get("trace").getAsString());
        assertFalse(recording.json().contains("</script>"));
    }

    @Test void recordsTargetHeightAndRoutineWithoutLeakingHiddenHeight() {
        recording.add(50, 0, 1, 2, 80, "COMBAT", "one", "WAIT", "ACTIVE", "p", 3d, 5d, 7d, "RUNNING", "");
        recording.add(51, 0, 1, 2, 80, "COMBAT", "one", "WAIT", "ACTIVE", "p", null, 5d, null, "IDLE", "");
        var frames = parsed().getAsJsonArray("frames");
        assertEquals(5, frames.get(0).getAsJsonObject().get("targetY").getAsDouble());
        assertEquals("RUNNING", frames.get(0).getAsJsonObject().get("routine").getAsString());
        assertTrue(frames.get(1).getAsJsonObject().get("targetY").isJsonNull());
    }

    @Test void missingTargetAndInvalidCoordinatesHaveExplicitNulls() {
        recording.add(51, 0, 0, 0, 100, "IDLE", "one", "WAIT", "SLEEP", null, null, null, "");
        recording.add(54, 0, 0, 0, 80, "COMBAT", "one", "WAIT", "ACTIVE", "hidden", 5d, Double.NaN, "");
        var frames = parsed().getAsJsonArray("frames");
        assertTrue(frames.get(0).getAsJsonObject().get("target").isJsonNull());
        for (var item : frames) {
            assertTrue(item.getAsJsonObject().get("targetX").isJsonNull());
            assertTrue(item.getAsJsonObject().get("targetZ").isJsonNull());
        }
    }

    @Test void dropsLateAndInvalidSamplesWithoutPoisoningLaterExport() {
        frame(recording, 49);
        frame(recording, 51);
        frame(recording, 50);
        recording.add(60, Double.POSITIVE_INFINITY, 0, 0, 30, "", "", "", "", null, null, null, "");
        recording.add(61, 0, 0, 0, Double.NaN, "", "", "", "", null, null, null, "");
        frame(recording, 63);
        assertEquals(2, recording.size());
        assertEquals(13, parsed().getAsJsonArray("frames").get(1).getAsJsonObject().get("tick").getAsLong());
    }

    @Test void terminalFrameReplacesSameTickDecision() {
        frame(recording, 50);
        recording.add(50, 0, 1, 2, 0, "DEAD", "low", "WAIT", "ACTIVE", null, null, null, "");
        assertEquals(1, recording.size());
        assertEquals("DEAD", parsed().getAsJsonArray("frames").get(0).getAsJsonObject().get("state").getAsString());
    }

    @Test void boundedPrefixDoesNotRollOver() {
        for (int i = 0; i < 1199; i++) frame(recording, 50 + i);
        assertFalse(recording.full());
        frame(recording, 1249);
        assertTrue(recording.full());
        frame(recording, 1250);
        assertEquals(1200, recording.size());
        var frames = parsed().getAsJsonArray("frames");
        assertEquals(1200, frames.size());
        assertEquals(1199, frames.get(1199).getAsJsonObject().get("tick").getAsLong());
    }

    @Test void uniqueSafePathsAndImmutableExports(@TempDir Path base) throws Exception {
        var log = new Recording("../外来/名称", 100, 0);
        Path folder = base.resolve("nested/captures");
        frame(log, 0);
        String before = log.json();
        Path first = log.save(folder);
        frame(log, 1);
        Path second = log.save(folder);
        assertNotEquals(first, second);
        assertEquals(folder, first.getParent());
        assertTrue(first.getFileName().toString().matches("replay-[0-9]+\\.json"));
        assertEquals(before, Files.readString(first));
        assertEquals(log.json(), Files.readString(second));
        assertThrows(IOException.class, () -> log.save(first));
        assertEquals(before, Files.readString(first));
        try (var files = Files.list(folder)) { assertEquals(2, files.count()); }
    }

    @Test void workerSnapshotsAreCompleteOrderedPrefixes() throws Exception {
        frame(recording, 50);
        try (var worker = Executors.newSingleThreadExecutor()) {
            var snapshot = worker.submit(recording::json);
            for (int i = 1; i < 100; ++i) frame(recording, 50 + i);
            var frames = JsonParser.parseString(snapshot.get()).getAsJsonObject().getAsJsonArray("frames");
            assertTrue(frames.size() >= 1 && frames.size() <= 100);
            for (int i = 0; i < frames.size(); i++)
                assertEquals(i, frames.get(i).getAsJsonObject().get("tick").getAsLong());
        }
        assertEquals(100, recording.size());
    }
}
