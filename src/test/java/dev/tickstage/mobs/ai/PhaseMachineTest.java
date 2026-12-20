package dev.tickstage.mobs.ai;

import dev.tickstage.mobs.config.Phase;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PhaseMachineTest {
    private static Phase at(double n) { return new Phase("phase" + n, n, Weights.DEFAULT); }
    private final List<Phase> phases = List.of(at(1), at(.75), at(.3), at(.1));
    private final PhaseMachine machine = new PhaseMachine(phases);

    @Test void phaseBoundariesAreInclusiveAndHealingCannotReenter() {
        assertFalse(machine.update(76, 100));
        assertTrue(machine.update(75, 100));
        assertEquals(at(.75), machine.current());
        assertFalse(machine.update(75, 100));
        assertFalse(machine.update(100, 100));
        assertEquals(1, machine.index());
        machine.reset();
        assertEquals(0, machine.index());
    }

    @Test void overkillSkipsAllTransitionsAndInstancesAreIsolated() {
        var other = new PhaseMachine(phases);
        assertFalse(machine.update(0, 100));
        assertFalse(machine.update(-1, 100));
        assertEquals(0, machine.index());
        assertTrue(other.update(9, 100));
        assertEquals(3, other.index());
        assertEquals(at(1), machine.current());
    }

    @Test void invalidPhaseListsAndHealthAreRejected() {
        assertThrows(IllegalArgumentException.class, () -> new PhaseMachine(List.of()));
        assertThrows(IllegalArgumentException.class, () -> new PhaseMachine(List.of(at(.1))));
        assertThrows(IllegalArgumentException.class, () -> new PhaseMachine(List.of(at(1), at(.3), at(.3))));
        assertThrows(IllegalArgumentException.class, () -> new PhaseMachine(List.of(at(1), at(Double.NaN))));
        assertThrows(IllegalArgumentException.class, () -> machine.update(20, 0));
        assertThrows(IllegalArgumentException.class, () -> machine.update(Double.NaN, 50));
    }
}
