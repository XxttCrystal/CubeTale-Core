package com.xxttcrystal.cube_tale_magic_lib.api.spell;

/** Why an active cast ended; always delivered to {@link Spell#onComplete}. */
public enum CastEndReason {
    COMPLETED, CANCELLED, RELEASED_EARLY, INTERRUPTED_DAMAGE, INTERRUPTED_MOVEMENT, INTERRUPTED_CONDITION,
    INTERRUPTED_TARGET, INTERRUPTED_MANA, DEATH, DIMENSION_CHANGE, LOGOUT, UNLOADED, REPLACED;

    /** Whether the spell took effect at least in the normal way (not interrupted). */
    public boolean isSuccess() { return this == COMPLETED; }
}
