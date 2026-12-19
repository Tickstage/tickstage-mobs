package dev.tickstage.mobs;

import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

/** Read-only observation delivered on the next server tick. The actor may already be gone. */
public final class MobLifecycleEvent extends Event {
    private static final HandlerList HANDLERS = new HandlerList();
    public enum Kind { SPAWN, ENGAGE, TARGET, PHASE, DISENGAGE, RESET, DEATH, REMOVE, UNLOAD }
    private final Kind kind;
    private final MobsApi.Snapshot snapshot;

    MobLifecycleEvent(Kind kind, MobsApi.Snapshot snapshot) {
        this.kind = kind;
        this.snapshot = snapshot;
    }

    public Kind kind() { return kind; }
    public MobsApi.Snapshot snapshot() { return snapshot; }
    @Override public HandlerList getHandlers() { return HANDLERS; }
    public static HandlerList getHandlerList() { return HANDLERS; }
}
