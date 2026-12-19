package dev.tickstage.mobs.model;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.bukkit.entity.Entity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

/** Minimal protocol doubles. Only API entry points see the opaque Bukkit entity token. */
class ModelBridgeTest {
    enum Mode { ONCE, LOOP }
    public static final class Property {
        private Mode mode;
        public Mode getForceLoopMode() { return mode; }
        public void setForceLoopMode(Mode mode) { this.mode = mode; }
    }
    public static final class Handler {
        final Map<String, Property> playing = new HashMap<>();
        public Property playAnimation(String id, double in, double out, double speed, boolean force) {
            if ("missing".equals(id)) return null;
            if ("failure".equals(id)) throw new IllegalStateException("test");
            if (in != 0 || out != 0 || speed != 1 || !force) return null;
            var property = new Property();
            playing.put(id, property);
            return property;
        }
        public void stopAnimation(String id) { playing.remove(id); }
    }
    public static final class Active {
        final Handler handler = new Handler();
        boolean throwDestroy;
        int destroyed;
        public Handler getAnimationHandler() { return handler; }
        public void destroy() {
            destroyed++;
            if (throwDestroy) throw new IllegalStateException("renderer failed");
        }
    }
    public static final class Blueprint {
        public String getName() { return "canonical"; }
    }
    public static class BasicWrapper {
        final Map<String, Active> models = new HashMap<>();
        boolean visible = true;
        boolean hitbox = true;
        int removals;
        public boolean isDestroyed() { return false; }
        public void setBaseEntityVisible(boolean value) {
            visible = value;
            if (!value && Provider.failVisibility) throw new RuntimeException("visibility failed");
        }
        public Map<String, Active> getModels() { return Map.copyOf(models); }
        public Optional<Active> addModel(Active model, boolean replaceHitbox) {
            hitbox = replaceHitbox;
            if (Provider.cancel) return Optional.empty();
            return Optional.ofNullable(models.put("canonical", model));
        }
        public Optional<Active> removeModel(String key) { return Optional.ofNullable(models.remove(key)); }
        public void markRemoved() { removals++; }
    }
    public static final class Wrapper extends BasicWrapper {
        boolean locked, failHead;
        int lockWrites;
        float head, body;
        public boolean isModelRotationLocked() { return locked; }
        public void setModelRotationLocked(boolean value) {
            locked = value;
            lockWrites++;
        }
        public void setYBodyRotImmediately(float value) { body = value; }
        public void setYHeadRotImmediately(float value) {
            if (failHead) throw new IllegalStateException("rotation unavailable");
            head = value;
        }
    }
    public static final class BasicProvider {
        static BasicWrapper current;
        public static BasicWrapper getModeledEntity(Entity mob) { return current; }
        public static BasicWrapper createModeledEntity(Entity mob) { return current = new BasicWrapper(); }
        public static Blueprint getBlueprint(String id) { return new Blueprint(); }
        public static Active createActiveModel(Blueprint blueprint) { return new Active(); }
    }

    public static final class Provider {
        static boolean cancel, failVisibility;
        static Wrapper current;
        public static Wrapper getModeledEntity(Entity mob) { return current; }
        public static Wrapper createModeledEntity(Entity mob) { return current = new Wrapper(); }
        public static Blueprint getBlueprint(String id) { return "known".equals(id) ? new Blueprint() : null; }
        public static Active createActiveModel(Blueprint blueprint) { return new Active(); }
    }

    private Class<?> provider;
    private final ModelBridge bridge = new ModelBridge(() -> provider);

    @BeforeEach void reset() {
        provider = Provider.class;
        Provider.current = null;
        Provider.cancel = Provider.failVisibility = false;
    }

    @Test void noServiceIncompatibleApiAndUnknownModelLeaveVanillaUntouched() {
        provider = null;
        assertNull(bridge.attach(null, "known"));
        assertEquals("UNAVAILABLE", bridge.diagnostic());
        provider = String.class;
        assertNull(bridge.attach(null, "known"));
        assertTrue(bridge.diagnostic().startsWith("ATTACH_FAILED"));
        provider = Provider.class;
        assertNull(bridge.attach(null, "missing"));
        assertEquals("UNKNOWN_MODEL:missing", bridge.diagnostic());
        assertNull(Provider.current);
    }

    @Test void visibleOnlyAfterCloseAndAnimationsUseTheReturnedProperty() {
        var session = bridge.attach(null, "known");
        assertNotNull(session, bridge.diagnostic());
        var wrapper = Provider.current;
        var active = wrapper.models.get("canonical");
        assertFalse(wrapper.visible);
        assertFalse(wrapper.hitbox);
        assertTrue(session.play("walk", true));
        assertTrue(session.play("attack", false));
        assertEquals(Mode.LOOP, active.handler.playing.get("walk").mode);
        assertEquals(Mode.ONCE, active.handler.playing.get("attack").mode);
        session.stop("walk");
        assertEquals(1, active.handler.playing.size());
        assertFalse(session.play("missing", false));
        assertFalse(session.play("failure", true));
        assertTrue(session.diagnostic().startsWith("PLAY_FAILED"));
        session.close();
        session.close();
        assertTrue(wrapper.visible);
        assertTrue(wrapper.models.isEmpty());
        assertEquals(1, active.destroyed);
        assertEquals(1, wrapper.removals);
        assertFalse(session.play("walk", true));
    }

