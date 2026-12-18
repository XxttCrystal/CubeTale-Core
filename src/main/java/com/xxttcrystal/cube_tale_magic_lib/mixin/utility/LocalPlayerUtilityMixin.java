package com.xxttcrystal.cube_tale_magic_lib.mixin.utility;

import com.xxttcrystal.cube_tale_magic_lib.utility.FlightRules;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(LocalPlayer.class)
public abstract class LocalPlayerUtilityMixin {
    @Redirect(method = "aiStep", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/item/ItemStack;canElytraFly(Lnet/minecraft/world/entity/LivingEntity;)Z"))
    private boolean cubeMagic$predictAttributeElytra(ItemStack stack, LivingEntity entity) {
        return stack.canElytraFly(entity) || FlightRules.hasElytraFlight(entity);
    }
}
