package com.xxttcrystal.cube_tale_magic_lib.mixin.client;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Runs vanilla's right-click (use) logic, so the cast key can interact exactly like right click does. */
@Mixin(Minecraft.class)
public interface MinecraftUseAccessor {
    @Invoker("startUseItem")
    void cube_tale_magic_lib$startUseItem();
}
