package dev.tickstage.mobs;

import dev.tickstage.mobs.config.ModelSpec;
import dev.tickstage.mobs.model.ModelBridge;
import org.bukkit.Location;
import org.bukkit.entity.Mob;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

final class Appearance {
    private final ModelSpec spec;
    private final Mob mob;
    private final ModelBridge bridge;
    private ModelBridge.Attachment session;
    private final Map<String,Integer> counts = new LinkedHashMap<>();
    private Location last;
    private String loop;
    private String diagnostic = "pending";
    private long retry;
    private int attempts;
    private boolean closed;
    private boolean rotated;
    private boolean preparing;

    Appearance(ModelSpec spec, Mob mob, ModelBridge bridge) {
        this.spec = spec;
        this.mob = mob;
        this.bridge = bridge;
    }

    private void attach(long tick) {
        if (closed || tick < retry || attempts >= 4 && !spec.provider().equals("tickstage")) return;
        attempts++;
        retry = tick + 100;
        session = bridge.attach(mob, spec);
        diagnostic = bridge.diagnostic();
        if (session != null) last = mob.getLocation();
    }

    void sample(long tick) {
        if (spec == null || closed) return;
        if (session != null && !session.valid()) {
            session.close();
            session = null;
            preparing = false;
            loop = null;
        }
        if (session == null) attach(tick);
        if (session == null) return;
        Location at = mob.getLocation();
        if (spec.yawOffset() != 0)
            rotated = session.rotate(Location.normalizeYaw((float) (at.getYaw() + spec.yawOffset())));
        boolean moving = at.getWorld() == last.getWorld() && at.distanceSquared(last) > .012;
        last = at;
        String event = moving ? "walk" : "idle";
        String next = spec.animations().get(event);
        if (Objects.equals(loop, next)) return;
        if (loop != null) session.stop(loop);
        loop = next;
        if (next != null && session.play(next, true)) counts.merge(event, 1, Integer::sum);
    }

    void preparing(boolean active) {
        if (session == null || closed || preparing == active) return;
        if (active) {
            String clip = spec.animations().get("castWindup");
            if (clip == null || !session.prepare(clip)) return;
            counts.merge("castWindup", 1, Integer::sum);
        } else session.endPrepare();
        preparing = active;
    }

    void cue(String event) {
        if (session == null || closed) return;
        String name = spec.animations().get(event);
        if (name != null && session.play(name, false)) counts.merge(event, 1, Integer::sum);
    }

    void close(boolean death) {
        if (closed) return;
        closed = true;
        if (session != null && !(death && "tickstage".equals(spec.provider()))) session.close();
        session = null;
    }

    boolean attached() { return session != null; }

    String trace() {
        if (spec == null) return "";
        return " model=" + spec.id() + " attached=" + attached() + " rotated=" + rotated + " animations=" + counts
                + " preparing=" + preparing + " modelStatus=" + (session == null ? diagnostic : session.diagnostic());
    }
}
