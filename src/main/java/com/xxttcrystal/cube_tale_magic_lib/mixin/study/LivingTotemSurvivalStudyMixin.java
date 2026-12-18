package com.xxttcrystal.cube_tale_magic_lib.mixin.study;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.TotemSurvivalStudy;
import java.util.Stack;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** The successful return is later than the cancellable totem event and the actual restoration of health. */
@Mixin(LivingEntity.class)
public abstract class LivingTotemSurvivalStudyMixin {
    @Shadow protected Stack<DamageContainer> damageContainers;

    @WrapMethod(method = "checkTotemDeathProtection")
    private boolean cubeMagic$recordSuccessfulTotem(DamageSource source, Operation<Boolean> original) {
        DamageContainer damage = damageContainers.isEmpty() ? null : damageContainers.peek();
        // At this point armor, resistance, Pre modifications and absorption have already settled.
        // Capture before totem callbacks/effects can cause a nested damage call or alter the active stack.
        boolean sameDamage = damage != null && damage.getSource() == source;
        float finalDamage = sameDamage ? damage.getNewDamage() : 0;
        boolean protectedByTotem = original.call(source);
        if (protectedByTotem && sameDamage)
            TotemSurvivalStudy.protectedByTotem((LivingEntity) (Object) this, source, finalDamage);
        return protectedByTotem;
    }
}
