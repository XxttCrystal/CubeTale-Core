package com.xxttcrystal.cube_tale_magic_lib.api.spell;

/** How the chant phase of a spell behaves. */
public enum CastMode {
    /** No chant; checks pass and the spell resolves in the same call. */
    INSTANT,
    /** Starts on press, continues without holding, and resolves automatically at {@code chantTicks}. */
    CHANT_RELEASE,
    /** Chant fills while held; {@link com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCaster#release} resolves with the charge ratio. */
    CHARGE_HOLD,
    /** Starts on a tap, resolves every {@code resolveInterval} ticks until cancelled, duration ends or mana runs out. */
    CONTINUOUS
}
