package com.xxttcrystal.cube_tale_magic_lib.mixin.combat;

import com.xxttcrystal.cube_tale_magic_lib.api.weapon.SpearItem;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LivingEntity.class)
abstract class SpearSwingMixin {
    @Inject(method="getCurrentSwingDuration",at=@At("RETURN"),cancellable=true)
    private void cubeMagic$spearSwing(CallbackInfoReturnable<Integer> callback) {
        if(((LivingEntity)(Object)this).getMainHandItem().getItem() instanceof SpearItem spear) callback.setReturnValue(spear.material().swingTicks+callback.getReturnValue()-6);
    }
}
