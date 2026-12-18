package com.xxttcrystal.cube_tale_magic_lib.mixin.utility;

import com.xxttcrystal.cube_tale_magic_lib.utility.FlightRules;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(LivingEntity.class)
public abstract class LivingElytraMixin {
    @Redirect(method = "updateFallFlying", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/item/ItemStack;canElytraFly(Lnet/minecraft/world/entity/LivingEntity;)Z"))
    private boolean cubeMagic$maintainAttributeElytra(ItemStack stack, LivingEntity entity) {
        return stack.canElytraFly(entity) || FlightRules.hasElytraFlight(entity);
    }

    @Redirect(method = "updateFallFlying", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/item/ItemStack;elytraFlightTick(Lnet/minecraft/world/entity/LivingEntity;I)Z"))
    private boolean cubeMagic$tickActualElytraOnly(ItemStack stack, LivingEntity entity, int flightTicks) {
        // Actual elytra still ticks and wears; ordinary chest armor never gets this callback.
        if (stack.canElytraFly(entity)) {
            return stack.elytraFlightTick(entity, flightTicks) || FlightRules.hasElytraFlight(entity);
        }
        return FlightRules.hasElytraFlight(entity);
    }
}
