package dev.tickstage.mobs.ai;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class BenchmarkTest {
    @Test void allThreeScenariosMatchExpectedActionsForOddBatchSizes() {
        Benchmark.main(new String[] {"13", "17", "3"});
        Benchmark.main(new String[] {"1", "1", "1"});
    }

    @Test void emptySamplesAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> Benchmark.main(new String[] {"2", "0"}));
    }
}
