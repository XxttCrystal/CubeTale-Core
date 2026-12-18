package com.xxttcrystal.cube_tale_magic_lib.api.spell;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import java.util.Objects;
import net.minecraft.resources.ResourceLocation;

/** Reserved IDs shared by the library's multi-form API and client HUD contract. */
public final class SpellResourceIds {
    /** Protocol-stable payload id used by the B-key form cycle request. */
    public static final ResourceLocation FORM_CYCLE_PACKET = id("spell_form_cycle");
    /** Protocol-stable fallback form id for spells that do not author alternate forms. */
    public static final ResourceLocation FORM_DEFAULT = id("default");
    public static final String FORM_KEY_PREFIX = "spell.%s.form.%s";
    public static final String FORM_SWITCH_KEY = "key." + CubeTaleMagicLib.MOD_ID + ".cycle_spell_form";
    /** B-key requests are accepted at most once per half second on the server. */
    public static final int FORM_SWITCH_INTERVAL_TICKS = 10;

    /** The shared cooldown is keyed by the registered spell id, never by a form id. */
    public static ResourceLocation cooldownKey(ResourceLocation spell) {
        return Objects.requireNonNull(spell, "spell");
    }

    private SpellResourceIds() {}
    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, path); }
}
