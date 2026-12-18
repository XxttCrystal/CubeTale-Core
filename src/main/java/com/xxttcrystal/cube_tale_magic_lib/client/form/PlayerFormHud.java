package com.xxttcrystal.cube_tale_magic_lib.client.form;

import com.mojang.blaze3d.systems.RenderSystem;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.form.PlayerForms;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

@EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT)
public final class PlayerFormHud {
    private static final int WIDTH = 76;
    private static final int HEIGHT = 64;
    private static final int MARGIN = 6;
    private static final int ICON_X = 22;
    private static final int ICON_Y = 10;
    private static final int ICON_SIZE = 32;
    private static final int NAME_CENTER_X = 38;
    private static final int NAME_Y = 51;
    private static final int NAME_MAX_WIDTH = 64;
    private static final float INTRO_TICKS = 6.0f;

    private static final ResourceLocation FRAME_SPRITE =
            ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "form_hud/frame");
    private static final ResourceLocation GLOW_SPRITE =
            ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "form_hud/glow");
    private static final ResourceLocation DEFAULT_ICON_SPRITE =
            ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "form_hud/default_icon");

    private static ResourceLocation lastFormId;
    private static long formEnteredTick;

    private PlayerFormHud() {}

    @SubscribeEvent
    public static void register(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.HOTBAR,
                ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "player_form"), PlayerFormHud::render);
    }

    private static void render(GuiGraphics gui, DeltaTracker delta) {
        Minecraft minecraft = Minecraft.getInstance();
        var player = minecraft.player;
        if (player == null || minecraft.options.hideGui || player.isSpectator()
                || minecraft.getCameraEntity() != player || !player.isAlive()) {
            lastFormId = null;
            return;
        }
        var formId = PlayerForms.currentId(player).orElse(null);
        var form = PlayerForms.current(player).orElse(null);
        if (form == null || formId == null) {
            lastFormId = null;
            return;
        }

        long gameTime = player.level().getGameTime();
        if (!formId.equals(lastFormId)) {
            lastFormId = formId;
            formEnteredTick = gameTime;
        }
        float partial = delta.getGameTimeDeltaPartialTick(true);
        float age = Math.max(0.0f, (gameTime - formEnteredTick) + partial);
        float scale = introScale(age);

        var pose = gui.pose();
        pose.pushPose();
        int left = MARGIN;
        int top = MARGIN;
        if (scale != 1.0f) {
            float pivotX = left + WIDTH * 0.5f;
            float pivotY = top + HEIGHT * 0.5f;
            pose.translate(pivotX, pivotY, 0.0f);
            pose.scale(scale, scale, 1.0f);
            pose.translate(-pivotX, -pivotY, 0.0f);
        }

        RenderSystem.enableBlend();
        gui.blitSprite(FRAME_SPRITE, left, top, WIDTH, HEIGHT);

        ResourceLocation icon = form.icon();
        if (icon != null && minecraft.getResourceManager()
                .getResource(icon.withPrefix("textures/gui/sprites/").withSuffix(".png")).isPresent()) {
            gui.blitSprite(icon, left + ICON_X, top + ICON_Y, ICON_SIZE, ICON_SIZE);
        } else {
            gui.blitSprite(DEFAULT_ICON_SPRITE, left + ICON_X, top + ICON_Y, ICON_SIZE, ICON_SIZE);
        }

        float time = (gameTime % 2400L) + partial;
        float breathe = 0.22f + 0.16f * (0.5f + 0.5f * Mth.sin(time * 0.095f));
        float entryBurst = age < 14.0f ? (1.0f - age / 14.0f) * 0.65f : 0.0f;
        float glowAlpha = Mth.clamp(breathe + entryBurst, 0.0f, 0.95f);
        if (glowAlpha > 0.02f) {
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, glowAlpha);
            gui.blitSprite(GLOW_SPRITE, left, top, WIDTH, HEIGHT);
            RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        }

        renderNameplateText(gui, minecraft, form.name().getString(), left + NAME_CENTER_X, top + NAME_Y);
        pose.popPose();
    }

    private static float introScale(float age) {
        if (age >= INTRO_TICKS) return 1.0f;
        float t = age / INTRO_TICKS;
        if (t < 0.65f) {
            float p = t / 0.65f;
            return Mth.lerp(1.0f - (1.0f - p) * (1.0f - p), 0.90f, 1.035f);
        }
        float p = (t - 0.65f) / 0.35f;
        return Mth.lerp(p, 1.035f, 1.0f);
    }

    private static void renderNameplateText(GuiGraphics gui, Minecraft minecraft, String name, int centerX, int y) {
        int width = minecraft.font.width(name);
        if (width <= NAME_MAX_WIDTH) {
            gui.drawCenteredString(minecraft.font, Component.literal(name), centerX, y, 0xFFF5EEFF);
            return;
        }
        float textScale = Math.max(0.72f, (float) NAME_MAX_WIDTH / width);
        if (width * textScale > NAME_MAX_WIDTH) {
            int maxCharsWidth = (int) (NAME_MAX_WIDTH / textScale) - minecraft.font.width("…");
            name = minecraft.font.plainSubstrByWidth(name, Math.max(1, maxCharsWidth)) + "…";
        }
        var pose = gui.pose();
        pose.pushPose();
        pose.translate(centerX, y + (1.0f - textScale) * 4.0f, 0.0f);
        pose.scale(textScale, textScale, 1.0f);
        gui.drawCenteredString(minecraft.font, Component.literal(name), 0, 0, 0xFFF5EEFF);
        pose.popPose();
    }
}
