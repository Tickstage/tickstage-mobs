package dev.tickstage.mobs.ai;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FocusTest {
    final UUID local = UUID.randomUUID(), order = UUID.randomUUID();
    final Brain brain = new Brain();
    final Brain.Policy policy = new Brain.Policy(16,32,20,2,0,0,true,false);
    Brain.Decision step(int tick, UUID focus, boolean guard, double range, boolean visible) {
        var targets = List.of(new Brain.Seen(local, 4, true), new Brain.Seen(order, range, visible));
        return brain.step(tick, 0, targets, policy, Weights.DEFAULT, ignored -> false, focus, guard);
    }
    @Test void losingDirectiveReleasesTargetLatch() {
        assertEquals(order, step(1,order,false,12,true).target());
        assertTrue(brain.directed());
        assertEquals(local, step(2,null,false,12,true).target());
        assertFalse(brain.directed());
        assertTrue(brain.threat().isEmpty());
    }
    @Test void visibilityAndRangeAreMandatory() {
        assertEquals(local, step(1,order,false,12,false).target());
        assertEquals(local, step(2,order,false,18,true).target());
    }
    @Test void guardsKeepThreatWhileAssaultFollows() {
        assertEquals(order, step(1,order,true,12,true).target());
        brain.damage(2, local, 8);
        assertEquals(local, step(2,order,true,12,true).target());
        assertEquals(order, step(3,order,false,12,true).target());
        assertEquals(local, step(4,null,false,12,true).target());
    }
}
