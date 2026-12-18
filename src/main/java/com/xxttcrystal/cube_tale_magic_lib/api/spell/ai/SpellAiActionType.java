package com.xxttcrystal.cube_tale_magic_lib.api.spell.ai;

import com.mojang.serialization.MapCodec;

public record SpellAiActionType<T extends SpellAiAction>(MapCodec<T> codec) {}
