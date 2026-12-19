package dev.tickstage.mobs.skill;

import org.bukkit.Location;
import org.bukkit.plugin.ServicesManager;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SkillBridgeTest {
    private final UUID caster = UUID.randomUUID();
    private final UUID target = UUID.randomUUID();
    private final UUID world = UUID.randomUUID();
    private Service service;

    public record Vector(double x, double y, double z) {}
    public record Ground(UUID world, Vector position, float yaw) {}
    enum Result { ACCEPTED, COOLDOWN }

    public interface Legacy {
        int maxLevel(String id);
        long cooldownRemaining(UUID caster, String id);
        Result cast(UUID caster, UUID target, String id, int level);
        Result castAt(UUID caster, Ground point, String id, int level);
        boolean cancel(UUID caster);
    }

    public interface Current extends Legacy {
        int clearOwned(UUID owner);
    }

    public record Handle(int value) { public long startedAt() { return 7; } }
    public record Tracked(Result result, Handle handle) {}
    public enum Phase { PREPARING, ENDED }
    public record State(Phase phase, Result result, int objects, int zones,
                        int projectiles, int effects, long releasedAt, long endedAt) {}

    public interface Tracking extends Current {
        Tracked castTracked(UUID actor, UUID target, String id, int level);
        Tracked castAtTracked(UUID actor, Ground ground, String id, int level);
        State status(Handle handle);
        boolean clearCast(Handle handle);
    }

    private static final class Service implements Tracking {
        private final Handle handle = new Handle(11);
        private State state;
        private Handle cleared;
        private Runnable duringSubmit;

        public Tracked castTracked(UUID actor, UUID enemy, String id, int level) {
            if (duringSubmit != null) duringSubmit.run();
            return new Tracked(cast(actor, enemy, id, level), handle);
        }

        public Tracked castAtTracked(UUID actor, Ground where, String id, int level) {
            return new Tracked(castAt(actor, where, id, level), null);
        }

        public State status(Handle query) {
            return query == handle ? state : null;
        }

        public boolean clearCast(Handle query) {
            cleared = query;
            return query == handle;
        }

        private UUID caster, target;
        private Ground point;
        private int calls, level;
        private boolean cancelled, fail;

        public int maxLevel(String id) {
            if (!"known".equals(id)) throw new IllegalArgumentException("unknown skill");
            return 4;
        }

        public long cooldownRemaining(UUID actor, String id) {
            maxLevel(id);
            return 22L;
        }

        public Result cast(UUID actor, UUID enemy, String id, int level) {
            calls++;
            if (fail) throw new IllegalStateException("failed after payment");
            caster = actor;
            target = enemy;
            this.level = level;
            return Result.ACCEPTED;
        }

        public Result castAt(UUID actor, Ground where, String id, int level) {
            calls++;
            caster = actor;
            point = where;
            this.level = level;
            return Result.COOLDOWN;
        }

        public boolean cancel(UUID owner) {
            cancelled = true;
            return true;
        }

        public int clearOwned(UUID owner) {
            caster = owner;
            return 3;
        }
    }

    private SkillBridge bridge(Class<?> type) {
        var manager = (ServicesManager) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{ServicesManager.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getKnownServices" -> service == null ? List.of() : List.of(String.class, type);
                    case "load" -> args[0] == type ? service : null;
                    default -> throw new AssertionError("Unexpected call " + method);
                });
        return new SkillBridge(manager, type.getName());
    }

    @Test void unavailableDoesNotGrantReadinessAndReplacementUsesFreshService() {
        var bridge = bridge(Current.class);
        assertFalse(bridge.available());
        assertFalse(bridge.hasSkill("known"));
        assertEquals(-1, bridge.cooldownRemaining(caster, "known"));
        assertEquals("UNAVAILABLE", bridge.cast(caster, target, "known", 1));
        assertFalse(bridge.cancel(caster));
        assertEquals(-1, bridge.clearOwned(caster));

        var old = service = new Service();
        assertTrue(bridge.available());
        assertTrue(bridge.hasSkill("known"));
        assertFalse(bridge.hasSkill("missing"));
        assertEquals(4, bridge.maxLevel("known"));
        assertEquals(22, bridge.cooldownRemaining(caster, "known"));
        assertEquals(-1, bridge.cooldownRemaining(caster, "missing"));
        assertEquals("ACCEPTED", bridge.cast(caster, target, "known", 3));
        assertEquals(caster, old.caster);
        assertEquals(target, old.target);
        assertEquals(3, old.level);

        service = new Service();
        assertTrue(bridge.cancel(caster));
        assertFalse(old.cancelled);
        assertTrue(service.cancelled);
        service = null;
        assertFalse(bridge.available());
        assertEquals("UNAVAILABLE", bridge.cast(caster, target, "known", 3));
        assertEquals(1, old.calls);
        service = new Service();
        assertEquals(3, bridge.clearOwned(caster));
        assertEquals(caster, service.caster);
    }

    @Test void pointUsesRealCoordinatesAndRetainsSkillRejection() {
        service = new Service();
        var bridge = bridge(Current.class);
        assertEquals("INVALID_TARGET", bridge.castAt(caster, new Location(null, 1, 2, 3), "known", 1));
        assertEquals("INVALID_TARGET", bridge.castAt(caster, world, Double.NaN, 2, 3, 0, "known", 1));
        assertEquals("COOLDOWN", bridge.castAt(caster, world, 1.25, 2, -3.5, 75f, "known", 2));
        assertEquals(1, service.calls);
        assertEquals(new Ground(world, new Vector(1.25, 2, -3.5), 75f), service.point);
        assertEquals(caster, service.caster);
        assertEquals(2, service.level);
    }

    @Test void noRetryAfterUnknownOutcomeAndNoFalseCleanupOnLegacy() {
        service = new Service();
        var bridge = bridge(Legacy.class);
        service.fail = true;
        assertEquals("ERROR", bridge.cast(caster, target, "known", 1));
        assertEquals(1, service.calls);
        assertEquals(-1, bridge.clearOwned(caster));
        assertTrue(service.cancelled);
    }

    @Test void incompatibleInterfaceDoesNotBreakMobOnlyMode() {
        service = new Service();
        var bridge = bridge(Runnable.class);
        assertFalse(bridge.available());
        assertEquals("ERROR", bridge.cast(caster, target, "known", 1));
        assertEquals(0, service.calls);
    }

    @Test void tracksTimelineAndSurvivingObjectsWithoutConfusingServiceGenerations() {
        service = new Service();
        var bridge = bridge(Tracking.class);
        var request = bridge.castTracked(caster, target, "known", 1);
        assertEquals("ACCEPTED", request.result());
        assertNotNull(request.ticket());
        service.state = new State(Phase.PREPARING, Result.ACCEPTED, 0, 0, 0, 0, -1, -1);
        assertFalse(bridge.status(request.ticket()).finished());
        assertFalse(bridge.status(request.ticket()).drained());
        service.state = new State(Phase.ENDED, Result.ACCEPTED, 1, 2, 3, 4, 9, 10);
        var snapshot = bridge.status(request.ticket());
        assertEquals(new SkillBridge.Snapshot("ENDED", "ACCEPTED", 1, 2, 3, 4, 9, 10), snapshot);
        assertTrue(bridge.trackingAvailable());
        assertEquals(102L, request.ticket().releaseTick(100, 105, snapshot));
        assertTrue(snapshot.finished());
        assertFalse(snapshot.drained());
        assertTrue(bridge.clearCast(request.ticket()));
        assertSame(service.handle, service.cleared);
        service.state = new State(Phase.ENDED, Result.ACCEPTED, 0, 0, 0, 0, 9, 10);
        assertTrue(bridge.status(request.ticket()).drained());
        service = new Service();
        assertNull(bridge.status(request.ticket()));
        assertFalse(bridge.clearCast(request.ticket()));
        assertNull(service.cleared);
    }

    @Test void trackingRefusesNestedDispatchAndDoesNotRetryRejectedPoint() {
        service = new Service();
        var bridge = bridge(Tracking.class);
        service.duringSubmit = () -> {
            assertEquals("BUSY", bridge.cast(caster, target, "known", 2));
            assertEquals(-1, bridge.clearOwned(caster));
            assertFalse(bridge.cancel(caster));
        };
        assertEquals("ACCEPTED", bridge.castTracked(caster, target, "known", 1).result());
        assertEquals(1, service.calls);
        var rejected = bridge.castAtTracked(caster, world, 1, 2, 3, 25, "known", 1);
        assertEquals("COOLDOWN", rejected.result());
        assertNull(rejected.ticket());
        assertEquals(2, service.calls);
        assertFalse(service.cancelled);
        assertEquals(3, bridge.clearOwned(caster));
    }

    @Test void legacyAdmissionNeverInventsATicket() {
        service = new Service();
        var bridge = bridge(Legacy.class);
        var request = bridge.castTracked(caster, target, "known", 1);
        assertEquals("ACCEPTED", request.result());
        assertNull(request.ticket());
        assertNull(bridge.status(request.ticket()));
        assertFalse(bridge.clearCast(request.ticket()));
        assertEquals(1, service.calls);
    }
}
