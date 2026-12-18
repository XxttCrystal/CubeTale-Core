package com.xxttcrystal.cube_tale_magic_lib.client;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.weapon.SpearItem;
import com.xxttcrystal.cube_tale_magic_lib.item.Spears;
import net.minecraft.client.Minecraft;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;

@EventBusSubscriber(modid=CubeTaleMagicLib.MOD_ID,value=Dist.CLIENT)
public final class SpearInput {
    @SubscribeEvent public static void attack(InputEvent.InteractionKeyMappingTriggered event) {
        var client=Minecraft.getInstance(); var player=client.player;
        if(!event.isAttack() || player==null || player.isSpectator() || !(player.getMainHandItem().getItem() instanceof SpearItem)) return;

        event.setCanceled(true); event.setSwingHand(false);
        requestJab(player);
    }
    public static boolean requestJab(net.minecraft.client.player.LocalPlayer player) {
        if(player.isSpectator() || player.isUsingItem() || !(player.getMainHandItem().getItem() instanceof SpearItem) || player.getAttackStrengthScale(0)<1) return false;
        PacketDistributor.sendToServer(Spears.Jab.INSTANCE);
        player.resetAttackStrengthTicker();
        player.swing(net.minecraft.world.InteractionHand.MAIN_HAND,false);
        return true;
    }
    private SpearInput() {}
}
