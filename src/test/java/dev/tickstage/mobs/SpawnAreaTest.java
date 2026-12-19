package dev.tickstage.mobs;

import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SpawnAreaTest {
    @Test void samplesUniformDisk() {
        Random rng = new Random(121);
        int inner = 0;
        for (int i=0;i<10000;i++) {
            var p=SpawnArea.sample(6, rng);
            double d=Math.hypot(p.x(), p.z());
            assertTrue(d<=6);
            if (d<=3) inner++;
        }
        assertTrue(inner>2300 && inner<2700);
    }
}
