package com.xxttcrystal.cube_tale_magic_lib.mixin.utility;

import com.xxttcrystal.cube_tale_magic_lib.utility.ExperienceDrops;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(LivingEntity.class)
public abstract class LivingExperienceMixin {
    @Shadow @Nullable protected Player lastHurtByPlayer;

    @Redirect(method = "dropExperience", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/entity/ExperienceOrb;award(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/phys/Vec3;I)V"))
    private void cubeMagic$multiplyKilledEntityExperience(ServerLevel level, Vec3 position, int original,
                                                         @Nullable Entity source) {
        LivingEntity killer = source instanceof LivingEntity living ? living : lastHurtByPlayer;
        ExperienceDrops.award(level, position, ExperienceDrops.scaledTotal(original, killer));
    }
}
