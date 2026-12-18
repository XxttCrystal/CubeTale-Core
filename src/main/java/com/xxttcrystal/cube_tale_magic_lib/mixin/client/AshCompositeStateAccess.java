package com.xxttcrystal.cube_tale_magic_lib.mixin.client;

import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(RenderType.CompositeState.class)
public interface AshCompositeStateAccess {
    @Accessor("textureState") RenderStateShard.EmptyTextureStateShard cubeMagic$ashTextureState();
}
