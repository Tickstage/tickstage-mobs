package dev.tickstage.mobs.ai;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SummonsTest {
    private final Summons summons = new Summons();
    private static UUID id(int i) { return new UUID(0, i); }

    @Test void rejectsCyclesAndDuplicatedOwnershipWithoutChangingLinks() {
        assertFalse(summons.register(id(1), id(1)));
        assertTrue(summons.register(id(1), id(2)));
        assertTrue(summons.register(id(2), id(3)));
        assertFalse(summons.register(id(3), id(1)));
        assertFalse(summons.register(id(1), id(2)));
        assertFalse(summons.register(id(4), id(2)));
        assertNull(summons.owner(id(1)));
        assertEquals(id(1), summons.owner(id(2)));
        assertEquals(id(2), summons.owner(id(3)));
        assertTrue(summons.children(id(4)).isEmpty());
    }

    @Test void depthLimitAlsoAppliesToTreesBuiltFromLeavesUpward() {
        assertTrue(summons.register(id(2), id(3)));
        assertTrue(summons.register(id(3), id(4)));
        assertTrue(summons.register(id(1), id(2)));
        assertFalse(summons.register(id(4), id(5)));
        assertFalse(summons.register(id(0), id(1)));
        assertNull(summons.owner(id(1)));
        assertEquals(List.of(id(4), id(3), id(2)), summons.remove(id(1)));
    }

    @Test void siblingLimitIsPerOwnerAndRetirementReleasesOneSlot() {
        for (int i = 1; i <= 8; i++) assertTrue(summons.register(id(0), id(i)));
        var snapshot = summons.children(id(0));
        assertFalse(summons.register(id(0), id(9)));
        assertTrue(summons.register(id(1), id(10)));
        assertTrue(summons.remove(id(2)).isEmpty());
        assertTrue(summons.register(id(0), id(9)));
        assertFalse(summons.register(id(0), id(11)));
        assertTrue(snapshot.contains(id(2)));
        assertFalse(snapshot.contains(id(9)));
        assertThrows(UnsupportedOperationException.class, snapshot::clear);
    }

    @Test void removingBranchPreservesSiblingsAndUnlinksBeforeCallbacks() {
        assertTrue(summons.register(id(1), id(2)));
        assertTrue(summons.register(id(1), id(3)));
        assertTrue(summons.register(id(2), id(4)));
        assertTrue(summons.register(id(2), id(5)));
        assertTrue(summons.register(id(4), id(6)));
        var removed = summons.remove(id(2));
        assertEquals(List.of(id(6), id(4), id(5)), removed);
        assertThrows(UnsupportedOperationException.class, removed::clear);
        assertNull(summons.owner(id(2)));
        for (var retired : removed) {
            assertNull(summons.owner(retired));
            assertTrue(summons.children(retired).isEmpty());
            assertTrue(summons.remove(retired).isEmpty());
        }
        assertTrue(summons.remove(id(2)).isEmpty());
        assertEquals(List.of(id(3)), summons.children(id(1)));
        assertEquals(id(1), summons.owner(id(3)));
        assertTrue(summons.register(id(3), id(2)));
    }
}
