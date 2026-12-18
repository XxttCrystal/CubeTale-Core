package com.xxttcrystal.cube_tale_magic_lib.api.element;

import java.util.Objects;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;

/** Common-side metadata for an element; the icon is a standalone 16x16 texture. */
public record ElementType(ResourceLocation icon, String translationKey) {
    public ElementType {
        Objects.requireNonNull(icon, "icon");
        Objects.requireNonNull(translationKey, "translationKey");
    }

    /** Resolve this component in the viewer's language when it is displayed. */
    public MutableComponent displayName() {
        return Component.translatable(translationKey);
    }
}
