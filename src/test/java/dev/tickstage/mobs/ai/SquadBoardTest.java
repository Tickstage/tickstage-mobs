package dev.tickstage.mobs.ai;

import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SquadBoardTest {
    private static final UUID WORLD = new UUID(10, 0);
    private static final UUID A = new UUID(0, 1), B = new UUID(0, 2);
    private static final UUID FIRST = new UUID(1, 2), SECOND = new UUID(1, 1);
    private static final Set<UUID> BOTH = Set.of(FIRST, SECOND);
    private final SquadBoard board = new SquadBoard();

    private UUID focus(long tick) {
        return board.focus(tick, WORLD, "red", "north", 0, 0, 0, 5, BOTH);
    }

    @Test void nearestVisibleOrderWinsWithInclusiveThreeDimensionalRadius() {
        board.publish(10, WORLD, "red", "north", A, FIRST, 0, 0, 1, 10);
        board.publish(10, WORLD, "red", "north", B, SECOND, 0, 4, -3, 10);
        assertEquals(FIRST, focus(10));
        assertEquals(SECOND, board.focus(10, WORLD, "red", "north", 0, 0, 0, 5, Set.of(SECOND)));
        assertNull(board.focus(10, WORLD, "red", "north", 0, 0, 0, 4.999, Set.of(SECOND)));
        assertNull(board.focus(10, WORLD, "red", "north", 0, 0, 0, 5, Set.of()));
        assertEquals(SECOND, board.focus(10, WORLD, "red", "north", 0, 4, -3, 0, BOTH));
    }

    @Test void stableTieUsesLeaderIdNotTargetIdOrPublicationOrder() {
        board.publish(10, WORLD, "red", "north", B, SECOND, 1, 0, 0, 10);
        board.publish(10, WORLD, "red", "north", A, FIRST, -1, 0, 0, 10);
        assertEquals(FIRST, focus(10));
        board.remove(B);
        board.publish(11, WORLD, "red", "north", B, SECOND, 1, 0, 0, 10);
        assertEquals(FIRST, focus(11));
    }

    @Test void replacingLeaderMovesScopeAndLeavesNoGhostOrder() {
        board.publish(10, WORLD, "red", "north", A, FIRST, 0, 0, 0, 2);
        assertNull(board.focus(10, B, "red", "north", 0, 0, 0, 5, BOTH));
        assertNull(board.focus(10, WORLD, "blue", "north", 0, 0, 0, 5, BOTH));
        assertNull(board.focus(10, WORLD, "red", "south", 0, 0, 0, 5, BOTH));
        board.publish(11, B, "blue", "south", A, SECOND, 0, 0, 0, 5);
        assertEquals(1, board.size());
        assertNull(focus(11));
        board.expire(12);
        assertEquals(SECOND, board.focus(12, B, "blue", "south", 0, 0, 0, 5, BOTH));
        board.remove(A);
        board.remove(A);
        assertEquals(0, board.size());
    }

    @Test void expiryCheckedEvenWithoutSweepAndNoFutureOrderIsVisible() {
        board.publish(7, WORLD, "red", "north", A, FIRST, 0, 0, 0, 1);
        board.publish(6, WORLD, "red", "north", B, SECOND, 2, 0, 0, 5);
        assertEquals(SECOND, focus(6));
        assertEquals(FIRST, focus(7));
        assertEquals(SECOND, focus(8));
        board.expire(8);
        assertEquals(1, board.size());
        assertNull(focus(11));
        board.expire(11);
        assertEquals(0, board.size());
    }

    @Test void deadlineDoesNotOverflow() {
        board.publish(Long.MAX_VALUE - 1, WORLD, "red", "north", A, FIRST, 0, 0, 0, 2);
        board.expire(Long.MAX_VALUE);
        assertEquals(FIRST, focus(Long.MAX_VALUE));
    }

    @Test void invalidInputsDoNotCorruptOrder() {
        board.publish(10, WORLD, "red", "north", A, FIRST, 0, 0, 0, 2);
        assertThrows(IllegalArgumentException.class,
                () -> board.publish(10, WORLD, "red", "north", A, SECOND, 0, 0, 0, 0));
        assertThrows(IllegalArgumentException.class,
                () -> board.publish(10, WORLD, "red", "north", A, SECOND, 0, Double.NaN, 0, 1));
        assertThrows(IllegalArgumentException.class,
                () -> board.focus(10, WORLD, "red", "north", 0, 0, 0, -1, BOTH));
        assertThrows(IllegalArgumentException.class,
                () -> board.focus(10, WORLD, "red", "north", 0, 0, 0, Double.NaN, BOTH));
        assertEquals(FIRST, focus(10));
    }
}
