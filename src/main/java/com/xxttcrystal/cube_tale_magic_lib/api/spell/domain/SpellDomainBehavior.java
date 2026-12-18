package com.xxttcrystal.cube_tale_magic_lib.api.spell.domain;

import net.minecraft.world.phys.Vec3;

/**
 * Shared registered behavior for entity-free persistent spell areas. Store per-area state in
 * {@link DomainContext#data()}, never in this registry singleton. Hooks run on the logical server.
 */
public abstract class SpellDomainBehavior {
    public boolean tickOnCreation() { return true; }

    public abstract void onTick(DomainContext context);

    /**
     * Normalizes saved state before spatial/follower indexing, including areas in unloaded chunks.
     * This load-only hook has no world access; return non-null state and keep per-area data out of the singleton.
     * A changed result is persisted even if the area stays paused. New spawns use their supplied state directly.
     */
    public DomainState normalizeLoadedState(Vec3 anchor, DomainState state) { return state; }

    /** Invoked once for a newly spawned area; loading a save instead invokes onResume. */
    public void onStart(DomainContext context) {}
    public void onPause(DomainContext context) {}
    public void onResume(DomainContext context) {}
    public void onEnd(DomainContext context) {}
}
