package dev.tickstage.mobs;

import dev.tickstage.mobs.config.Phase;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.server.ServiceRegisterEvent;
import org.bukkit.event.server.ServiceUnregisterEvent;
import org.bukkit.plugin.Plugin;

/** All optional Link types are resolved through the service's class loader. */
final class LinkHudBridge implements Listener {
    private static final String API = "dev.tickstage.link.api.TickstageLinkApi";
    private final Plugin plugin;
    private final Runnable refresh;
    private final Listener states = new Listener() {};
    private Object provider, ui;
    private Method capable, upsert, remove;
    private Constructor<?> spec;

    LinkHudBridge(Plugin plugin, Runnable refresh) {
        this.plugin = plugin;
        this.refresh = refresh;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        var services = plugin.getServer().getServicesManager();
        for (var type : services.getKnownServices())
            if (type.getName().equals(API)) bind(type, services.load(type));
    }

    @EventHandler public void registered(ServiceRegisterEvent event) {
        var entry = event.getProvider();
        if (entry.getService().getName().equals(API)) bind(entry.getService(), entry.getProvider());
    }

    @EventHandler public void removed(ServiceUnregisterEvent event) {
        if (event.getProvider().getProvider() != provider) return;
        HandlerList.unregisterAll(states);
        provider = ui = null;
        spec = null;
        capable = upsert = remove = null;
        refresh.run();
    }

    private void bind(Class<?> api, Object instance) {
        if (instance == null || provider == instance) return;
        try {
            var loader = api.getClassLoader();
            String prefix = api.getPackageName() + ".";
            var method = api.getMethod("ui");
            var service = method.getReturnType();
            var boss = loader.loadClass(prefix + "BossBarSpec");
            spec = boss.getConstructor(UUID.class, String.class, String.class, float.class, float.class,
                    float[].class, int.class, int.class);
            capable = service.getMethod("canRenderHud", Player.class);
            upsert = service.getMethod("upsertBossBar", boss, Collection.class);
            remove = service.getMethod("removeBossBar", UUID.class, Collection.class);
            var event = loader.loadClass(prefix + "LinkPlayerStateEvent").asSubclass(Event.class);
            HandlerList.unregisterAll(states);
            plugin.getServer().getPluginManager().registerEvent(event, states, EventPriority.MONITOR,
                    (listener, change) -> refresh.run(), plugin);
            ui = method.invoke(instance);
            provider = instance;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) {
            ui = null;
            plugin.getLogger().warning("Link HUD unavailable: " + ex);
        }
        refresh.run();
    }

    boolean canRenderHud(Player player) {
        try { return ui != null && (boolean) capable.invoke(ui, player); }
        catch (ReflectiveOperationException | RuntimeException | LinkageError ex) { return false; }
    }

    record Status(String subtitle, float hp, float shield) {}

    boolean show(UUID id, Player player, String title, Status status, float[] thresholds) {
        try {
            var bar = spec.newInstance(id, title, status.subtitle, status.hp, status.shield, thresholds,
                    0xffec4535, 0xff52dbff);
            return (int) upsert.invoke(ui, bar, List.of(player)) == 1;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ex) { return false; }
    }

    void hide(UUID id, Collection<Player> players) {
        if (ui == null || players.isEmpty()) return;
        try { remove.invoke(ui, id, players); }
        catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            // Link also clears its tracked bars on session teardown.
        }
    }

    static float[] markers(List<Phase> phases) {
        var values = phases.stream().map(p -> (float) p.threshold()).filter(x -> x > 0 && x < 1)
                .distinct().limit(8).sorted().toList();
        float[] markers = new float[values.size()];
        for (int i = 0; i < markers.length; i++) markers[i] = values.get(i);
        return markers;
    }
}
