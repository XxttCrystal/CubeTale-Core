package com.xxttcrystal.cube_tale_magic_lib.api.spell.projectile;

/**
 * A camera-facing ribbon left behind a {@link SpellProjectile}, drawn by the {@code spell_trail} GLSL program.
 * Points are sampled every client tick and fade over {@code lifetime} ticks, so the trail stays visible for a while
 * after the projectile hits something.
 *
 * @param style {@link Style#GLOW}: bright core and soft halo; {@link Style#SMOKE}: soft, noisy, darker plume that
 *        widens as it ages
 * @param width ribbon width in blocks at the head; along the trail it narrows on an S curve to exactly 0 at the tail
 * @param lifetime ticks a point lasts
 * @param headArgb colour at the projectile
 * @param tailArgb colour the point fades to by the end of its life
 */
public record SpellTrail(Style style, float width, int lifetime, int headArgb, int tailArgb) {
    public enum Style { GLOW, SMOKE }

    public SpellTrail {
        if (!(width > 0) || lifetime < 1) throw new IllegalArgumentException("width > 0, lifetime >= 1");
    }

    public static SpellTrail glow(float width, int lifetime, int headArgb, int tailArgb) {
        return new SpellTrail(Style.GLOW, width, lifetime, headArgb, tailArgb);
    }

    public static SpellTrail smoke(float width, int lifetime, int headArgb, int tailArgb) {
        return new SpellTrail(Style.SMOKE, width, lifetime, headArgb, tailArgb);
    }
}
