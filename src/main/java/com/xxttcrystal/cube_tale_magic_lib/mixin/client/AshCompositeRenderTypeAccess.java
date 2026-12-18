package com.xxttcrystal.cube_tale_magic_lib.mixin.client;

import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The exact source texture is required to retain holes in equipment and layered entity models. */
@Mixin(targets = "net.minecraft.client.renderer.RenderType$CompositeRenderType")
public interface AshCompositeRenderTypeAccess {
    @Accessor("state") RenderType.CompositeState cubeMagic$ashState();
}
