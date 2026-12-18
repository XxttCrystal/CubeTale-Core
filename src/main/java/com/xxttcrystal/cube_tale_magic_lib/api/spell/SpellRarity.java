package com.xxttcrystal.cube_tale_magic_lib.api.spell;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

/**
 * Spell rarity, lowest to highest: E, D, C, B, A, S. It usually stands for how hard a spell is to obtain; for now it
 * is a registered definition used for display (names, codex, tooltips) and has no gameplay effect.
 */
public enum SpellRarity {
    /** Grey. */
    E(0xAAAAAA),
    /** White. */
    D(0xFFFFFF),
    /** Yellow. */
    C(0xFFE15A),
    /** Light blue. */
    B(0x7CC8FF),
    /** Purple. */
    A(0xB97CFF),
    /** Red. */
    S(0xFF5A5A);

    private final int rgb;

    SpellRarity(int rgb) { this.rgb = rgb; }

    /** Display colour as 0xRRGGBB. */
    public int rgb() { return rgb; }

    public Style style() { return Style.EMPTY.withColor(TextColor.fromRgb(rgb)); }

    /** The rarity letter in its colour. */
    public MutableComponent letter() { return Component.literal(name()).withStyle(style()); }
}
