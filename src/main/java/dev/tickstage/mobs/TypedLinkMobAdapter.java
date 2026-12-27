package dev.tickstage.mobs;

import dev.tickstage.link.api.*;
import dev.tickstage.mobs.LinkHudBridge.Status;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;

record TypedLinkMobAdapter(TickstageLinkApi provider, LinkUiService ui, LinkOverlayService overlays,
                           Runnable refresh) implements LinkHudBridge.Adapter {
    static LinkHudBridge.Adapter bind(Object provider, Runnable refresh) {
        var api = (TickstageLinkApi) provider;
        return new TypedLinkMobAdapter(api, api.ui(), api.overlays(), refresh);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void changed(LinkPlayerStateEvent event) { refresh.run(); }

    @Override public Runnable play(String id,org.bukkit.entity.Entity actor,boolean personal) {
        var api=provider.timelines();
        var run=personal ? api.playFor(id,(Player)actor) : api.play(id,actor,null,java.util.Map.of(),e->{});
        return run::close;
    }

    @Override public boolean canRender(Player player, boolean plate) {
        try { return plate ? overlays.canRenderOverlays(player) : ui.canRenderHud(player); }
        catch (RuntimeException | LinkageError unavailable) { return false; }
    }

    @Override public boolean showPlate(UUID id, Player player, String name, Status status) {
        try {
            var plate = new HologramSpec(id.getMostSignificantBits(), id, 0d, status.height() + .62, 0d,
                    List.of(name), true, status.hp(), status.shield(), 0xffec4535, 32f, .94f, 0xc0181625);
            return overlays.upsertHologram(plate, List.of(player)) == 1;
        } catch (RuntimeException | LinkageError unavailable) { return false; }
    }

    @Override public boolean show(UUID id, Player player, String title, Status status, float[] thresholds) {
        try {
            var bar = new BossBarSpec(id, title, status.subtitle(), status.hp(), status.shield(), thresholds,
                    0xffec4535, 0xff52dbff);
            return ui.upsertBossBar(bar, List.of(player)) == 1;
        } catch (RuntimeException | LinkageError unavailable) { return false; }
    }

    @Override public void hide(UUID id, Collection<Player> players, boolean plate) {
        try {
            if (plate) overlays.removeHologram(id.getMostSignificantBits(), players);
            else ui.removeBossBar(id, players);
        } catch (RuntimeException | LinkageError ignored) {
            // Session teardown also clears tracked bars and holograms.
        }
    }
}
