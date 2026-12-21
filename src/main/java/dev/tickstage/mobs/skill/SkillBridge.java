package dev.tickstage.mobs.skill;

import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.plugin.ServicesManager;

import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Objects;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import dev.tickstage.mobs.config.CastSpec;
import dev.tickstage.mobs.config.EventRule;

public final class SkillBridge {
    private final ServicesManager services;
    private final String apiName;
    private Binding binding;
    private boolean invoking;

    public SkillBridge(ServicesManager services) {
        this(services, "dev.tickstage.skill.paper.api.TickstageSkillApi");
    }

    SkillBridge(ServicesManager services, String apiName) {
        this.services = Objects.requireNonNull(services);
        this.apiName = apiName;
    }

    public boolean available() {
        return call(false, false, (api, provider) -> true);
    }

    public String problem(CastSpec rule) {
        return call("missing service", "metadata unavailable", (api, provider) -> {
            String type = (String) api.targetType.invoke(provider, rule.id());
            if (type == null || type.isBlank()) return "missing skill";
            int max = (int) api.maxLevel.invoke(provider, rule.id());
            if (max < 1) return "missing skill";
            if (max < rule.level()) return "level " + rule.level() + " exceeds " + max;
            if (!rule.target().equals(type)) return "target " + rule.target() + " expected " + type;
            if (!rule.target().equals("self")) {
                double range = (double) api.range.invoke(provider, rule.id(), rule.level());
                if (!Double.isFinite(range) || range < 0) return "unknown range";
                if (rule.range() > range) return "range " + rule.range() + " exceeds " + range;
            }
            return null;
        });
    }

    public String triggerProblem(EventRule.Trigger trigger) {
        if (trigger.directed())
            return aimedRule(trigger) == null ? "requires enemy, aim or point skill" : null;
        boolean home = trigger.target().equals("home");
        return problem(new CastSpec.Reaction(trigger.skill(), trigger.level(), home ? "point" : "self",
                Math.hypot(trigger.x(), trigger.z())));
    }

    public CastSpec.Reaction aimedRule(EventRule.Trigger trigger) {
        return call(null, null, (api, provider) -> {
            String type = (String) api.targetType.invoke(provider, trigger.skill());
            if (!java.util.Set.of("enemy", "aim", "point").contains(type)
                    || trigger.level() > (int) api.maxLevel.invoke(provider, trigger.skill())) return null;
            double range = (double) api.range.invoke(provider, trigger.skill(), trigger.level());
            if (!Double.isFinite(range) || range <= 0) return null;
            return new CastSpec.Reaction(trigger.skill(), trigger.level(), type, range);
        });
    }

    public Object eventService() {
        return call(null, null, (api, provider) -> provider);
    }

    public long revision(String skill) {
        return call(0L, 0L, (api, provider) -> (long) api.events.revision.invoke(provider, skill));
    }

    public int stacks(UUID source, UUID target, String status) {
        return call(-1, -1, (api, provider) -> (int) api.events.stacks.invoke(provider, source, target, status));
    }

    public String trigger(UUID caster, Location at, EventRule.Trigger trigger, BooleanSupplier permit, Predicate<UUID> recipients) {
        Point point = null;
        if (trigger.target().equals("home")) {
            if (at == null || !at.isWorldLoaded() || !at.getWorld().getWorldBorder().isInside(at)) return "INVALID_TARGET";
            if (!at.isChunkLoaded()) return "UNLOADED";
            at.checkFinite();
            point = new Point(at.getWorld().getUID(), at.getX(), at.getY(), at.getZ(), at.getYaw());
        }
        return submit(caster, null, point, trigger.skill(), trigger.level(), permit, recipients, true).result();
    }

    public boolean interruptCast(Ticket ticket) {
        if (ticket == null) return false;
        return call(false, false, (api, provider) -> provider == ticket.provider.get()
                && (boolean) api.tracking.interrupt.invoke(provider, ticket.handle));
    }

    public long cooldownRemaining(UUID caster, String id) {
        return call(-1L, -1L, (api, provider) -> (long) api.cooldown.invoke(provider, caster, id));
    }

    public static final class Ticket {
        private final WeakReference<Object> provider;
        private final Object handle;
        private final long startedAt;
        private final int windupTicks;
        private final String animation;

        private Ticket(Object provider, Object handle, Tracking methods) throws ReflectiveOperationException {
            this.provider = new WeakReference<>(provider);
            this.handle = handle;
            this.startedAt = (long) methods.startedAt.invoke(handle);
            this.windupTicks = (int) methods.windupTicks.invoke(handle);
            this.animation = methods.animation == null ? null : (String) methods.animation.invoke(handle);
        }

