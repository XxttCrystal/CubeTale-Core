package com.xxttcrystal.cube_tale_magic_lib.api.vitality;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.Event;

/** Fired after a positive sourced heal, even if already full. Health excludes absorption. */
public final class AttributedHealEvent extends Event {
    public final Entity healer;
    public final LivingEntity target;
    public final double before;
    public final float maximum;
    public final double after;

    AttributedHealEvent(Entity healer, LivingEntity target, double before, float maximum, double after) {
        this.healer = healer;
        this.target = target;
        this.before = before;
        this.maximum = maximum;
        this.after = after;
    }
}
