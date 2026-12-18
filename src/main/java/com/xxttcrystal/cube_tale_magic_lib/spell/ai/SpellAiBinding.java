package com.xxttcrystal.cube_tale_magic_lib.spell.ai;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.LivingEntity;

/** One entity type or entity-type tag can be bound to a reusable profile. */
public record SpellAiBinding(Optional<ResourceLocation> entityType, Optional<ResourceLocation> entityTag,
                              ResourceLocation profile, int priority) {
    public static final Codec<SpellAiBinding> CODEC = RecordCodecBuilder.create(i -> i.group(
            ResourceLocation.CODEC.optionalFieldOf("entity_type").forGetter(SpellAiBinding::entityType),
            ResourceLocation.CODEC.optionalFieldOf("entity_tag").forGetter(SpellAiBinding::entityTag),
            ResourceLocation.CODEC.fieldOf("profile").forGetter(SpellAiBinding::profile),
            Codec.INT.optionalFieldOf("priority", 0).forGetter(SpellAiBinding::priority)
    ).apply(i, SpellAiBinding::new));

    public SpellAiBinding {
        if (entityType.isPresent() == entityTag.isPresent()) throw new IllegalArgumentException("exactly one entity_type or entity_tag required");
        java.util.Objects.requireNonNull(profile);
    }

    public boolean matches(LivingEntity entity) {
        return entityType.map(id -> net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).equals(id))
                .orElseGet(() -> entity.getType().is(TagKey.create(Registries.ENTITY_TYPE, entityTag.orElseThrow())));
    }
}
