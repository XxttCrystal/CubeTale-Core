package com.xxttcrystal.cube_tale_magic_lib.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.xxttcrystal.cube_tale_magic_lib.api.weapon.SpearItem;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LocalPlayer.class)
abstract class SpearMovementMixin {
    @ModifyExpressionValue(method={"aiStep","canStartSprinting"},at=@At(value="INVOKE",target="Lnet/minecraft/client/player/LocalPlayer;isUsingItem()Z"))
    private boolean cubeMagic$slowWhileUsing(boolean using) {
        return using && !(((LocalPlayer)(Object)this).getUseItem().getItem() instanceof SpearItem);
    }
}
