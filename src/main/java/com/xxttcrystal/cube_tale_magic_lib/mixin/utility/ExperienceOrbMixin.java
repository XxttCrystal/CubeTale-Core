package com.xxttcrystal.cube_tale_magic_lib.mixin.utility;

import com.xxttcrystal.cube_tale_magic_lib.utility.GroupedExperienceOrb;
import net.minecraft.world.entity.ExperienceOrb;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ExperienceOrb.class)
public abstract class ExperienceOrbMixin implements GroupedExperienceOrb {
    @Shadow private int count;

    @Override
    public void cubeMagic$setExperienceCount(int count) { this.count = Math.max(1, count); }

    @Override
    public int cubeMagic$getExperienceCount() { return count; }
}
