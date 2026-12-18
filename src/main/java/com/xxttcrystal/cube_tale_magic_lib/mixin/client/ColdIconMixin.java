package com.xxttcrystal.cube_tale_magic_lib.mixin.client;

import com.xxttcrystal.cube_tale_magic_lib.effect.ColdEffects;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureManager;
import net.minecraft.client.resources.MobEffectTextureManager;
import net.minecraft.client.resources.TextureAtlasHolder;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffect;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MobEffectTextureManager.class)
abstract class ColdIconMixin extends TextureAtlasHolder {
    ColdIconMixin(TextureManager m, ResourceLocation a, ResourceLocation b) { super(m,a,b); }

    @Inject(method = "get", at = @At("HEAD"), cancellable = true)
    private void cubeMagic$packIce(Holder<MobEffect> effect, CallbackInfoReturnable<TextureAtlasSprite> cir) {
        if (!effect.is(ColdEffects.CHILL)) return;
        var sprite = getSprite(ResourceLocation.withDefaultNamespace("freezing"));
        if (!sprite.contents().name().equals(MissingTextureAtlasSprite.getLocation())) cir.setReturnValue(sprite);
    }
}
