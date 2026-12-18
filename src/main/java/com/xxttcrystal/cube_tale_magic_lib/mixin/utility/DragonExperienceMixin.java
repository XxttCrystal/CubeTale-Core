package com.xxttcrystal.cube_tale_magic_lib.mixin.utility;

import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import com.xxttcrystal.cube_tale_magic_lib.utility.ExperienceDrops;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The dragon has a separate, delayed death-drop path; round its whole reward only once. */
@Mixin(EnderDragon.class)
public abstract class DragonExperienceMixin {
    @Shadow @Nullable private Player unlimitedLastHurtByPlayer;
    @Unique private boolean cubeMagic$xpInitialized;
    @Unique private double cubeMagic$xpMultiplier = 1;
    @Unique private long cubeMagic$xpOriginal;
    @Unique private int cubeMagic$xpPaid;

    @Inject(method = "tickDeath", at = @At("HEAD"))
    private void cubeMagic$captureDragonKiller(CallbackInfo ci) {
        EnderDragon dragon = (EnderDragon) (Object) this;
        if (!dragon.level().isClientSide && !cubeMagic$xpInitialized) {
            DamageSource source = dragon.getLastDamageSource();
            LivingEntity killer = source != null && source.getEntity() instanceof LivingEntity living
                    ? living : unlimitedLastHurtByPlayer;
            cubeMagic$xpMultiplier = killer == null ? 1 : ModAttributes.value(killer, "experience_multiplier");
            cubeMagic$xpInitialized = true;
        }
    }

    @Redirect(method = "tickDeath", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/entity/ExperienceOrb;award(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/phys/Vec3;I)V"))
    private void cubeMagic$scaleDragonTotal(ServerLevel level, Vec3 position, int original) {
        cubeMagic$xpOriginal += Math.max(0, original);
        double scaled = cubeMagic$xpOriginal * cubeMagic$xpMultiplier;
        int total = scaled >= Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) Math.max(0, Math.floor(scaled));
        int award = total - cubeMagic$xpPaid;
        cubeMagic$xpPaid = total;
        ExperienceDrops.award(level, position, award);
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void cubeMagic$saveDragonXp(CompoundTag tag, CallbackInfo ci) {
        if (!cubeMagic$xpInitialized) return;
        CompoundTag state = new CompoundTag();
        state.putDouble("Multiplier", cubeMagic$xpMultiplier);
        state.putLong("Original", cubeMagic$xpOriginal);
        state.putInt("Paid", cubeMagic$xpPaid);
        tag.put("CubeMagicDeathExperience", state);
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void cubeMagic$loadDragonXp(CompoundTag tag, CallbackInfo ci) {
        if (!tag.contains("CubeMagicDeathExperience", CompoundTag.TAG_COMPOUND)) return;
        CompoundTag state = tag.getCompound("CubeMagicDeathExperience");
        double multiplier = state.getDouble("Multiplier");
        cubeMagic$xpMultiplier = Double.isFinite(multiplier) ? Math.clamp(multiplier, 0, Integer.MAX_VALUE) : 1;
        cubeMagic$xpOriginal = Math.max(0, state.getLong("Original"));
        cubeMagic$xpPaid = Math.max(0, state.getInt("Paid"));
        cubeMagic$xpInitialized = true;
    }
}
