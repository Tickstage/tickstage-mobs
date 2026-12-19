package dev.tickstage.mobs.model;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;

/** Optional ModelEngine R4 integration, confined to the Paper main thread. */
public final class ModelBridge {
    private final Supplier<Class<?>> provider;
    private Binding binding;
    private String diagnostic = "IDLE";

    public ModelBridge() {
        this(() -> {
            var plugin = Bukkit.getPluginManager().getPlugin("ModelEngine");
            if (plugin == null || !plugin.isEnabled()) return null;
            try {
                return Class.forName("com.ticxo.modelengine.api.ModelEngineAPI", false,
                        plugin.getClass().getClassLoader());
            } catch (ClassNotFoundException incompatible) {
                throw new IllegalStateException("ModelEngineAPI missing", incompatible);
            }
        });
    }

    ModelBridge(Supplier<Class<?>> provider) {
        this.provider = provider;
    }

    public String diagnostic() { return diagnostic; }

    private Session skipped(String reason) {
        diagnostic = reason;
        return null;
    }

    public Session attach(Mob mob, String modelId) {
        if (modelId == null || modelId.isBlank()) return skipped("NO_MODEL");
        Session session = null;
        try {
            Class<?> api = provider.get();
            if (api == null) {
                binding = null;
                return skipped("UNAVAILABLE");
            }
            if (binding == null || binding.api != api) binding = Binding.resolve(api);
            Binding b = binding;
            if (b.lookup.invoke(null, mob) != null) return skipped("ALREADY_MODELED");
            Object blueprint = b.blueprint.invoke(null, modelId);
            if (blueprint == null) return skipped("UNKNOWN_MODEL:" + modelId);
            String key = (String) b.name.invoke(blueprint);
            Object active = b.createActive.invoke(null, blueprint);
            if (active == null) return skipped("NO_ACTIVE_MODEL");
            Object entity = b.createEntity.invoke(null, mob);
            if (entity == null) return skipped("NO_MODELED_ENTITY");
            session = new Session(provider, b, mob, entity, active, key);
            if (!session.current() || !session.models().isEmpty()) return skipped("OWNERSHIP_CHANGED");
            // addModel returns the previous model, not an indication of acceptance.
            b.add.invoke(entity, active, false);
            if (!session.owns()) {
                session.close();
                return skipped("ADD_REJECTED:" + key);
            }
            b.visible.invoke(entity, false);
            diagnostic = session.diagnostic;
            return session;
        } catch (ReflectiveOperationException | LinkageError | RuntimeException ex) {
            if (session != null) session.close();
            return skipped("ATTACH_FAILED:" + describe(ex));
        }
    }

    private static String describe(Throwable error) {
        Throwable cause = error instanceof InvocationTargetException wrapped ? wrapped.getCause() : error;
        if (cause instanceof VirtualMachineError fatal) throw fatal;
        return cause.getClass().getSimpleName() + ":" + cause.getMessage();
    }

    public static final class Session implements AutoCloseable {
        private final Supplier<Class<?>> provider;
        private final Binding b;
        private final Mob mob;
        private final Object entity;
        private final Object active;
        private final String key;
        private boolean closed;
        private boolean lockedBySession;
        private String diagnostic;

        private Session(Supplier<Class<?>> provider, Binding b, Mob mob, Object entity, Object active, String key) {
            this.provider = provider;
            this.b = b;
            this.mob = mob;
            this.entity = entity;
            this.active = active;
            this.key = key;
            diagnostic = "ATTACHED:" + key;
        }

        public String diagnostic() { return diagnostic; }

        private Map<?, ?> models() throws ReflectiveOperationException {
            return (Map<?, ?>) b.models.invoke(entity);
        }

        private boolean current() throws ReflectiveOperationException {
            return provider.get() == b.api && b.lookup.invoke(null, mob) == entity
                    && !(boolean) b.destroyed.invoke(entity);
        }

        private boolean owns() throws ReflectiveOperationException {
            return current() && models().get(key) == active;
        }

        /** Absolute yaw in degrees. The R4 lock belongs to the wrapper, so only rotate an exclusive model. */
        public boolean rotate(float yaw) {
            if (closed || !Float.isFinite(yaw)) return false;
            if (b.rotation == null) {
                diagnostic = "ROTATION_UNSUPPORTED";
                return false;
            }
            try {
                if (!current()) return false;
                var attached = models();
                if (attached.get(key) != active) return false;
                if (attached.size() != 1) {
                    restoreLock();
                    return false;
                }
                if (!(boolean) b.rotation.locked.invoke(entity)) {
                    lockedBySession = true;
                    b.rotation.lock.invoke(entity, true);
                }
                b.rotation.body.invoke(entity, yaw);
                b.rotation.head.invoke(entity, yaw);
                return true;
            } catch (ReflectiveOperationException | LinkageError | RuntimeException ex) {
                diagnostic = "ROTATION_FAILED:" + describe(ex);
                restoreLock();
                return false;
            }
        }

