package com.xxttcrystal.cube_tale_magic_lib.api.damage;

import java.util.Objects;
import javax.annotation.Nullable;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;

/** A tree node whose tag contains only its directly assigned damage types. */
public record DamageBranch(
        @Nullable ResourceKey<DamageBranch> parent,
        TagKey<DamageType> directTypes,
        String translationKey) {
    public DamageBranch {
        Objects.requireNonNull(directTypes, "directTypes");
        Objects.requireNonNull(translationKey, "translationKey");
    }

    public MutableComponent displayName() {
        return Component.translatable(translationKey);
    }
}
