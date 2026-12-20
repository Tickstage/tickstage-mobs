package dev.tickstage.mobs;

import java.lang.reflect.Method;
import java.util.UUID;
import org.bukkit.plugin.ServicesManager;

final class PhaseFx {
    private final String serviceName;
    private Object owner;
    private Class<?> type;
    private Method stop, active;
    private UUID instance;
    private String effect = "";
    private long check;

    PhaseFx() { this("dev.tickstage.skill.paper.api.TickstageFxApi"); }
    PhaseFx(String serviceName) { this.serviceName = serviceName; }

    void close() {
        try {
            if (instance != null) stop.invoke(owner, instance);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
        } finally {
            instance = null;
            owner = null;
            type = null;
            stop = active = null;
            effect = "";
            check = 0;
        }
    }

    void update(ServicesManager services, UUID anchor, String desired, long now) {
        if (!desired.equals(effect)) close();
        if (desired.isEmpty()) return;
        try {
            if (owner != null && services.load(type) != owner) close();
            if (now < check) return;
            if (instance != null) {
                if ((boolean) active.invoke(owner, instance)) {
                    check = now + 20;
                    return;
                }
                close();
            }
            effect = desired;
            check = now + 40;
            for (var api : services.getKnownServices()) {
                if (!api.getName().equals(serviceName)) continue;
                var provider = services.load(api);
                if (provider == null) continue;
                Method start = api.getMethod("start", UUID.class, String.class, boolean.class);
                Method id = start.getReturnType().getMethod("instanceId");
                stop = api.getMethod("stop", UUID.class);
                active = api.getMethod("active", UUID.class);
                instance = (UUID) id.invoke(start.invoke(provider, anchor, desired, true));
                if (instance != null) {
                    type = api;
                    owner = provider;
                    check = now + 20;
                }
                return;
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            close();
            effect = desired;
            check = now + 40;
        }
    }
}