        private void restoreLock() {
            if (!lockedBySession) return;
            try {
                if (!current() || models().get(key) != active) return;
                b.rotation.lock.invoke(entity, false);
                lockedBySession = false;
            } catch (ReflectiveOperationException | LinkageError | RuntimeException ex) {
                diagnostic = "UNLOCK_FAILED:" + describe(ex);
            }
        }

        public boolean play(String animation, boolean loop) {
            if (closed || animation == null || animation.isBlank()) return false;
            try {
                if (!owns()) {
                    diagnostic = "DETACHED";
                    return false;
                }
                Object handler = b.handler.invoke(active);
                Object property = b.play.invoke(handler, animation, 0d, 0d, 1d, true);
                if (property == null) {
                    diagnostic = "ANIMATION_REJECTED:" + animation;
                    return false;
                }
                b.forceLoop.invoke(property, loop ? b.loop : b.once);
                diagnostic = (loop ? "LOOP:" : "ONCE:") + animation;
                return true;
            } catch (ReflectiveOperationException | LinkageError | RuntimeException ex) {
                diagnostic = "PLAY_FAILED:" + describe(ex);
                return false;
            }
        }

        public void stop(String animation) {
            if (closed || animation == null || animation.isBlank()) return;
            try {
                if (!owns()) return;
                b.stop.invoke(b.handler.invoke(active), animation);
                diagnostic = "STOPPED:" + animation;
            } catch (ReflectiveOperationException | LinkageError | RuntimeException ex) {
                diagnostic = "STOP_FAILED:" + describe(ex);
            }
        }

        @Override public void close() {
            if (closed) return;
            closed = true;
            diagnostic = "CLOSED";
            try {
                if (!current()) return;
                var before = models();
                if (before.get(key) == active) {
                    restoreLock();
                    var removed = (Optional<?>) b.remove.invoke(entity, key);
                    if (removed.orElse(null) != active) {
                        diagnostic = "REMOVE_REJECTED";
                        return;
                    }
                    try {
                        b.destroyActive.invoke(active);
                    } catch (ReflectiveOperationException | LinkageError | RuntimeException ex) {
                        // The model is already detached. Still restore the base and retire the wrapper.
                        diagnostic = "DESTROY_FAILED:" + describe(ex);
                    }
                }
                // Never release a wrapper another plugin has since populated or replaced.
                if (current() && models().isEmpty()) {
                    try {
                        b.visible.invoke(entity, true);
                    } finally {
                        b.markRemoved.invoke(entity);
                    }
                }
            } catch (ReflectiveOperationException | LinkageError | RuntimeException ex) {
                diagnostic = "CLOSE_FAILED:" + describe(ex);
            }
        }
    }

    private record Rotation(Method locked, Method lock, Method body, Method head) {
        static Rotation resolve(Class<?> entity) {
            try {
                return new Rotation(entity.getMethod("isModelRotationLocked"),
                        entity.getMethod("setModelRotationLocked", boolean.class),
                        entity.getMethod("setYBodyRotImmediately", float.class),
                        entity.getMethod("setYHeadRotImmediately", float.class));
            } catch (NoSuchMethodException | SecurityException unavailable) {
                return null;
            }
        }
    }

    /** Resolve all signatures before altering any entity. Use interfaces rather than provider internals. */
    private record Binding(Class<?> api, Method lookup, Method blueprint, Method name, Method createActive,
                           Method createEntity, Method add, Method models, Method destroyed, Method visible,
                           Method remove, Method destroyActive, Method markRemoved, Method handler, Method play,
                           Method stop, Method forceLoop, Object loop, Object once, Rotation rotation) {
        static Binding resolve(Class<?> api) throws ReflectiveOperationException {
            Method lookup = api.getMethod("getModeledEntity", Entity.class);
            Class<?> entity = lookup.getReturnType();
            Method blueprint = api.getMethod("getBlueprint", String.class);
            Class<?> definition = blueprint.getReturnType();
            Method create = api.getMethod("createActiveModel", definition);
            Class<?> active = create.getReturnType();
            Method handler = active.getMethod("getAnimationHandler");
            Method play = handler.getReturnType().getMethod("playAnimation", String.class,
                    double.class, double.class, double.class, boolean.class);
            Class<?> property = play.getReturnType();
            Class<?> mode = property.getMethod("getForceLoopMode").getReturnType();
            return new Binding(api, lookup, blueprint, definition.getMethod("getName"), create,
                    api.getMethod("createModeledEntity", Entity.class), entity.getMethod("addModel", active, boolean.class),
                    entity.getMethod("getModels"), entity.getMethod("isDestroyed"),
                    entity.getMethod("setBaseEntityVisible", boolean.class), entity.getMethod("removeModel", String.class),
                    active.getMethod("destroy"), entity.getMethod("markRemoved"), handler, play,
                    handler.getReturnType().getMethod("stopAnimation", String.class),
                    property.getMethod("setForceLoopMode", mode), mode.getField("LOOP").get(null), mode.getField("ONCE").get(null),
                    Rotation.resolve(entity));
        }
    }
}
