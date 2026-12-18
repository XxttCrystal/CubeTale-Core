package com.xxttcrystal.cube_tale_magic_lib.mixin.client;

import com.xxttcrystal.cube_tale_magic_lib.api.weapon.SpearItem;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class SpearMiningMixin {
    @Inject(method="continueAttack",at=@At("HEAD"),cancellable=true)
    private void cubeMagic$noMiningSwing(boolean held,CallbackInfo callback) {
        var player=((Minecraft)(Object)this).player;
        if(held && player!=null && player.getMainHandItem().getItem() instanceof SpearItem) callback.cancel();
    }
}
