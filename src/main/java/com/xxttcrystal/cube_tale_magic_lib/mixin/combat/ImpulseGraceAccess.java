package com.xxttcrystal.cube_tale_magic_lib.mixin.combat;

import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Player.class)
public interface ImpulseGraceAccess {
    @Accessor("currentImpulseContextResetGraceTime") int cubeMagic$grace();
    @Accessor("currentImpulseContextResetGraceTime") void cubeMagic$setGrace(int ticks);
}
