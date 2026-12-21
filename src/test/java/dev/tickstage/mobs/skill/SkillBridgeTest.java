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

    public record Handle(int value) {
        public long startedAt() { return 7; }
        public int windupTicks() { return 2; }
        public String animation() { return "saw_sweep"; }
    }
    public record Tracked(Result result, Handle handle) {}
    public enum Phase { PREPARING, ENDED }
    public record State(Phase phase, Result result, int objects, int zones,
                        int projectiles, int effects, long releasedAt, long endedAt, int residuals) {}

    public interface Tracking {
        int maxLevel(String id);
        double range(String id, int level);
        String targetType(String id);
        long cooldownRemaining(UUID caster, String id);
        boolean interruptCast(Handle handle);
        Tracked castTracked(UUID actor, UUID target, String id, int level, BooleanSupplier permit, Predicate<UUID> recipients);
        Tracked castAtTracked(UUID actor, Ground ground, String id, int level, BooleanSupplier permit, Predicate<UUID> recipients);
        State status(Handle handle);
        boolean clearCast(Handle handle);
    }

    public interface Events extends Tracking {
        Result trigger(UUID caster, UUID target, String skill, int level, BooleanSupplier permit, Predicate<UUID> recipients);
        Result triggerAt(UUID caster, Ground at, String skill, int level, BooleanSupplier permit, Predicate<UUID> recipients);
        int stacks(UUID caster, UUID target, String status);
        int resetEncounter(UUID caster);
        long revision(String skill);
    }

    private static final class Service implements Events {
        private int triggers;
        private long version = 1;
        private int levels = 4, reads, checks;
        private double reach = 16;
        private String type = "aim";
        public long revision(String skill) {
            reads++;
            return skill.equals("known") ? version : skill.equals("aura") ? 12L : 0L;
        }
        public Result trigger(UUID actor, UUID target, String id, int level, BooleanSupplier permit, Predicate<UUID> recipients) {
            triggers++;
            this.permit = permit;
            this.recipients = recipients;
            return Result.ACCEPTED;
        }
        public Result triggerAt(UUID actor, Ground at, String id, int level, BooleanSupplier permit, Predicate<UUID> recipients) {
            point = at;
            return trigger(actor, null, id, level, permit, recipients);
        }
        public int stacks(UUID caster, UUID target, String status) { return triggers; }
        public int resetEncounter(UUID caster) { this.caster = caster; int result = triggers; triggers = 0; return result; }
        private Handle handle = new Handle(11);
        private State state;
        private Handle cleared;
        private Runnable duringSubmit;
        private BooleanSupplier permit;
        private Predicate<UUID> recipients;
        public String targetType(String id) { return id.equals("known") ? type : id.equals("aura") ? "self" : id.equals("pool") ? "point" : ""; }
        public double range(String id, int level) { checks++; return reach; }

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
            if (targetType(id).isEmpty()) return 0;
            return levels;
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

    @Test void ordinaryPhasesRevalidateAllLevelsOncePerRevisionAndRecover() {
        var bridge = bridge(Events.class);
        var watch = new TemplateSkills(List.of(
                new dev.tickstage.mobs.config.Phase("one", 1, 1, dev.tickstage.mobs.ai.Weights.DEFAULT, List.of(new dev.tickstage.mobs.config.SkillRule("known", 1, "aim", 0, 6, 0, 0, 0, 1, "", 0)), 1, null, ""),
                new dev.tickstage.mobs.config.Phase("two", .5, 1, dev.tickstage.mobs.ai.Weights.DEFAULT, List.of(new dev.tickstage.mobs.config.SkillRule("known", 3, "aim", 0, 12, 0, 0, 0, 1, "", 0)), 1, null, "")), List.of());
        service = new Service();
        assertFalse(watch.refresh(bridge, 0));
        assertNull(watch.problem());
        assertFalse(watch.refresh(bridge, 0));
        assertEquals(1, service.reads);
        assertEquals(2, service.checks);
        assertFalse(watch.refresh(bridge, 1));
        assertEquals(2, service.checks);
        service.reach = 7;
        service.version++;
        assertTrue(watch.refresh(bridge, 2));
        assertTrue(watch.problem().contains("two/known (range"));
        assertFalse(watch.refresh(bridge, 3));
        service.levels = 2;
        service.version++;
        assertTrue(watch.refresh(bridge, 4));
        assertTrue(watch.problem().contains("level 3 exceeds 2"));
        service.type = "point";
        service.version++;
        assertTrue(watch.refresh(bridge, 5));
        assertTrue(watch.problem().contains("target aim expected point"));
        service.version = 0;
        assertTrue(watch.refresh(bridge, 6));
        assertTrue(watch.problem().contains("missing skill"));
        service.version = 1;
        service.type = "aim";
        service.levels = 4;
        service.reach = 16;
        assertTrue(watch.refresh(bridge, 7));
        assertNull(watch.problem());
        service = new Service();
        service.levels = 1;
        assertTrue(watch.refresh(bridge, 8));
        assertNotNull(watch.problem());
        service = null;
        assertTrue(watch.refresh(bridge, 9));
        assertTrue(watch.problem().contains("service"));
        service = new Service();
        assertTrue(watch.refresh(bridge, 10));
        assertNull(watch.problem());
        assertEquals(0, service.calls);
        assertEquals(0, service.triggers);
    }

    @Test void sharedRulesAndPhasesCheckEachUniqueSkillOncePerTemplatePerTick() throws Exception {
        var spec = dev.tickstage.mobs.config.MobCatalog.parse("""
                mobs:
                  demo:
                    entity: HUSK
                    phases: [{id: shot, skills: [{id: known, target: aim, range: 9}]}]
                    rules:
                      - {event: damaged, trigger: {target: attacker, skill: known}}
                      - {event: pulse, cooldownTicks: 10, trigger: {target: target, skill: known}}
                      - {event: engage, trigger: {target: self, skill: aura}}
                """).mobs().get("demo");
        var bridge = bridge(Events.class);
        var watch = new TemplateSkills(spec.phases(), spec.rules());
        service = new Service();
        for (int i = 0; i < 100; i++) {
            watch.refresh(bridge, 1);
            assertTrue(watch.triggersReady());
            assertEquals(service.version, watch.revision("known"));
            assertEquals(12, watch.revision("aura"));
        }
        assertEquals(2, service.reads);
        int checks = service.checks;
        Object initial = watch.snapshot();
        watch.refresh(bridge, 2);
        assertSame(initial, watch.snapshot());
        assertEquals(4, service.reads);
        assertEquals(checks, service.checks);
        service.version++;
        watch.refresh(bridge, 3);
        assertEquals(6, service.reads);
        assertNotSame(initial, watch.snapshot());
        assertTrue(service.checks > checks);
        var previous = service;
        service = new Service();
        service.version = previous.version;
        service.type = "self";
        watch.refresh(bridge, 4);
        assertFalse(watch.triggersReady());
        assertNotNull(watch.phaseProblem());
        assertNotSame(previous, watch.service());
        service = null;
        watch.refresh(bridge, 5);
        assertEquals(0, watch.revision("known"));
        assertFalse(watch.triggersReady());
        service = new Service();
        watch.refresh(bridge, 6);
        assertTrue(watch.triggersReady());
        assertNull(watch.problem());
    }

    @Test void standaloneMobNeverLooksUpSkill() {
        var watch = new TemplateSkills(List.of(new dev.tickstage.mobs.config.Phase("plain", 1, dev.tickstage.mobs.ai.Weights.DEFAULT)), List.of());
        assertFalse(watch.refresh(null, 0));
        assertNull(watch.problem());
    }

    @Test void unavailableDoesNotGrantReadinessAndReplacementUsesFreshService() {
        var bridge = bridge(Events.class);
        assertFalse(bridge.available());
        assertEquals(-1, bridge.cooldownRemaining(caster, "known"));
        assertEquals("UNAVAILABLE", bridge.castTracked(caster, target, "known", 1, () -> true, p -> true).result());
        assertFalse(bridge.interruptCast(null));
        assertEquals(-1, bridge.resetEncounter(caster));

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
        assertEquals(0, bridge.resetEncounter(caster));
        assertEquals(caster, service.caster);
    }

    @Test void pointRejectsAnUnloadedWorld() {
        service = new Service();
        assertEquals("INVALID_TARGET", bridge(Events.class).castAtTracked(caster,
                new Location(null, 1, 2, 3), "known", 1, () -> true, p -> true).result());
        assertEquals(0, service.calls);
    }

    @Test void noRetryAfterUnknownOutcome() {
        service = new Service();
        var bridge = bridge(Events.class);
        service.fail = true;
        assertEquals("ERROR", bridge.castTracked(caster, target, "known", 1, () -> true, p -> true).result());
        assertEquals(1, service.calls);
        assertEquals(0, bridge.resetEncounter(caster));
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
        var bridge = bridge(Events.class);
        var request = bridge.castTracked(caster, target, "known", 1, () -> true, p -> true);
        assertEquals("ACCEPTED", request.result());
        assertNotNull(request.ticket());
        service.state = new State(Phase.PREPARING, Result.ACCEPTED, 0, 0, 0, 0, -1, -1, 0);
        assertFalse(bridge.status(request.ticket()).finished());
        assertFalse(bridge.status(request.ticket()).drained());
        service.state = new State(Phase.ENDED, Result.ACCEPTED, 1, 2, 3, 1, 9, 10, 3);
        var snapshot = bridge.status(request.ticket());
        assertEquals(new SkillBridge.Snapshot("ENDED", "ACCEPTED", 1, 2, 3, 4, 9, 10), snapshot);

        assertEquals("saw_sweep", request.ticket().animation());
        assertEquals(2, request.ticket().windupTicks());
        assertEquals(102L, request.ticket().releaseTick(100, 105, snapshot));
        assertTrue(snapshot.finished());
        assertFalse(snapshot.drained());
        assertTrue(bridge.clearCast(request.ticket()));
        assertSame(service.handle, service.cleared);
        service.state = new State(Phase.ENDED, Result.ACCEPTED, 0, 0, 0, 0, 9, 10, 0);
        assertTrue(bridge.status(request.ticket()).drained());
        service = new Service();
        assertNull(bridge.status(request.ticket()));
        assertFalse(bridge.clearCast(request.ticket()));
        assertNull(service.cleared);
    }

    @Test void trackingRefusesNestedDispatchAndDoesNotRetryRejectedPoint() {
        service = new Service();
        var bridge = bridge(Events.class);
        service.duringSubmit = () -> {
            assertEquals("BUSY", bridge.castTracked(caster, target, "known", 2, () -> true, p -> true).result());
            assertEquals(-1, bridge.resetEncounter(caster));
            assertFalse(bridge.interruptCast(null));
        };
        assertEquals("ACCEPTED", bridge.castTracked(caster, target, "known", 1, () -> true, p -> true).result());
        assertEquals(1, service.calls);
        assertFalse(service.cancelled);
        assertEquals(0, bridge.resetEncounter(caster));
    }

    private static SkillRule rule(String id, String type, int level, double range) {
        return new SkillRule(id, level, type, 0, range, 0, 0, 0, 1, "", 0);
    }

    @Test void validatesAndForwardsLivePermit() {
        service = new Service();
        var bridge = bridge(Events.class);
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
        var bridge = bridge(Events.class);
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
        var bridge = bridge(Events.class);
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
        var bridge = bridge(Events.class);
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

    @Test void targetedTriggersResolveCastMetadataWithoutUsingThePulseApi() {
        service = new Service();
        var bridge = bridge(Events.class);
        for (String target : List.of("target", "attacker")) {
            var trigger = new dev.tickstage.mobs.config.EventRule.Trigger("known", 2, target, 0, 0);
            for (String type : List.of("enemy", "aim", "point")) {
                service.type = type;
                assertNull(bridge.triggerProblem(trigger));
                assertEquals(type, bridge.aimedRule(trigger).target());
                assertEquals(16, bridge.aimedRule(trigger).range());
            }
            service.type = "self";
            assertNotNull(bridge.triggerProblem(trigger));
            service.type = "enemy";
            service.reach = Double.NaN;
            assertNull(bridge.aimedRule(trigger));
            service.reach = 16;
        }
        assertEquals(0, service.triggers);
    }

    @Test void missingStacksAreDistinctFromZeroWhenSkillIsAbsentOrRemoved() {
        var bridge = bridge(Events.class);
        service = null;
        assertEquals(-1, bridge.stacks(caster, target, "mark"));
        service = new Service();
        assertEquals(0, bridge.stacks(caster, target, "mark"));
        service = null;
        assertEquals(-1, bridge.stacks(caster, target, "mark"));
    }

    @Test void periodicTriggersNeverTakeThePrimarySlotAndAreRevocable() {
        service = new Service();
        var bridge = bridge(Events.class);
        var pulse = new dev.tickstage.mobs.config.EventRule.Trigger("aura", 1, "self", 0, 0);
        assertFalse(bridge(Tracking.class).available());
        assertNull(bridge.triggerProblem(pulse));
        assertEquals(12L, bridge.revision("aura"));
        assertEquals(0L, bridge.revision("missing"));
        assertNull(bridge.triggerProblem(new dev.tickstage.mobs.config.EventRule.Trigger("pool", 1, "home", 11, 0)));
        assertNotNull(bridge.triggerProblem(new dev.tickstage.mobs.config.EventRule.Trigger("pool", 1, "home", 15, 15)));
        var cast = bridge.castTracked(caster, target, "known", 1, () -> true, id -> true);
        var open = new java.util.concurrent.atomic.AtomicBoolean(true);
        assertEquals("ACCEPTED", bridge.trigger(caster, null, pulse, open::get, target::equals));
        assertTrue(service.recipients.test(target));
        assertFalse(service.recipients.test(caster));
        assertEquals(1, service.calls);
        assertEquals(1, bridge.stacks(caster, target, "mark"));
        assertNotNull(cast.ticket());
        open.set(false);
        assertFalse(service.recipients.test(target));
        assertEquals("REVOKED", bridge.trigger(caster, null, pulse, open::get, target::equals));
        assertEquals(1, bridge.resetEncounter(caster));
        assertEquals(0, bridge.stacks(caster, target, "mark"));
    }
}
