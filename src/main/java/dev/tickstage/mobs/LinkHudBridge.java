package dev.tickstage.mobs;

import dev.tickstage.mobs.config.Phase;
import java.util.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.server.ServiceRegisterEvent;
import org.bukkit.event.server.ServiceUnregisterEvent;
import org.bukkit.plugin.Plugin;

/** Resolve the optional adapter only after Bukkit advertises the Link service. */
final class LinkHudBridge implements Listener {
    private static final String API = "dev.tickstage.link.api.TickstageLinkApi";
    private final Plugin plugin;
    private final Runnable refresh;
    private Adapter link;

    interface Adapter extends Listener {
        Object provider();
        Runnable play(String id,org.bukkit.entity.Entity actor,boolean personal);
        boolean canRender(Player player, boolean plate);
        boolean show(UUID id, Player player, String title, Status status, float[] thresholds);
        boolean showPlate(UUID id, Player player, String name, Status status);
        void hide(UUID id, Collection<Player> players, boolean plate);
    }

    LinkHudBridge(Plugin plugin, Runnable refresh) {
        this.plugin = plugin;
        this.refresh = refresh;
        plugin.getServer().getPluginManager().registerEvents(this, plugin);
        for (var type : plugin.getServer().getServicesManager().getKnownServices()) select(type);
    }

    @EventHandler public void registered(ServiceRegisterEvent event) { select(event.getProvider().getService()); }
    @EventHandler public void removed(ServiceUnregisterEvent event) { select(event.getProvider().getService()); }

    private void select(Class<?> type) {
        if (!type.getName().equals(API)) return;
        var provider = plugin.getServer().getServicesManager().load(type);
        if (link != null && link.provider() == provider) return;
        if (link != null) HandlerList.unregisterAll(link);
        link = null;
        if (provider != null) {
            try {
                link = TypedLinkMobAdapter.bind(provider, refresh);
                plugin.getServer().getPluginManager().registerEvents(link, plugin);
                plugin.getLogger().info("TickstageLink boss bars and nameplates enabled");
            } catch (RuntimeException | LinkageError ex) {
                if (link != null) HandlerList.unregisterAll(link);
                link = null;
                plugin.getLogger().warning("Link HUD unavailable: " + ex);
            }
        }
        refresh.run();
    }

    Runnable play(String id,org.bukkit.entity.Entity actor,boolean personal) {
        if (link==null || id.isEmpty()) return null;
        try { return link.play(id,actor,personal); }
        catch (RuntimeException | LinkageError unavailable) { return null; }
    }

    boolean supportsPlates() { return link != null; }
    boolean canRenderPlate(Player player) { return link != null && link.canRender(player, true); }
    boolean canRenderHud(Player player) { return link != null && link.canRender(player, false); }

    boolean showPlate(UUID id, Player player, String name, Status status) {
        return link != null && link.showPlate(id, player, name, status);
    }

    boolean show(UUID id, Player player, String title, Status status, float[] thresholds) {
        return link != null && link.show(id, player, title, status, thresholds);
    }

    void hidePlate(UUID id, Collection<Player> players) {
        if (link != null && !players.isEmpty()) link.hide(id, players, true);
    }

    void hide(UUID id, Collection<Player> players) {
        if (link != null && !players.isEmpty()) link.hide(id, players, false);
    }

    record Status(String subtitle, float hp, float shield, double height) {
        static Status of(String subtitle, double health, double maxHealth, double shield, double maxShield, double height) {
            return new Status(subtitle, ratio(health, maxHealth), ratio(shield, maxShield), height);
        }

        private static float ratio(double value, double max) {
            return max > 0 ? (float) Math.clamp(value / max, 0, 1) : 0;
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
