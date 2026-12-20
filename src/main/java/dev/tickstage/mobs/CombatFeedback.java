package dev.tickstage.mobs;

import dev.tickstage.mobs.ai.Brain;
import dev.tickstage.mobs.config.CombatSpec.Cue;
import java.util.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.entity.Player;

final class CombatFeedback {
    private final PhaseFx fx = new PhaseFx();
    private int phase = -1;
    private long lastCast = -1, lastBreak = -1;
    private final Map<Cue, Map<UUID, Integer>> values = new HashMap<>();
    private String release = "";
    private boolean idle;

    void clear() {
        fx.close();
        phase = -1;
        lastCast = lastBreak = -1;
        idle = false;
        release = "";
        values.clear();
    }

    void release(String id) { release = id; }

    private static void play(Player player, Cue cue, boolean ended) {
        String sound = ended ? cue.endSound() : cue.sound();
        if (!sound.isEmpty()) player.playSound(player.getLocation(), sound, 1, cue.pitch());
    }

    private static void display(Player player, Cue cue, String text, List<String> bar) {
        if (text.isEmpty()) return;
        switch (cue.channel()) {
            case "chat" -> player.sendMessage(Component.text(text, NamedTextColor.GOLD));
            case "title" -> player.showTitle(Title.title(Component.text(text, NamedTextColor.GOLD),
                    Component.text(cue.subtitle())));
            default -> bar.add(text);
        }
    }

    private static void link(Actor actor, Actor child, int color, List<Player> viewers) {
        var from = actor.mob.getLocation().add(0, actor.mob.getHeight() * .7, 0);
        var delta = child.mob.getEyeLocation().toVector().subtract(from.toVector());
        int count = Math.clamp((int)Math.ceil(delta.length() * 3), 1, 48);
        delta.multiply(1.0 / count);
        var dust = new Particle.DustOptions(Color.fromRGB(color), 1.15f);
        for (int i = 0; i < count; i++) {
            from.add(delta);
            for (var player : viewers) player.spawnParticle(Particle.DUST, from, 1, dust);
        }
    }

    static String progress(long elapsed, int duration) {
        if (duration <= 0) return "";
        int bars = Math.clamp((int)(elapsed * 8 / duration), 0, 8);
        return "▮".repeat(bars) + "▯".repeat(8 - bars) + " ";
    }

    void update(Actor a, long tick, Extensions hooks, String cast, int duration, long start, long broken, long until) {
        var current = a.spec.phases().get(a.phaseIndex());
        boolean stunned = tick < until && a.control.active("stun", tick);
        if (!current.fx().isEmpty() || phase != a.phaseIndex())
            fx.update(Bukkit.getServicesManager(), a.id(), stunned ? "" : current.fx(), tick);
        if (a.encounterGroup == null ? a.brain.state() != Brain.State.COMBAT : !a.encounterGroup.fight.active()) return;
        boolean entered = phase != a.phaseIndex();
        phase = a.phaseIndex();
        boolean breaking = stunned && lastBreak != broken;
        boolean starting = !cast.isEmpty() && lastCast != start;
        boolean waiting = cast.isEmpty() && !stunned;
        if (!entered && !breaking && !starting && release.isEmpty() && tick % 4 != 0) return;
        if (starting) lastCast = start;
        if (breaking) lastBreak = broken;
        var cues = a.spec.combat().cues();
        if (cues.isEmpty()) { release = ""; return; }
        var viewers = a.home.getWorld().getPlayers().stream().filter(p -> a.participant(p, hooks)).toList();
        Map<UUID, List<String>> bars = new HashMap<>();
        for (var player : viewers) bars.put(player.getUniqueId(), new ArrayList<>());
        for (var cue : cues) {
            boolean edge;
            boolean linked = false;
            switch (cue.event()) {
                case "cast" -> {
                    if (cast.isEmpty() || stunned || !matches(cue, cast)) continue;
                    edge = starting;
                }
                case "release" -> {
                    if (release.isEmpty() || !matches(cue, release)) continue;
                    edge = true;
                }
                case "phase" -> {
                    if (!entered || !matches(cue, current.id())) continue;
                    edge = true;
                }
                case "break" -> { if (!stunned) continue; edge = breaking; }
                case "idle" -> { if (!waiting) continue; edge = !idle; }
                case "link" -> {
                    Actor child = a.nearestSummon(cue.id(), cue.range());
                    linked = child != null;
                    if (linked) link(a, child, cue.color(), viewers);
                    edge = false;
                }
                case "stacks" -> edge = false;
                default -> { continue; }
            }
            for (Player player : viewers) {
                UUID id = player.getUniqueId();
                String text = cue.text();
                boolean changed = edge;
                if (cue.event().equals("link") || cue.event().equals("stacks")) {
                    int level = cue.event().equals("link") ? (linked ? 1 : 0) : a.stacks(id, cue.id());
                    if (level < 0) continue;
                    Integer previous = values.computeIfAbsent(cue, ignored -> new HashMap<>()).put(id, level);
                    changed = previous == null || level != previous;
                    if (changed && (level > 0 || previous != null)) play(player, cue, level == 0);
                    if (cue.event().equals("link")) {
                        if (!linked) continue;
                    } else if (!text.isEmpty()) text += " " + level;
                } else if (edge) play(player, cue, false);
                if (cue.progress()) text = progress(tick - start, duration) + text;
                if (changed || cue.channel().equals("bar")) display(player, cue, text, bars.get(id));
            }
        }
        for (var state : values.values()) state.keySet().retainAll(bars.keySet());
        for (var player : viewers) {
            var lines = bars.get(player.getUniqueId());
            if (!lines.isEmpty()) player.sendActionBar(Component.text(String.join("  │  ", lines),
                    stunned ? NamedTextColor.AQUA : NamedTextColor.GOLD));
        }
        idle = waiting;
        release = "";
    }

    private static boolean matches(Cue cue, String id) {
        return cue.id().isEmpty() || cue.id().equals(id);
    }

    void victory(Actor actor, Extensions hooks) {
        for (var player : actor.home.getWorld().getPlayers()) {
            if (!actor.participant(player, hooks)) continue;
            var bar = new ArrayList<String>();
            for (var cue : actor.spec.combat().cues()) {
                if (!cue.event().equals("victory")) continue;
                play(player, cue, false);
                display(player, cue, cue.text(), bar);
            }
            if (!bar.isEmpty()) player.sendActionBar(Component.text(String.join("  │  ", bar)));
        }
    }
}
