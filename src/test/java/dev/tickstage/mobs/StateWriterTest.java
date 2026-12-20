package dev.tickstage.mobs;

import java.io.IOException;
import java.util.ArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class StateWriterTest {
    @Test void waitsForPreviousWriteBeforeFinalSnapshotAndReportsFailures() throws Exception {
        var order = new ArrayList<String>();
        var logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.setFilter(record -> {
            if (record.getLevel() == Level.SEVERE) order.add(record.getThrown().getMessage());
            return false;
        });
        var writer = new StateWriter(logger);
        var release = new CountDownLatch(1);
        writer.checkpoint(() -> {
            try {
                assertTrue(release.await(5, TimeUnit.SECONDS));
            } catch (InterruptedException error) {
                throw new AssertionError(error);
            }
            throw new IOException("rewards refused");
        }, () -> order.add("spawns"));
        assertFalse(writer.ready());
        release.countDown();
        writer.await();
        assertTrue(writer.ready());
        writer.checkpoint(() -> order.add("last rewards"), () -> order.add("last spawns"));
        writer.await();
        assertEquals(java.util.List.of("rewards refused", "spawns", "last rewards", "last spawns"), order);
    }
}