        public long releaseTick(long submitted, long observed, Snapshot state) {
            if (state.releasedAt() < 0) return -1;
            return submitted + Math.clamp(state.releasedAt() - startedAt, 0, observed - submitted);
        }

        public String animation() { return animation; }
        public int windupTicks() { return windupTicks; }
    }

    public record Admission(String result, Ticket ticket) {}

    public record Snapshot(String phase, String result, int objects, int zones, int projectiles,
                           int effects, long releasedAt, long endedAt) {
        public boolean finished() { return endedAt >= 0; }
        public boolean drained() {
            return finished() && objects == 0 && zones == 0 && projectiles == 0 && effects == 0;
        }
    }

    public Admission castTracked(UUID caster, UUID target, String id, int level, BooleanSupplier permit, Predicate<UUID> recipients) {
        return submit(caster, target, null, id, level, permit, recipients, false);
    }

    public Admission castAtTracked(UUID caster, Location point, String id, int level, BooleanSupplier permit, Predicate<UUID> recipients) {
        if (point == null || !point.isWorldLoaded()) return new Admission("INVALID_TARGET", null);
        World world = point.getWorld();
        if (world == null) return new Admission("INVALID_TARGET", null);
        point.checkFinite();
        return submit(caster, null, new Point(world.getUID(), point.getX(), point.getY(), point.getZ(), point.getYaw()), id, level, permit, recipients, false);
    }

    private record Point(UUID world, double x, double y, double z, float yaw) {}

    private Admission submit(UUID caster, UUID target, Point point, String id, int level, BooleanSupplier permit, Predicate<UUID> recipients, boolean trigger) {
        if (!permit.getAsBoolean()) return new Admission("REVOKED", null);
        if (caster == null) return new Admission("INVALID_CASTER", null);
        if (invoking) return new Admission("BUSY", null);
        return call(new Admission("UNAVAILABLE", null), new Admission("ERROR", null), (api, provider) -> {
            Object destination = target;
            if (point != null) {
                Object pos = api.vector.newInstance(point.x, point.y, point.z);
                destination = api.ground.newInstance(point.world, pos, point.yaw);
            }
            Tracking tracking = api.tracking;
            Method submit = point == null ? tracking.cast : tracking.castAt;
            BooleanSupplier live = () -> {
                try {
                    return services.load(api.type) == provider && permit.getAsBoolean();
                } catch (RuntimeException | LinkageError failure) {
                    return false;
                }
            };
            Predicate<UUID> safe = recipient -> {
                try {
                    return recipient != null && live.getAsBoolean() && recipients.test(recipient);
                } catch (RuntimeException | LinkageError failure) {
                    return false;
                }
            };
            if (trigger) {
                Method method = point == null ? api.events.trigger : api.events.at;
                Object result = method.invoke(provider, caster, destination, id, level, live, safe);
                return new Admission(((Enum<?>)result).name(), null);
            }
            Object response = submit.invoke(provider, caster, destination, id, level, live, safe);
            String result = ((Enum<?>) tracking.result.invoke(response)).name();
            Object handle = tracking.handle.invoke(response);
            return new Admission(result, handle == null ? null : new Ticket(provider, handle, tracking));
        });
    }

    public Snapshot status(Ticket ticket) {
        if (ticket == null) return null;
        return call(null, null, (api, provider) -> {
            if (provider != ticket.provider.get()) return null;
            return api.tracking.snapshot(provider, ticket.handle);
        });
    }

    public boolean clearCast(Ticket ticket) {
        if (ticket == null) return false;
        return call(false, false, (api, provider) -> provider == ticket.provider.get()
                && (boolean) api.tracking.clear.invoke(provider, ticket.handle));
    }

    public int resetEncounter(UUID caster) {
        return call(-1, -1, (api, provider) -> (int) api.events.reset.invoke(provider, caster));
    }

    private interface Call<T> {
        T invoke(Binding api, Object provider) throws ReflectiveOperationException;
    }

