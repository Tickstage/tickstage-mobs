package dev.tickstage.mobs.ai;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ReplayTest {
    private static final String POLICY = "policy 12 30 20 2 0 8 0.05 1.25";
    private static final String A = "00000000-0000-0000-0000-000000000001";

    private String replay(String... lines) {
        var output = new ByteArrayOutputStream();
        Replay.run(List.of(lines), new PrintStream(output));
        return output.toString(StandardCharsets.UTF_8);
    }

    @Test void replayIsDeterministicAndIncludesScores() {
        String[] scene = { "# comment", POLICY, "damage 0 " + A + " 12",
                "step 20 0 1 1 COMBAT CAST " + A + " " + A + ":7:1",
                "step 21 0 1 0 COMBAT WAIT * " + A + ":1:0",
                "step 40 3 1 1 RETURNING RETURN_HOME -", "step 42 1 1 0 IDLE WAIT -" };
        String first = replay(scene);
        assertEquals(first, replay(scene));
        assertTrue(first.contains("cast_ready"));
        assertTrue(first.contains("lost_sight"));
        assertEquals(4, first.lines().count());
    }

    @Test void updatesWeightsWithoutResettingCombat() {
        String result = replay(POLICY, "weights 2 1 1 1 1", "step 1 0 1 1 COMBAT MELEE * " + A + ":1:1",
                "weights 0 1 1 1 1", "step 2 0 1 1 COMBAT CAST * " + A + ":1:1",
                "step 3 0 1 0 COMBAT WAIT * " + A + ":1:1");
        assertEquals(3, result.lines().count());
        assertThrows(IllegalArgumentException.class, () -> replay(POLICY, "weights 1 1 1 1 -1"));
    }

    @Test void rejectsBrokenAssertionsWithSourceLocation() {
        var error = assertThrows(IllegalArgumentException.class,
                () -> replay(POLICY, "", "step 0 0 1 0 IDLE CAST -"));
        assertTrue(error.getMessage().contains("line 3: action expected CAST, got WAIT"));
        assertThrows(IllegalArgumentException.class, () -> replay(POLICY));
        assertThrows(IllegalArgumentException.class, () -> replay(POLICY, "step 0 0 1 2 * * -"));
        assertThrows(IllegalArgumentException.class, () -> replay(POLICY, "step 0 0 1 1 * * * " + A + ":2:0 " + A + ":3:1"));
    }
}
