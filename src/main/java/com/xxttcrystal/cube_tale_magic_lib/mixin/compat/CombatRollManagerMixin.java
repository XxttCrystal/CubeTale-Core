package com.xxttcrystal.cube_tale_magic_lib.mixin.compat;

import com.xxttcrystal.cube_tale_magic_lib.api.effect.ActionRestrictions;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "net.combat_roll.internals.RollManager", remap = false)
abstract class CombatRollManagerMixin {
    @Shadow private int timeSinceLastRoll;
    @Shadow public abstract boolean isRolling();
    @Shadow public static int rollDuration() { throw new AssertionError(); }

    @Inject(method = "isRollAvailable", at = @At("HEAD"), cancellable = true)
    private void cubeMagic$preventStunnedRoll(Player player, CallbackInfoReturnable<Boolean> callback) {
        if (ActionRestrictions.stunned(player)) callback.setReturnValue(false);
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void cubeMagic$endStunnedRoll(LocalPlayer player, CallbackInfo callback) {
        if (ActionRestrictions.stunned(player) && isRolling()) timeSinceLastRoll = rollDuration() + 1;
    }
}
