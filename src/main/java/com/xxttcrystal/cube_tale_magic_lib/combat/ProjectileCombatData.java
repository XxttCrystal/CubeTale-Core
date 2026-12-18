package com.xxttcrystal.cube_tale_magic_lib.combat;

import com.xxttcrystal.cube_tale_magic_lib.api.combat.OffensiveSnapshot;

/** Implemented on every Projectile by the common mixin. */
public interface ProjectileCombatData {
    OffensiveSnapshot cubeMagic$getSnapshot();
    void cubeMagic$setSnapshot(OffensiveSnapshot snapshot);
    boolean cubeMagic$isVelocityApplied();
    void cubeMagic$setVelocityApplied(boolean applied);
}
