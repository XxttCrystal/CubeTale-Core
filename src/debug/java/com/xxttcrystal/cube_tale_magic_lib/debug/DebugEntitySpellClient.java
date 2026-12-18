package com.xxttcrystal.cube_tale_magic_lib.debug;

import net.minecraft.client.renderer.entity.NoopRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

@EventBusSubscriber(modid = DebugSpellsMod.ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class DebugEntitySpellClient {
    private DebugEntitySpellClient() {}
    @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(DebugEntitySpells.PROJECTILE.get(), NoopRenderer::new);
    }
}
