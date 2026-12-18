package com.xxttcrystal.cube_tale_magic_lib.client.spell;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * Client presentation of casts: chant bar. Chain window: {@link SpellChainHud}; indicators:
 * {@link SpellIndicatorRenderer}.
 */
@EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT)
public final class SpellClientRenderer {

    private SpellClientRenderer() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        ClientSpellState.prune();
        var player = Minecraft.getInstance().player;
        if (player != null) ClientSpellState.tickCooldowns(SpellBarHud.equipped(player));
    }

    @SubscribeEvent
    public static void registerLayers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.HOTBAR, ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "spell_chant"),
                SpellClientRenderer::renderChantBar);
    }

    /** Top of the chant bar; the spell name sits 11 px above it. */
    static int chantBarY(int screenHeight) { return screenHeight - 72; }

    private static void renderChantBar(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.options.hideGui || minecraft.player == null || minecraft.level == null) return;
        long time = minecraft.level.getGameTime();
        float partial = delta.getGameTimeDeltaPartialTick(false);
        int width = 120, x = (graphics.guiWidth() - width) / 2, y = chantBarY(graphics.guiHeight());
        var marker = ClientSpellState.marker(minecraft.player).orElse(null);
        if (marker != null) {
            float ratio = (float) marker.ratioAt(time, partial);
            graphics.fill(x - 1, y - 1, x + width + 1, y + 5, 0xC0100820);
            int filled = Math.round(width * ratio);
            graphics.fillGradient(x, y, x + filled, y + 4, 0xFF6FA8FF, 0xFF8A4BE6);
            Component name = marker.spell().displayName();
            graphics.drawCenteredString(minecraft.font, name, graphics.guiWidth() / 2, y - 11, 0xFFC8B8FF);
        }
    }
}
