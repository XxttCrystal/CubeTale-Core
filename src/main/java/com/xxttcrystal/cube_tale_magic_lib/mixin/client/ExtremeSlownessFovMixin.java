package com.xxttcrystal.cube_tale_magic_lib.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.xxttcrystal.cube_tale_magic_lib.effect.ExtremeSlowness;
import com.xxttcrystal.cube_tale_magic_lib.spell.SpellPipeline;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(AbstractClientPlayer.class)
abstract class ExtremeSlownessFovMixin {
    @ModifyExpressionValue(method = "getFieldOfViewModifier", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/AbstractClientPlayer;getAttributeValue(Lnet/minecraft/core/Holder;)D"))
    private double cubeMagic$visualSpeed(double actual) {
        var player = (AbstractClientPlayer)(Object)this;
        var speed = player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null || speed.getModifier(SpellPipeline.CHANT_SLOW_ID) == null) {
            return ExtremeSlowness.visualSpeed(player, actual);
        }

        // Recalculate without visual-only exclusions before vanilla and NeoForge apply FOV effects.
        var visualSpeed = new AttributeInstance(speed.getAttribute(), ignored -> {});
        visualSpeed.replaceFrom(speed);
        visualSpeed.removeModifier(SpellPipeline.CHANT_SLOW_ID);
        visualSpeed.removeModifier(ExtremeSlowness.ID);
        return visualSpeed.getValue();
    }
}
