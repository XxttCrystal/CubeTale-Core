package com.xxttcrystal.cube_tale_magic_lib.client.effect;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.effect.ScreenFlash;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * One frozen world frame and one flash at a time. New triggers replace the old effect rather than allocating a
 * queue of full-size textures. The world is copied on the GPU before HUD rendering, never from our own overlay.
 */
@EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT)
public final class ScreenFlashRenderer {
    private static ScreenFlash flash;
    private static ClientLevel level;
    private static long start;
    private static TextureTarget frozen;
    private static boolean pendingCapture;
    private static int added, captures, rendered;

    private ScreenFlashRenderer() {}

    /** Client thread only. Repeated triggers share a single texture and capture the next clean world frame. */
    public static void add(ScreenFlash effect) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) return;
        if (level != minecraft.level) clear();
        level = minecraft.level;
        flash = effect;
        start = level.getGameTime();
        pendingCapture = effect.afterimageTicks() > 0 && effect.afterimageIntensity() > 0;
        added++;
    }

    public static int addedCount() { return added; }
    public static int captureCount() { return captures; }
    public static int renderedCount() { return rendered; }
    public static int activeCount() { return flash == null ? 0 : 1; }
    public static boolean hasSnapshot() { return frozen != null && !pendingCapture; }

    /** Immutable observation for focused visual checks; never exposes the framebuffer. */
    public record State(boolean active, boolean pendingCapture, boolean captured, int width, int height,
                        float ageTicks, float flashOpacity, float afterimageOpacity) {}

    public static State state(float partial) {
        float age = level == null ? 0 : level.getGameTime() - start + partial;
        return new State(flash != null, pendingCapture, hasSnapshot(), frozen == null ? 0 : frozen.width,
                frozen == null ? 0 : frozen.height, age, flash == null ? 0 : flash.flashOpacity(age),
                flash == null ? 0 : flash.afterimageOpacity(age));
    }

    /** Releases the only retained GPU texture. Must run on the client render thread. */
    public static void clear() {
        flash = null;
        level = null;
        pendingCapture = false;
        if (frozen != null) {
            frozen.destroyBuffers();
            frozen = null;
            Minecraft.getInstance().getMainRenderTarget().bindWrite(true);
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { clear(); }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) { checkLifetime(0); }

    private static boolean checkLifetime(float partial) {
        Minecraft minecraft = Minecraft.getInstance();
        if (flash == null) return false;
        RenderTarget main = minecraft.getMainRenderTarget();
        if (minecraft.level != level || level == null || level.getGameTime() < start
                || level.getGameTime() - start + partial >= flash.durationTicks()
                || frozen != null && (frozen.width != main.width || frozen.height != main.height)) {
            clear();
            return false;
        }
        return true;
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void beforeGui(RenderGuiEvent.Pre event) {
        if (!checkLifetime(event.getPartialTick().getGameTimeDeltaPartialTick(false)) || !pendingCapture) return;
        Minecraft minecraft = Minecraft.getInstance();
        RenderTarget main = minecraft.getMainRenderTarget();
        if (main.width <= 0 || main.height <= 0) return;
        event.getGuiGraphics().flush();
        if (frozen == null) frozen = new TextureTarget(main.width, main.height, false, Minecraft.ON_OSX);
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, frozen.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, main.width, main.height, 0, 0, frozen.width, frozen.height,
                GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        main.bindWrite(true);
        pendingCapture = false;
        captures++;
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void afterGui(RenderGuiEvent.Post event) {
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        if (!checkLifetime(partial)) return;
        float age = level.getGameTime() - start + partial;
        GuiGraphics graphics = event.getGuiGraphics();
        int width = graphics.guiWidth(), height = graphics.guiHeight();
        float ghostAlpha = flash.afterimageOpacity(age);
        if (frozen != null && !pendingCapture && ghostAlpha > 0) {
            graphics.flush();
            drawFrozen(graphics, width, height, ghostAlpha);
        }
        int alpha = Math.round(flash.flashOpacity(age) * 255);
        if (alpha > 0) graphics.fill(net.minecraft.client.renderer.RenderType.guiOverlay(),
                0, 0, width, height, 1000, alpha << 24 | flash.rgb());
        graphics.flush();
        rendered++;
    }

    private static void drawFrozen(GuiGraphics graphics, int width, int height, float alpha) {
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.setShaderTexture(0, frozen.getColorTextureId());
        var matrix = graphics.pose().last().pose();
        var builder = RenderSystem.renderThreadTesselator().begin(VertexFormat.Mode.QUADS,
                DefaultVertexFormat.POSITION_TEX_COLOR);
        int argb = Math.round(alpha * 255) << 24 | 0xFFFFFF;
        // Framebuffer textures use a bottom-left origin; GUI coordinates use a top-left origin.
        builder.addVertex(matrix, 0, 0, 900).setUv(0, 1).setColor(argb);
        builder.addVertex(matrix, 0, height, 900).setUv(0, 0).setColor(argb);
        builder.addVertex(matrix, width, height, 900).setUv(1, 0).setColor(argb);
        builder.addVertex(matrix, width, 0, 900).setUv(1, 1).setColor(argb);
        BufferUploader.drawWithShader(builder.buildOrThrow());
        RenderSystem.setShaderTexture(0, 0);
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }
}
