package com.xxttcrystal.cube_tale_magic_lib.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.xxttcrystal.cube_tale_magic_lib.api.weapon.SpearItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandRenderer.class)
abstract class SpearEquipMixin {
    @Shadow @Final private Minecraft minecraft;
    @Unique private LocalPlayer cubeMagic$owner;
    @Unique private Item cubeMagic$previous;
    @Unique private int cubeMagic$swapTick;

    @Inject(method="tick",at=@At("HEAD"))
    private void cubeMagic$watchSwap(CallbackInfo callback) {
        LocalPlayer player=minecraft.player;
        if(player!=null && (player!=cubeMagic$owner || player.getMainHandItem().getItem()!=cubeMagic$previous)) {
            cubeMagic$owner=player; cubeMagic$previous=player.getMainHandItem().getItem(); cubeMagic$swapTick=player.tickCount;
        }
    }
    @ModifyExpressionValue(method="tick",at=@At(value="INVOKE",target="Lnet/minecraft/client/player/LocalPlayer;getAttackStrengthScale(F)F"))
    private float cubeMagic$separateSpearEquipFromJab(float ordinaryScale) {
        return cubeMagic$previous instanceof SpearItem ? Mth.clamp((cubeMagic$owner.tickCount-cubeMagic$swapTick+1)/cubeMagic$owner.getCurrentItemAttackStrengthDelay(),0,1) : ordinaryScale;
    }
}
