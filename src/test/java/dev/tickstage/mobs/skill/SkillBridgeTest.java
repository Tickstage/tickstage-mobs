package dev.tickstage.mobs.skill;

import org.bukkit.Location;
import org.bukkit.plugin.ServicesManager;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import dev.tickstage.mobs.config.SkillRule;

import static org.junit.jupiter.api.Assertions.*;

class SkillBridgeTest {
    private final UUID caster = UUID.randomUUID();
    private final UUID target = UUID.randomUUID();
    private final UUID world = UUID.randomUUID();
    private Service service;

    public record Vector(double x, double y, double z) {}
    public record Ground(UUID world, Vector position, float yaw) {}
    enum Result { ACCEPTED, COOLDOWN }

    public record Handle(int value) { public long startedAt() { return 7; } }
    public record Tracked(Result result, Handle handle) {}
    public enum Phase { PREPARING, ENDED }
    public record State(Phase phase, Result result, int objects, int zones,
                        int projectiles, int effects, long releasedAt, long endedAt) {}

    public interface Tracking {
        int maxLevel(String id);
        double range(String id, int level);
        String targetType(String id);
        long cooldownRemaining(UUID caster, String id);
        boolean interruptCast(Handle handle);
        int clearOwned(UUID caster);
        Tracked castTracked(UUID actor, UUID target, String id, int level, BooleanSupplier permit, Predicate<UUID> recipients);
        Tracked castAtTracked(UUID actor, Ground ground, String id, int level, BooleanSupplier permit, Predicate<UUID> recipients);
        State status(Handle handle);
        boolean clearCast(Handle handle);
    }

    private static final class Service implements Tracking {
        private Handle handle = new Handle(11);
        private State state;
        private Handle cleared;
        private Runnable duringSubmit;
        private BooleanSupplier permit;
        private Predicate<UUID> recipients;
        public String targetType(String id) { return id.equals("known") ? "aim" : ""; }
        public double range(String id, int level) { return 16; }

        public Tracked castTracked(UUID actor, UUID enemy, String id, int level, BooleanSupplier permit, Predicate<UUID> recipients) {
            this.permit = permit;
            this.recipients = recipients;
            if (duringSubmit != null) duringSubmit.run();
            return new Tracked(cast(actor, enemy, id, level), handle);
        }

        public Tracked castAtTracked(UUID actor, Ground where, String id, int level, BooleanSupplier permit, Predicate<UUID> recipients) {
            this.permit = permit;
            this.recipients = recipients;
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
            if (!"known".equals(id)) return 0;
            return 4;
        }

        public long cooldownRemaining(UUID actor, String id) {
            if (maxLevel(id) == 0) return -1;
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

        public boolean interruptCast(Handle owner) {
            if (owner != handle) return false;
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
        var bridge = bridge(Tracking.class);
        assertFalse(bridge.available());
        assertEquals(-1, bridge.cooldownRemaining(caster, "known"));
        assertEquals("UNAVAILABLE", bridge.castTracked(caster, target, "known", 1, () -> true, p -> true).result());
        assertFalse(bridge.interruptCast(null));
        assertEquals(-1, bridge.clearOwned(caster));

        var old = service = new Service();
        assertTrue(bridge.available());
        assertEquals(22, bridge.cooldownRemaining(caster, "known"));
        assertEquals(-1, bridge.cooldownRemaining(caster, "missing"));
        var oldCast = bridge.castTracked(caster, target, "known", 3, () -> true, p -> true);
        assertEquals("ACCEPTED", oldCast.result());
        assertEquals(caster, old.caster);
        assertEquals(target, old.target);
        assertEquals(3, old.level);

        service = new Service();
        assertFalse(bridge.interruptCast(oldCast.ticket()));
        assertFalse(service.cancelled);
        var current = bridge.castTracked(caster, target, "known", 3, () -> true, p -> true);
        assertTrue(bridge.interruptCast(current.ticket()));
        assertFalse(old.cancelled);
        assertTrue(service.cancelled);
        service = null;
        assertFalse(bridge.available());
        assertEquals("UNAVAILABLE", bridge.castTracked(caster, target, "known", 3, () -> true, p -> true).result());
        assertEquals(1, old.calls);
        service = new Service();
        assertEquals(3, bridge.clearOwned(caster));
        assertEquals(caster, service.caster);
    }

    @Test void pointRejectsAnUnloadedWorld() {
        service = new Service();
        assertEquals("INVALID_TARGET", bridge(Tracking.class).castAtTracked(caster,
                new Location(null, 1, 2, 3), "known", 1, () -> true, p -> true).result());
        assertEquals(0, service.calls);
    }

    @Test void noRetryAfterUnknownOutcome() {
        service = new Service();
        var bridge = bridge(Tracking.class);
        service.fail = true;
        assertEquals("ERROR", bridge.castTracked(caster, target, "known", 1, () -> true, p -> true).result());
        assertEquals(1, service.calls);
        assertEquals(3, bridge.clearOwned(caster));
    }

    @Test void incompatibleInterfaceDoesNotBreakMobOnlyMode() {
        service = new Service();
        var bridge = bridge(Runnable.class);
        assertFalse(bridge.available());
        assertEquals("ERROR", bridge.castTracked(caster, target, "known", 1, () -> true, p -> true).result());
        assertEquals(0, service.calls);
    }

    @Test void tracksTimelineAndSurvivingObjectsWithoutConfusingServiceGenerations() {
        service = new Service();
        var bridge = bridge(Tracking.class);
        var request = bridge.castTracked(caster, target, "known", 1, () -> true, p -> true);
        assertEquals("ACCEPTED", request.result());
        assertNotNull(request.ticket());
        service.state = new State(Phase.PREPARING, Result.ACCEPTED, 0, 0, 0, 0, -1, -1);
        assertFalse(bridge.status(request.ticket()).finished());
        assertFalse(bridge.status(request.ticket()).drained());
        service.state = new State(Phase.ENDED, Result.ACCEPTED, 1, 2, 3, 4, 9, 10);
        var snapshot = bridge.status(request.ticket());
        assertEquals(new SkillBridge.Snapshot("ENDED", "ACCEPTED", 1, 2, 3, 4, 9, 10), snapshot);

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
            assertEquals("BUSY", bridge.castTracked(caster, target, "known", 2, () -> true, p -> true).result());
            assertEquals(-1, bridge.clearOwned(caster));
            assertFalse(bridge.interruptCast(null));
        };
        assertEquals("ACCEPTED", bridge.castTracked(caster, target, "known", 1, () -> true, p -> true).result());
        assertEquals(1, service.calls);
        assertFalse(service.cancelled);
        assertEquals(3, bridge.clearOwned(caster));
    }

