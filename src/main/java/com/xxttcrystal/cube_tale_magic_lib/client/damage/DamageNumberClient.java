package com.xxttcrystal.cube_tale_magic_lib.client.damage;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.combat.display.DamageNumberDisplay;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Client-only bootstrap; the common networking class never references these renderer classes. */
@EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class DamageNumberClient {
    private DamageNumberClient() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            DamageNumberDisplay.setClientReceiver(DamageNumberParticles::receive);
            NeoForge.EVENT_BUS.addListener(DamageNumberParticles::tick);
            NeoForge.EVENT_BUS.addListener(DamageNumberParticles::render);
            NeoForge.EVENT_BUS.addListener(DamageNumberParticles::logout);
        });
    }
}
