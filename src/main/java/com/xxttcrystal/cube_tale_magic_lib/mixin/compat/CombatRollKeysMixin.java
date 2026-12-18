package com.xxttcrystal.cube_tale_magic_lib.mixin.compat;

import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

@Pseudo
@Mixin(targets = "net.combat_roll.client.Keybindings", remap = false)
abstract class CombatRollKeysMixin {
    @ModifyConstant(method = "<clinit>", constant = @Constant(intValue = GLFW.GLFW_KEY_R))
    private static int cubeMagic$defaultRollKey(int original) { return GLFW.GLFW_KEY_LEFT_ALT; }
}