    private static SkillRule rule(String id, String type, int level, double range) {
        return new SkillRule(id, level, type, 0, range, 0, 0, 0, 1, "", 0);
    }

    @Test void validatesAndForwardsLivePermit() {
        service = new Service();
        var bridge = bridge(Tracking.class);
        assertNull(bridge.problem(rule("known", "aim", 1, 16)));
        assertEquals("missing skill", bridge.problem(rule("missing", "aim", 1, 16)));
        assertNotNull(bridge.problem(rule("known", "point", 1, 16)));
        assertNotNull(bridge.problem(rule("known", "aim", 5, 16)));
        assertNotNull(bridge.problem(rule("known", "aim", 1, 16.01)));
        var live = new java.util.concurrent.atomic.AtomicBoolean(true);
        assertNotNull(bridge.castTracked(caster, null, "known", 1, live::get, p -> true).ticket());
        assertNull(service.target);
        live.set(false);
        assertFalse(service.permit.getAsBoolean());
        assertEquals("REVOKED", bridge.castTracked(caster, null, "known", 1, live::get, p -> true).result());
        assertEquals(1, service.calls);
    }

    @Test void liveProtectionFailsClosedAndCannotOutliveCast() {
        service = new Service();
        var bridge = bridge(Tracking.class);
        var live = new java.util.concurrent.atomic.AtomicBoolean(true);
        var allowed = new java.util.HashSet<UUID>();
        bridge.castTracked(caster, null, "known", 1, live::get, id -> {
            if (id.equals(caster)) throw new IllegalStateException();
            return allowed.contains(id);
        });
        assertFalse(service.recipients.test(target));
        allowed.add(target);
        assertTrue(service.recipients.test(target));
        assertFalse(service.recipients.test(caster));
        assertFalse(service.recipients.test(null));
        allowed.clear();
        assertFalse(service.recipients.test(target));
        allowed.add(target);
        live.set(false);
        assertFalse(service.recipients.test(target));
    }

    @Test void staleHandleDoesNotInterruptTheNextCastOnTheSameProvider() {
        service = new Service();
        var bridge = bridge(Tracking.class);
        var first = bridge.castTracked(caster, null, "known", 1, () -> true, id -> true);
        service.handle = new Handle(12);
        var second = bridge.castTracked(caster, null, "known", 1, () -> true, id -> true);
        assertFalse(bridge.interruptCast(first.ticket()));
        assertFalse(service.cancelled);
        assertTrue(bridge.interruptCast(second.ticket()));
        assertTrue(service.cancelled);
    }

    @Test void serviceLossRevokesBothPermitsAndRebindsAfterError() {
        service = new Service();
        var bridge = bridge(Tracking.class);
        var old = service;
        var before = bridge.castTracked(caster, null, "known", 1, () -> true, id -> true);
        assertTrue(old.permit.getAsBoolean());
        service = null;
        assertFalse(old.permit.getAsBoolean());
        assertFalse(old.recipients.test(target));
        assertNull(bridge.status(before.ticket()));
        assertFalse(bridge.available());
        service = new Service();
        service.fail = true;
        assertEquals("ERROR", bridge.castTracked(caster, target, "known", 1, () -> true, id -> true).result());
        assertEquals(1, service.calls);
        service = new Service();
        assertNull(bridge.problem(rule("known", "aim", 1, 7)));
        assertFalse(old.recipients.test(target));
        assertFalse(bridge.interruptCast(before.ticket()));
        assertEquals("ACCEPTED", bridge.castTracked(caster, target, "known", 1, () -> true, id -> true).result());
        assertEquals(1, service.calls);
        assertFalse(service.cancelled);
    }
}
