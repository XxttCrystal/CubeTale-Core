package com.xxttcrystal.cube_tale_magic_lib.api.spell.ai;

import com.mojang.serialization.MapCodec;
import java.util.Objects;

public record SpellAiConditionType<T extends SpellAiCondition>(MapCodec<T> codec) {
    public SpellAiConditionType { Objects.requireNonNull(codec); }
}
