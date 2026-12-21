package dev.tickstage.mobs;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.Location;
import org.bukkit.entity.Mob;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class CombatFacingTest {
    private final CombatFacing facing = new CombatFacing();
    private final List<Object[]> looks = new ArrayList<>();
    private final Location origin = new Location(null, 3, 60, 5);
    private final Location player = new Location(null, 6, 61, 9);
    private boolean valid = true;

    private Mob entity(Location at) {
        return (Mob) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{Mob.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "lookAt" -> { looks.add(args); yield null; }
                    case "isValid" -> valid;
                    case "isDead" -> false;
                    case "getWorld" -> null;
                    case "getX" -> at.getX();
                    case "getY" -> at.getY();
                    case "getZ" -> at.getZ();
                    case "getEyeHeight" -> 1.8;
                    default -> throw new AssertionError(method);
                });
    }

    @Test void refreshesLookAcrossAllFiveTicksWithoutAnotherDecision() {
        Mob mob = entity(origin), target = entity(player);
        facing.track(target);
        for (int i = 0; i < 5; i++) facing.update(mob);
        assertEquals(5, looks.size());
        for (Object[] look : looks) {
            assertSame(target, look[0]);
            assertEquals(CombatFacing.TURN_PER_TICK, look[1]);
        }
        valid = false;
        facing.update(mob);
        assertFalse(facing.active());
        assertEquals(5, looks.size());
    }

    @Test void lockKeepsOriginalBearingDespiteKnockbackAndTargetMovement() {
        Mob mob = entity(origin), target = entity(player);
        facing.track(target);
        facing.lock(origin, player);
        player.add(10, 0, -20);
        origin.add(2, 0, 3);
        facing.update(mob);
        assertArrayEquals(new Object[]{8d, 61.8, 12d, CombatFacing.TURN_PER_TICK, 60f}, looks.getFirst());
        facing.track(target);
        facing.update(mob);
        assertSame(target, looks.getLast()[0]);
        facing.clear();
        facing.update(mob);
        assertEquals(2, looks.size());
        assertFalse(facing.active());
    }

    @Test void overlappingTargetsDoNotCauseAnArbitraryHalfTurn() {
        Mob mob = entity(origin);
        facing.track(entity(origin.clone().add(.1, 2, -.1)));
        facing.update(mob);
        facing.lock(origin, origin);
        facing.update(mob);
        assertTrue(looks.isEmpty());
    }
}
