package com.xxttcrystal.cube_tale_magic_lib.mixin.combat;

import net.minecraft.world.damagesource.CombatRules;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArgs;
import org.spongepowered.asm.mixin.injection.invoke.arg.Args;

@Mixin(CombatRules.class)
public abstract class ArmorProtectionLimitMixin {
    @ModifyArgs(method = "getDamageAfterAbsorb", at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/util/Mth;clamp(FFF)F"))
    private static void cubeMagic$validArmorProtectionBounds(Args args) {
        float floor = args.get(1);
        // Negative armor penetration can add more armor than the registered vanilla attribute permits.
        // Keep the original upper cap, without evaluating any enchantment twice.
        args.set(1, Math.min(floor, CombatRules.MAX_ARMOR));
    }
}
