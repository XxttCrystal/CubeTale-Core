package com.xxttcrystal.cube_tale_magic_lib.debug.tools;


import com.xxttcrystal.cube_tale_magic_lib.mana.Mana;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;

/** Marks the development debug environment on screen so screenshots never pass for a release build. */
@EventBusSubscriber(modid = DebugToolsMod.ID, value = Dist.CLIENT)
public final class DebugHud {
    private DebugHud() {}

    @SubscribeEvent
    public static void layers(RegisterGuiLayersEvent event) {
        event.registerAboveAll(ResourceLocation.fromNamespaceAndPath(DebugToolsMod.ID, "dev_marker"), (graphics, delta) -> {
            Minecraft minecraft = Minecraft.getInstance();
            if (minecraft.options.hideGui || minecraft.getDebugOverlay().showDebugScreen()) return;
            String text = "CubeTale DEV";
            if (minecraft.player != null) text += String.format(java.util.Locale.ROOT, "  mana %.1f/%.0f",
                    Mana.get(minecraft.player), Mana.max(minecraft.player));
            graphics.drawString(minecraft.font, text, 3, 3, 0xA0FFB347, true);
        });
    }
}
