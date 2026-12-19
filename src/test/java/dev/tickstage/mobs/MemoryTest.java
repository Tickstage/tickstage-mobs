package dev.tickstage.mobs;

import static org.junit.jupiter.api.Assertions.*;
import static dev.tickstage.mobs.MobsApi.Scope.*;
import org.junit.jupiter.api.Test;

class MemoryTest {
    @Test void scopeLifetimeAndSnapshots() {
        var data = new Memory();
        for (var scope : MobsApi.Scope.values()) assertTrue(data.write(scope, "key", 1));
        var before = data.snapshot(PHASE);
        data.nextPhase();
        assertEquals(1.0, before.get("key"));
        assertThrows(UnsupportedOperationException.class, before::clear);
        assertTrue(data.snapshot(PHASE).isEmpty());
        assertEquals(1.0, data.snapshot(COMBAT).get("key"));
        data.endCombat();
        assertTrue(data.snapshot(COMBAT).isEmpty());
        assertEquals(1.0, data.snapshot(MOB).get("key"));
    }

    @Test void bounded() {
        var data = new Memory();
        assertFalse(data.write(MOB, "x", Double.NaN));
        for (int i=0; i<64; i++) assertTrue(data.write(MOB, "key" + i, 1));
        assertFalse(data.write(MOB, "next", 1));
        assertTrue(data.write(MOB, "key0", 0));
        assertTrue(data.write(MOB, "next", 1));
    }
}
