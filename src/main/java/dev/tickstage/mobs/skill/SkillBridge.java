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

/**
 * Main-thread adapter for the optional TickstageSkill service. Resolve signatures on
 * its public interface (the implementation is package-private). Never cache a provider
 * or repeat an invocation: a failing cast may already have consumed resources.
 */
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

    public boolean trackingAvailable() {
        return call(false, false, (api, provider) -> api.tracking != null);
    }

    public boolean hasSkill(String id) {
        return maxLevel(id) > 0;
    }

    /** Zero if unknown or unavailable. */
    public int maxLevel(String id) {
        if (id == null || id.isBlank()) return 0;
        return call(0, 0, (api, provider) -> (int) api.maxLevel.invoke(provider, id));
    }

    /** Negative means unavailable or unknown, never ready. */
    public long cooldownRemaining(UUID caster, String id) {
        return call(-1L, -1L, (api, provider) -> (long) api.cooldown.invoke(provider, caster, id));
    }

    /** ACCEPTED means admission only, not a confirmed hit. A null target is allowed for self and aim. */
    public String cast(UUID caster, UUID target, String id, int level) {
        return castTracked(caster, target, id, level).result();
    }

    /** Supply the upper collision surface; Skill checks reach, world and visibility. */
    public String castAt(UUID caster, Location point, String id, int level) {
        return castAtTracked(caster, point, id, level).result();
    }

    public String castAt(UUID caster, UUID world, double x, double y, double z, float yaw, String id, int level) {
        return castAtTracked(caster, world, x, y, z, yaw, id, level).result();
    }

    /** A token belongs to exactly one provider generation. Discard after cleanup or provider loss. */
    public static final class Ticket {
        private final WeakReference<Object> provider;
        private final Object handle;

        /** Map a Skill tick to the local host clock without assuming equal plugin start times. */
        public long releaseTick(long submitted, long observed, Snapshot state) {
            if (state.releasedAt() < 0) return -1;
            try {
                long start = (long) handle.getClass().getMethod("startedAt").invoke(handle);
                long elapsed = Math.clamp(state.releasedAt() - start, 0, observed - submitted);
                return submitted + elapsed;
            } catch (ReflectiveOperationException | RuntimeException unavailable) {
                return observed;
            }
        }

        private Ticket(Object provider, Object handle) {
            this.provider = new WeakReference<>(provider);
            this.handle = Objects.requireNonNull(handle);
        }
    }

    /** Older APIs can accept a cast without issuing a ticket. */
    public record Admission(String result, Ticket ticket) {}

    /** This describes the timeline and managed instances, never actual damage. */
    public record Snapshot(String phase, String result, int objects, int zones, int projectiles,
                           int effects, long releasedAt, long endedAt) {
        public boolean finished() { return endedAt >= 0; }
        public boolean drained() {
            return finished() && objects == 0 && zones == 0 && projectiles == 0 && effects == 0;
        }
    }

    public Admission castTracked(UUID caster, UUID target, String id, int level) {
        return submit(caster, target, null, id, level);
    }

    public Admission castAtTracked(UUID caster, Location point, String id, int level) {
        if (point == null || !point.isWorldLoaded()) return new Admission("INVALID_TARGET", null);
        World world = point.getWorld();
        if (world == null) return new Admission("INVALID_TARGET", null);
        return castAtTracked(caster, world.getUID(), point.getX(), point.getY(), point.getZ(), point.getYaw(), id, level);
    }

    public Admission castAtTracked(UUID caster, UUID world, double x, double y, double z,
                                   float yaw, String id, int level) {
        if (world == null || !Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)
                || !Float.isFinite(yaw)) return new Admission("INVALID_TARGET", null);
        return submit(caster, null, new Point(world, x, y, z, yaw), id, level);
    }

    private record Point(UUID world, double x, double y, double z, float yaw) {}

    private Admission submit(UUID caster, UUID target, Point point, String id, int level) {
        if (caster == null) return new Admission("INVALID_CASTER", null);
        if (invoking) return new Admission("BUSY", null);
        return call(new Admission("UNAVAILABLE", null), new Admission("ERROR", null), (api, provider) -> {
            Object destination = target;
            if (point != null) {
                Object pos = api.vector.newInstance(point.x, point.y, point.z);
                destination = api.ground.newInstance(point.world, pos, point.yaw);
            }
            Tracking tracking = api.tracking;
            if (tracking == null) {
                Method submit = point == null ? api.cast : api.castAt;
                Object result = submit.invoke(provider, caster, destination, id, level);
                return new Admission(((Enum<?>) result).name(), null);
            }
            Method submit = point == null ? tracking.cast : tracking.castAt;
            Object response = submit.invoke(provider, caster, destination, id, level);
            String result = ((Enum<?>) tracking.result.invoke(response)).name();
            Object handle = tracking.handle.invoke(response);
            return new Admission(result, handle == null ? null : new Ticket(provider, handle));
        });
    }

    /** Poll from a later main-thread tick. Null means unknown, not successful completion. */
    public Snapshot status(Ticket ticket) {
        if (ticket == null) return null;
        return call(null, null, (api, provider) -> {
            if (provider != ticket.provider.get() || api.tracking == null) return null;
            return api.tracking.snapshot(provider, ticket.handle);
        });
    }

    /** Never fall back to owner-wide cleanup when given a stale or unsupported ticket. */
    public boolean clearCast(Ticket ticket) {
        if (ticket == null) return false;
        return call(false, false, (api, provider) -> provider == ticket.provider.get() && api.tracking != null
                && (boolean) api.tracking.clear.invoke(provider, ticket.handle));
    }

    /** Stop preparation or the active timeline. Already released effects survive. */
    public boolean cancel(UUID caster) {
        return call(false, false, (api, provider) -> (boolean) api.cancel.invoke(provider, caster));
    }

    /** Use outside damage callbacks on encounter reset. A negative result means cleanup is unconfirmed.
     * On older Skill versions only the active timeline can be cancelled. */
    public int clearOwned(UUID caster) {
        return call(-1, -1, (api, provider) -> {
            if (api.clearOwned != null) return (int) api.clearOwned.invoke(provider, caster);
            api.cancel.invoke(provider, caster);
            return -1;
        });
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
            if (ex.getCause() instanceof Error fatal) throw fatal;
            return failure;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            binding = null;
            return failure;
        } finally {
            invoking = false;
        }
    }

    private record Tracking(Method cast, Method castAt, Method result, Method handle, Method status,
                            Method clear, Method phase, Method outcome, Method objects, Method zones,
                            Method projectiles, Method effects, Method releasedAt, Method endedAt) {
        static Tracking resolve(Class<?> type, Class<?> point) {
            try {
                Method cast = type.getMethod("castTracked", UUID.class, UUID.class, String.class, int.class);
                Method at = type.getMethod("castAtTracked", UUID.class, point, String.class, int.class);
                Class<?> response = cast.getReturnType();
                Method handle = response.getMethod("handle");
                Method status = type.getMethod("status", handle.getReturnType());
                Class<?> snapshot = status.getReturnType();
                return new Tracking(cast, at, response.getMethod("result"), handle, status,
                        type.getMethod("clearCast", handle.getReturnType()), snapshot.getMethod("phase"),
                        snapshot.getMethod("result"), snapshot.getMethod("objects"), snapshot.getMethod("zones"),
                        snapshot.getMethod("projectiles"), snapshot.getMethod("effects"),
                        snapshot.getMethod("releasedAt"), snapshot.getMethod("endedAt"));
            } catch (NoSuchMethodException legacy) {
                return null;
            }
        }

        Snapshot snapshot(Object provider, Object handle) throws ReflectiveOperationException {
            Object state = status.invoke(provider, handle);
            if (state == null) return null;
            return new Snapshot(((Enum<?>) phase.invoke(state)).name(), ((Enum<?>) outcome.invoke(state)).name(),
                    (int) objects.invoke(state), (int) zones.invoke(state), (int) projectiles.invoke(state),
                    (int) effects.invoke(state), (long) releasedAt.invoke(state), (long) endedAt.invoke(state));
        }
    }

    private record Binding(Class<?> type, Method maxLevel, Method cooldown, Method cast, Method castAt,
                           Constructor<?> vector, Constructor<?> ground, Method cancel, Method clearOwned,
                           Tracking tracking) {
        static Binding resolve(Class<?> type) throws ReflectiveOperationException {
            Method clear;
            try {
                clear = type.getMethod("clearOwned", UUID.class);
            } catch (NoSuchMethodException legacy) {
                clear = null;
            }
            // Resolve DTOs through the provider's own API to preserve class-loader identity.
            for (Method method : type.getMethods()) {
                if (!method.getName().equals("castAt") || method.getParameterCount() != 4) continue;
                Class<?> point = method.getParameterTypes()[1];
                Class<?> position = point.getMethod("position").getReturnType();
                return new Binding(type, type.getMethod("maxLevel", String.class),
                        type.getMethod("cooldownRemaining", UUID.class, String.class),
                        type.getMethod("cast", UUID.class, UUID.class, String.class, int.class),
                        type.getMethod("castAt", UUID.class, point, String.class, int.class),
                        position.getConstructor(double.class, double.class, double.class),
                        point.getConstructor(UUID.class, position, float.class),
                        type.getMethod("cancel", UUID.class), clear, Tracking.resolve(type, point));
            }
            throw new NoSuchMethodException("Incompatible Skill service: missing castAt");
        }
    }
}
