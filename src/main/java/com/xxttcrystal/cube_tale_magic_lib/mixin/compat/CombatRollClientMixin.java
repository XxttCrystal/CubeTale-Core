package com.xxttcrystal.cube_tale_magic_lib.mixin.compat;

import com.xxttcrystal.cube_tale_magic_lib.api.effect.ActionRestrictions;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Dynamic;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Mixin(value = Minecraft.class, priority = 900)
abstract class CombatRollClientMixin {
    @Shadow public LocalPlayer player;

    @Dynamic("Combat Roll adds tryRolling to Minecraft")
    @ModifyConstant(method = "tryRolling", constant = @Constant(doubleValue = 0.475), remap = false, require = 0)
    private double cubeMagic$scaleRollImpulse(double base) {
        // Scales the final impulse, including the server's configured bonus and all distance modifiers.
        return base * ActionRestrictions.rollMultiplier(player);
    }
}
