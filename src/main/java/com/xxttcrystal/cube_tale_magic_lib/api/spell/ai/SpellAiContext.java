package com.xxttcrystal.cube_tale_magic_lib.api.spell.ai;

import java.util.Objects;
import java.util.function.BiPredicate;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;

/** Server-side inputs for a condition evaluation. Event history is supplied by the controller. */
public record SpellAiContext(LivingEntity caster, @Nullable LivingEntity target, RecentEvents events,
                             BiPredicate<LivingEntity, LivingEntity> allies) {
    public SpellAiContext {
        Objects.requireNonNull(caster);
        Objects.requireNonNull(events);
        Objects.requireNonNull(allies);
    }

    public SpellAiContext(LivingEntity caster, @Nullable LivingEntity target, RecentEvents events) {
        this(caster, target, events, com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellRelations::isAlly);
    }

    @FunctionalInterface
    public interface RecentEvents {
        RecentEvents NONE = (type, ticks, related) -> false;
        /** Null related accepts any source/subject of this event. */
        boolean has(ResourceLocation type, int withinTicks, @Nullable LivingEntity related);
        /** Immutable occurrences for custom predicates that inspect their registered event payloads. */
        default java.util.List<SpellAiSignal<?>> recent(ResourceLocation type, int withinTicks) { return java.util.List.of(); }
    }
}
