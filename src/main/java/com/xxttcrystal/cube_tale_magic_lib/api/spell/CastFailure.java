package com.xxttcrystal.cube_tale_magic_lib.api.spell;

import net.minecraft.network.chat.Component;

/** Typed reasons a cast attempt is rejected before the chant begins. */
public enum CastFailure {
    ALREADY_CASTING, ON_COOLDOWN, NOT_ENOUGH_MANA, NO_TARGET, TARGET_OUT_OF_RANGE, NO_LINE_OF_SIGHT,
    INVALID_CASTER, SPELL_REJECTED, EVENT_CANCELLED, CHAIN_BUSY,
    /** A MANUAL chain recast before the node's minimum interval; the chain keeps waiting. */
    CHAIN_TOO_EARLY,
    /** A player cast of a spell the player has not learned (spell cores are exempt). */
    NOT_LEARNED,
    /** A ground-placed spell aimed at the air or at a point not resting on a block. */
    NO_GROUND;

    public String translationKey() {
        return "spell.cube_tale_magic_lib.failure." + name().toLowerCase(java.util.Locale.ROOT);
    }

    public Component message() { return Component.translatable(translationKey()); }
}
