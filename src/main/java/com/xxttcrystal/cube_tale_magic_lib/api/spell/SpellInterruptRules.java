package com.xxttcrystal.cube_tale_magic_lib.api.spell;

/**
 * Chant interruption policy.
 *
 * @param interruptOnDamage cancel when the caster loses health or absorption during the chant
 * @param interruptOnMove cancel when the caster moves horizontally farther than {@code moveTolerance} from the start point
 * @param moveTolerance blocks of horizontal travel allowed before a move interrupt
 * @param movementSlow fraction of movement speed removed while chanting (0.5 = -50%); FOV is compensated client-side
 */
public record SpellInterruptRules(boolean interruptOnDamage, boolean interruptOnMove, double moveTolerance, double movementSlow) {
    public static final SpellInterruptRules DEFAULT = new SpellInterruptRules(false, false, 0.75, 0.5);
    /** Empty rules: nothing interrupts beyond the basic conditions, and chanting does not slow the caster. */
    public static final SpellInterruptRules NONE = new SpellInterruptRules(false, false, 0.75, 0);

    public SpellInterruptRules {
        if (!(moveTolerance >= 0)) throw new IllegalArgumentException("moveTolerance");
        if (!(movementSlow >= 0 && movementSlow <= 1)) throw new IllegalArgumentException("movementSlow must be within 0..1");
    }

    public SpellInterruptRules withDamage(boolean value) { return new SpellInterruptRules(value, interruptOnMove, moveTolerance, movementSlow); }
    public SpellInterruptRules withMove(boolean value, double tolerance) { return new SpellInterruptRules(interruptOnDamage, value, tolerance, movementSlow); }
    public SpellInterruptRules withSlow(double value) { return new SpellInterruptRules(interruptOnDamage, interruptOnMove, moveTolerance, value); }
}
