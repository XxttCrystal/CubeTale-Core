package com.xxttcrystal.cube_tale_magic_lib.mixin.utility;

import com.xxttcrystal.cube_tale_magic_lib.utility.FlightRules;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Player.class)
public abstract class PlayerUtilityMixin {
    @Redirect(method = "tryToStartFallFlying", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/item/ItemStack;canElytraFly(Lnet/minecraft/world/entity/LivingEntity;)Z"))
    private boolean cubeMagic$allowAttributeElytra(ItemStack stack, LivingEntity entity) {
        return stack.canElytraFly(entity) || FlightRules.hasElytraFlight(entity);
    }

    @Redirect(method = "getDigSpeed", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/entity/player/Player;onGround()Z"))
    private boolean cubeMagic$skipOnlyAirborneMiningPenalty(Player player) {
        return player.onGround() || FlightRules.hasCreativeFlight(player);
    }
}
