package com.xxttcrystal.cube_tale_magic_lib.api.spell.ai;

import com.mojang.serialization.Codec;

/** Extensible, stateless condition. Content mods register their own condition type and MapCodec. */
public interface SpellAiCondition {
    Codec<SpellAiCondition> CODEC = Codec.lazyInitialized(SpellAiTypes::conditionCodec);
    SpellAiConditionType<?> type();
    boolean test(SpellAiContext context);
}
