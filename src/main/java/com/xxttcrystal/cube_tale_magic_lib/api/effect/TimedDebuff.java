package com.xxttcrystal.cube_tale_magic_lib.api.effect;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;

/** A single tier. Each accepted application replaces its timer, or adds up to the specified cap. */
public class TimedDebuff extends MobEffect {
    private final int cumulativeLimit;

    public TimedDebuff(int color) { this(color, 0); }

    public TimedDebuff(int color, int cumulativeLimit) {
        super(MobEffectCategory.HARMFUL, color);
        this.cumulativeLimit = cumulativeLimit;
    }

    public int duration(int remaining, int incoming) {
        if (cumulativeLimit == 0) return incoming;
        if (incoming < 0 || remaining < 0) return cumulativeLimit;
        return (int)Math.min(cumulativeLimit, (long)remaining + incoming);
    }
}
