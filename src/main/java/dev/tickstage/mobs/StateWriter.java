package dev.tickstage.mobs;

import java.io.IOException;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class StateWriter {
    public interface Snapshot {
        void write() throws IOException;
    }

    private final Logger logger;
    private CompletableFuture<Void> pending = CompletableFuture.completedFuture(null);

    StateWriter(Logger logger) { this.logger = logger; }

    void checkpoint(Snapshot rewards, Snapshot spawns) {
        if (!ready()) throw new IllegalStateException("State save still running");
        pending = CompletableFuture.runAsync(() -> {
            write("reward counters", rewards);
            write("spawn countdowns", spawns);
        }, Thread::startVirtualThread);
    }

    boolean ready() { return pending.isDone(); }

    void await() { pending.join(); }

    private void write(String name, Snapshot snapshot) {
        try {
            snapshot.write();
        } catch (IOException | RuntimeException error) {
            logger.log(Level.SEVERE, "Cannot save " + name, error);
        }
    }
}
