package com.xxttcrystal.cube_tale_magic_lib.api.combat;

/**
 * A damage source or direct damage entity carrying the caster's saved offensive attributes.
 * Implementations return a non-null snapshot and own its capture and persistence; damage attribution stays on the
 * damage source. The combat pipeline checks the source first, then its direct entity, before the ordinary
 * projectile or live-caster fallback.
 */
public interface OffensiveSnapshotSource {
    OffensiveSnapshot offensiveSnapshot();
}