    @Test void rejectsPreexistingWrapperEvenIfEmpty() {
        var wrapper = Provider.current = new Wrapper();
        assertNull(bridge.attach(null, "known"));
        assertEquals("ALREADY_MODELED", bridge.diagnostic());
        assertSame(wrapper, Provider.current);
        assertTrue(wrapper.visible);
        assertTrue(wrapper.models.isEmpty());
        assertEquals(0, wrapper.removals);
    }

    @Test void cancellationOrPartialAttachmentRestoresVisibility() {
        Provider.cancel = true;
        assertNull(bridge.attach(null, "known"));
        assertEquals("ADD_REJECTED:canonical", bridge.diagnostic());
        assertTrue(Provider.current.visible);
        assertEquals(1, Provider.current.removals);
        Provider.current = null;
        Provider.cancel = false;
        Provider.failVisibility = true;
        assertNull(bridge.attach(null, "known"));
        assertTrue(Provider.current.visible);
        assertTrue(Provider.current.models.isEmpty());
        assertEquals(1, Provider.current.removals);
    }

    @Test void closingDoesNotRemoveForeignModelsOrRevealTheirBase() {
        var session = bridge.attach(null, "known");
        var wrapper = Provider.current;
        var foreign = new Active();
        wrapper.models.put("second", foreign);
        session.close();
        assertEquals(Map.of("second", foreign), wrapper.models);
        assertEquals(0, foreign.destroyed);
        assertFalse(wrapper.visible);
        assertEquals(0, wrapper.removals);
    }

    @Test void replacementInSameSlotDisablesSessionWithoutRemovingReplacement() {
        var session = bridge.attach(null, "known");
        var foreign = new Active();
        Provider.current.models.put("canonical", foreign);
        assertFalse(session.play("walk", true));
        session.close();
        assertSame(foreign, Provider.current.models.get("canonical"));
        assertEquals(0, foreign.destroyed);
        assertEquals(0, Provider.current.removals);
    }

    @Test void replacedWrapperDoesNotReceiveStaleCalls() {
        var session = bridge.attach(null, "known");
        Provider.current = new Wrapper();
        assertFalse(session.play("walk", true));
        session.close();
        assertEquals(0, Provider.current.removals);
    }

    @Test void optionalAbsoluteRotationLocksOnlyOnDemandAndRestoresOnClose() {
        var session = bridge.attach(null, "known");
        var wrapper = Provider.current;
        assertFalse(session.rotate(Float.NaN));
        assertFalse(wrapper.locked);
        assertTrue(session.rotate(180));
        assertTrue(wrapper.locked);
        assertEquals(180f, wrapper.head);
        assertEquals(180f, wrapper.body);
        assertTrue(session.rotate(-72.5f));
        assertEquals(-72.5f, wrapper.head);
        assertEquals(-72.5f, wrapper.body);
        assertEquals(1, wrapper.lockWrites);
        session.close();
        session.close();
        assertFalse(wrapper.locked);
        assertEquals(2, wrapper.lockWrites);
        assertFalse(session.rotate(90));
    }

    @Test void priorLockIsPreserved() {
        var session = bridge.attach(null, "known");
        Provider.current.locked = true;
        assertTrue(session.rotate(63));
        session.close();
        assertTrue(Provider.current.locked);
        assertEquals(0, Provider.current.lockWrites);
    }

    @Test void rotationRefusesSharedWrapper() {
        var session = bridge.attach(null, "known");
        var wrapper = Provider.current;
        assertTrue(session.rotate(20));
        wrapper.models.put("other", new Active());
        assertFalse(session.rotate(60));
        assertFalse(wrapper.locked);
        assertEquals(20f, wrapper.head);
        assertEquals(20f, wrapper.body);
        session.close();
        assertTrue(wrapper.models.containsKey("other"));
    }

    @Test void rotationSetterFailureDoesNotLockOrPreventPlayback() {
        var session = bridge.attach(null, "known");
        Provider.current.failHead = true;
        assertFalse(session.rotate(10));
        assertFalse(Provider.current.locked);
        assertTrue(session.play("idle", true));
        session.close();
        assertTrue(Provider.current.visible);
    }

    @Test void missingRotationMethodsDoNotBreakModelOrAnimation() {
        provider = BasicProvider.class;
        var session = bridge.attach(null, "known");
        assertNotNull(session, bridge.diagnostic());
        assertFalse(session.rotate(90));
        assertEquals("ROTATION_UNSUPPORTED", session.diagnostic());
        assertTrue(session.play("idle", true));
        session.close();
        assertTrue(BasicProvider.current.visible);
    }

    @Test void failedRendererDestructionStillRestoresBase() {
        var session = bridge.attach(null, "known");
        Provider.current.models.get("canonical").throwDestroy = true;
        session.close();
        assertTrue(session.diagnostic().startsWith("DESTROY_FAILED"));
        assertTrue(Provider.current.visible);
        assertEquals(1, Provider.current.removals);
    }
}
