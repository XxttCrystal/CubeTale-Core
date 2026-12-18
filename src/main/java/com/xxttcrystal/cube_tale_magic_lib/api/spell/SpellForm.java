package com.xxttcrystal.cube_tale_magic_lib.api.spell;

import java.util.Objects;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * One authored form of a spell. Forms share the spell's level, mana and cooldown unless the spell
 * implementation deliberately changes those values; the form is the gameplay presentation/logic
 * selector captured at cast start.
 */
public record SpellForm(ResourceLocation id, String translationKey, int durationTicks, boolean followsCaster) {
    /** Stable fallback used by spells that do not define alternate forms. */
    public static final SpellForm DEFAULT = new SpellForm(
            ResourceLocation.fromNamespaceAndPath("cube_tale_magic_lib", "default"),
            "spell.cube_tale_magic_lib.form.default", 0, false);

    /** Compatibility constructor for forms whose timing is owned by the spell implementation. */
    public SpellForm(ResourceLocation id, String translationKey) {
        this(id, translationKey, 0, false);
    }

    public SpellForm {
        Objects.requireNonNull(id, "id");
        if (translationKey == null || translationKey.isBlank())
            throw new IllegalArgumentException("translationKey must not be blank");
        if (durationTicks < 0) throw new IllegalArgumentException("durationTicks must be non-negative");
    }

    public Component displayName() { return Component.translatable(translationKey); }
}