    private <T> T call(T unavailable, T failure, Call<T> action) {
        if (invoking) return failure;
        invoking = true;
        try {
            Object provider = binding == null ? null : services.load(binding.type);
            if (provider == null) {
                binding = null;
                for (Class<?> type : services.getKnownServices()) {
                    if (!type.getName().equals(apiName)) continue;
                    provider = services.load(type);
                    if (provider != null) {
                        binding = Binding.resolve(type);
                        break;
                    }
                }
            }
            return provider == null ? unavailable : action.invoke(binding, provider);
        } catch (InvocationTargetException ex) {
            if (!(ex.getCause() instanceof IllegalArgumentException)) binding = null;
            if (ex.getCause() instanceof Error fatal && !(fatal instanceof LinkageError)) throw fatal;
            return failure;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            binding = null;
            return failure;
        } finally {
            invoking = false;
        }
    }

    private record Tracking(Method cast, Method castAt, Method result, Method handle, Method status,
                            Method clear, Method interrupt, Method phase, Method outcome, Method objects, Method zones,
                            Method projectiles, Method effects, Method releasedAt, Method endedAt, Method residuals,
                            Method startedAt, Method windupTicks, Method animation) {
        static Tracking resolve(Class<?> type, Method at) throws ReflectiveOperationException {
            Method cast = type.getMethod("castTracked", UUID.class, UUID.class, String.class, int.class, BooleanSupplier.class, Predicate.class);
            Class<?> response = cast.getReturnType();
            Method handle = response.getMethod("handle");
            Method status = type.getMethod("status", handle.getReturnType());
            Class<?> snapshot = status.getReturnType();
            Method animation;
            try { animation = handle.getReturnType().getMethod("animation"); }
            catch (NoSuchMethodException legacy) { animation = null; }
            return new Tracking(cast, at, response.getMethod("result"), handle, status,
                    type.getMethod("clearCast", handle.getReturnType()), type.getMethod("interruptCast", handle.getReturnType()),
                    snapshot.getMethod("phase"),
                    snapshot.getMethod("result"), snapshot.getMethod("objects"), snapshot.getMethod("zones"),
                    snapshot.getMethod("projectiles"), snapshot.getMethod("effects"),
                    snapshot.getMethod("releasedAt"), snapshot.getMethod("endedAt"), snapshot.getMethod("residuals"),
                    handle.getReturnType().getMethod("startedAt"), handle.getReturnType().getMethod("windupTicks"), animation);
        }

        Snapshot snapshot(Object provider, Object handle) throws ReflectiveOperationException {
            Object state = status.invoke(provider, handle);
            if (state == null) return null;
            return new Snapshot(((Enum<?>) phase.invoke(state)).name(), ((Enum<?>) outcome.invoke(state)).name(),
                    (int) objects.invoke(state), (int) zones.invoke(state), (int) projectiles.invoke(state),
                    (int) effects.invoke(state) + (int) residuals.invoke(state), (long) releasedAt.invoke(state), (long) endedAt.invoke(state));
        }
    }

    private record Events(Method trigger, Method at, Method stacks, Method reset, Method revision) {
        static Events resolve(Class<?> type, Class<?> point) throws NoSuchMethodException {
            return new Events(type.getMethod("trigger", UUID.class, UUID.class, String.class, int.class, BooleanSupplier.class, Predicate.class),
                    type.getMethod("triggerAt", UUID.class, point, String.class, int.class, BooleanSupplier.class, Predicate.class),
                    type.getMethod("stacks", UUID.class, UUID.class, String.class),
                    type.getMethod("resetEncounter", UUID.class), type.getMethod("revision", String.class));
        }
    }

    private record Binding(Class<?> type, Method maxLevel, Method cooldown, Constructor<?> vector,
                           Constructor<?> ground, Tracking tracking,
                           Method targetType, Method range, Events events) {
        static Binding resolve(Class<?> type) throws ReflectiveOperationException {
            for (Method method : type.getMethods()) {
                if (!method.getName().equals("castAtTracked")) continue;
                Class<?>[] args = method.getParameterTypes();
                if (args.length != 6 || args[0] != UUID.class || args[2] != String.class || args[3] != int.class
                        || args[4] != BooleanSupplier.class || args[5] != Predicate.class) continue;
                Class<?> point = args[1];
                Class<?> position = point.getMethod("position").getReturnType();
                return new Binding(type, type.getMethod("maxLevel", String.class),
                        type.getMethod("cooldownRemaining", UUID.class, String.class),
                        position.getConstructor(double.class, double.class, double.class),
                        point.getConstructor(UUID.class, position, float.class),
                        Tracking.resolve(type, method),
                        type.getMethod("targetType", String.class), type.getMethod("range", String.class, int.class), Events.resolve(type, point));
            }
            throw new NoSuchMethodException("Missing guarded castAtTracked");
        }
    }
}
