package dev.tickstage.mobs;

import java.lang.reflect.Proxy;
import java.util.*;
import org.bukkit.plugin.ServicesManager;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PhaseFxTest {
    public record Start(UUID instanceId) {}
    public interface Fx {
        Start start(UUID owner, String id, boolean hold);
        boolean stop(UUID id);
        boolean active(UUID id);
    }
    public static final class Provider implements Fx {
        final Set<UUID> live = new HashSet<>();
        int starts;
        public Start start(UUID owner, String id, boolean hold) {
            assertTrue(hold);
            starts++;
            if (id.equals("missing")) return new Start(null);
            UUID key = UUID.randomUUID();
            live.add(key);
            return new Start(key);
        }
        public boolean stop(UUID key) { return live.remove(key); }
        public boolean active(UUID key) { return live.contains(key); }
    }
    private Provider provider = new Provider();
    private final ServicesManager services = (ServicesManager)Proxy.newProxyInstance(
            getClass().getClassLoader(), new Class[]{ServicesManager.class}, (proxy,method,args) -> switch(method.getName()) {
                case "getKnownServices" -> List.of(Fx.class);
                case "load" -> provider;
                default -> throw new AssertionError(method);
            });
    @Test void phasesHideAndRebindWithoutTouchingOtherInstances() {
        var fx = new PhaseFx(Fx.class.getName());
        var owner = UUID.randomUUID();
        fx.update(services, owner, "a", 1);
        var first = provider.live.iterator().next();
        fx.update(services, owner, "a", 2);
        assertEquals(1, provider.starts);
        fx.update(services, owner, "b", 3);
        assertFalse(provider.live.contains(first));
        assertEquals(1, provider.live.size());
        fx.update(services, owner, "", 4);
        assertTrue(provider.live.isEmpty());
        fx.update(services, owner, "b", 5);
        var old = provider;
        var other = UUID.randomUUID();
        old.live.add(other);
        provider = new Provider();
        fx.update(services, owner, "b", 6);
        assertEquals(Set.of(other), old.live);
        assertEquals(1, provider.live.size());
        provider.live.clear();
        fx.update(services, owner, "b", 27);
        assertEquals(2, provider.starts);
        fx.close();
        fx.close();
        assertTrue(provider.live.isEmpty());
        fx.update(services, owner, "missing", 30);
        fx.update(services, owner, "missing", 31);
        assertEquals(3, provider.starts);
        assertTrue(provider.live.isEmpty());
    }
}
