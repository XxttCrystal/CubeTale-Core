package com.xxttcrystal.cube_tale_magic_lib.client.spell;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import java.io.IOException;
import javax.annotation.Nullable;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.joml.Matrix4f;

/**
 * Blue-purple GUI effects drawn with the {@code spell_gui} GLSL program: energy flowing through the spell bar, soft
 * rounded-rectangle glows (selection, cooldown-ready flash) and the spell wheel's band fill. Each helper does nothing
 * (or the caller falls back) before resources load.
 */
@EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT)
public final class SpellGuiRenderer {
    private static final float FLOW = 0, SOFT_RECT = 1, WHEEL = 2, STARFIELD = 3;
    @Nullable
    private static ShaderInstance shader;

    private SpellGuiRenderer() {}

    @SubscribeEvent
    public static void registerShader(RegisterShadersEvent event) throws IOException {
        event.registerShader(new ShaderInstance(event.getResourceProvider(),
                ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "spell_gui"),
                DefaultVertexFormat.POSITION_TEX_COLOR), loaded -> shader = loaded);
    }

    static boolean castIcon(GuiGraphics graphics, ResourceLocation icon, int x, int y, int size, boolean cooling, float flash) {
        var buffer = begin(cooling ? 5 : 4, flash, VertexFormat.Mode.QUADS);
        if (buffer == null) return false;
        RenderSystem.setShaderTexture(0, icon);
        RenderSystem.defaultBlendFunc();
        var pose = graphics.pose().last().pose();
        buffer.addVertex(pose, x, y, 0).setUv(0, 0).setColor(-1);
        buffer.addVertex(pose, x, y + size, 0).setUv(0, 1).setColor(-1);
        buffer.addVertex(pose, x + size, y + size, 0).setUv(1, 1).setColor(-1);
        buffer.addVertex(pose, x + size, y, 0).setUv(1, 0).setColor(-1);
        BufferUploader.drawWithShader(buffer.buildOrThrow());
        return true;
    }

    public static boolean ready() { return shader != null; }

    /** Seconds on the wall clock, so effects keep moving while the game is paused behind a screen. */
    public static float time() { return (Util.getMillis() % 3_600_000L) / 1000f; }

    @Nullable
    private static BufferBuilder begin(float mode, float param, VertexFormat.Mode primitive) {
        ShaderInstance program = shader;
        if (program == null) return null;
        program.safeGetUniform("GuiTime").set(time());
        program.safeGetUniform("GuiMode").set(mode);
        program.safeGetUniform("GuiParam").set(param);
        RenderSystem.setShader(() -> program);
        RenderSystem.enableBlend();
        return Tesselator.getInstance().begin(primitive, DefaultVertexFormat.POSITION_TEX_COLOR);
    }

    /** Additive blending: glows brighten what is under them instead of covering it. */
    private static void drawAdditive(BufferBuilder buffer) {
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        BufferUploader.drawWithShader(buffer.buildOrThrow());
        RenderSystem.defaultBlendFunc();
    }

    /**
     * Energy flowing through the spell bar. {@code rects} are {x0, y0, x1, y1} in GUI pixels relative to
     * ({@code originX}, {@code originY}); the shader quantises to those pixels so the flow keeps the pixel-art grid.
     */
    public static void flow(GuiGraphics graphics, int originX, int originY, int barWidth, int[][] rects, float alpha) {
        BufferBuilder buffer = begin(FLOW, barWidth, VertexFormat.Mode.QUADS);
        if (buffer == null) return;
        Matrix4f pose = graphics.pose().last().pose();
        int argb = ((int) (alpha * 255) & 0xFF) << 24 | 0xFFFFFF;
        for (int[] r : rects) {
            buffer.addVertex(pose, originX + r[0], originY + r[1], 0).setUv(r[0], r[1]).setColor(argb);
            buffer.addVertex(pose, originX + r[0], originY + r[3], 0).setUv(r[0], r[3]).setColor(argb);
            buffer.addVertex(pose, originX + r[2], originY + r[3], 0).setUv(r[2], r[3]).setColor(argb);
            buffer.addVertex(pose, originX + r[2], originY + r[1], 0).setUv(r[2], r[1]).setColor(argb);
        }
        drawAdditive(buffer);
    }

    /**
     * Soft glow hugging a rounded rectangle centred at ({@code cx}, {@code cy}): strongest on the edge, fading
     * {@code spread} px outwards and a little inwards, breathing and drifting between violet and blue.
     */
    public static void softRect(GuiGraphics graphics, float cx, float cy, float halfW, float halfH, float radius,
                                float spread, int argb) {
        softRect(graphics, cx, cy, halfW, halfH, radius, spread, argb, false);
    }

    /** {@code pureColour}: keep {@code argb} as is instead of drifting it towards the violet / blue palette. */
    public static void softRect(GuiGraphics graphics, float cx, float cy, float halfW, float halfH, float radius,
                                float spread, int argb, boolean pureColour) {
        ShaderInstance program = shader;
        if (program == null) return;
        program.safeGetUniform("GuiRect").set(halfW, halfH, radius, spread);
        BufferBuilder buffer = begin(SOFT_RECT, pureColour ? 1 : 0, VertexFormat.Mode.QUADS);
        if (buffer == null) return;
        Matrix4f pose = graphics.pose().last().pose();
        float ex = halfW + spread * 3, ey = halfH + spread * 3;
        buffer.addVertex(pose, cx - ex, cy - ey, 0).setUv(-ex, -ey).setColor(argb);
        buffer.addVertex(pose, cx - ex, cy + ey, 0).setUv(-ex, ey).setColor(argb);
        buffer.addVertex(pose, cx + ex, cy + ey, 0).setUv(ex, ey).setColor(argb);
        buffer.addVertex(pose, cx + ex, cy - ey, 0).setUv(ex, -ey).setColor(argb);
        drawAdditive(buffer);
    }

    /**
     * Observatory sky over the GUI rectangle (x0, y0)-(x1, y1); {@code panX/panY} move the stars with parallax.
     * Returns false before the program loads.
     */
    public static boolean starfield(GuiGraphics graphics, int x0, int y0, int x1, int y1, float panX, float panY) {
        ShaderInstance program = shader;
        if (program == null) return false;
        program.safeGetUniform("GuiRect").set(panX, panY, 0, 0);
        BufferBuilder buffer = begin(STARFIELD, 0, VertexFormat.Mode.QUADS);
        Matrix4f pose = graphics.pose().last().pose();
        int argb = 0xFFFFFFFF;
        buffer.addVertex(pose, x0, y0, 0).setUv(x0 - panX, y0 - panY).setColor(argb);
        buffer.addVertex(pose, x0, y1, 0).setUv(x0 - panX, y1 - panY).setColor(argb);
        buffer.addVertex(pose, x1, y1, 0).setUv(x1 - panX, y1 - panY).setColor(argb);
        buffer.addVertex(pose, x1, y0, 0).setUv(x1 - panX, y0 - panY).setColor(argb);
        BufferUploader.drawWithShader(buffer.buildOrThrow());
        return true;
    }

    /**
     * Annular band from radius r0 to r1 between angles a0..a1 (radians, screen space), filled with the wheel effect.
     * {@code hover} 0..1 brightens and speeds up the flow. Returns false before the program loads.
     */
    public static boolean wheelBand(Matrix4f pose, float cx, float cy, float r0, float r1, double a0, double a1,
                                    int argb, float hover) {
        BufferBuilder buffer = begin(WHEEL, hover, VertexFormat.Mode.TRIANGLE_STRIP);
        if (buffer == null) return false;
        int steps = Math.max(8, (int) Math.ceil((a1 - a0) * 24));
        for (int s = 0; s <= steps; s++) {
            float t = s / (float) steps;
            double a = a0 + (a1 - a0) * t;
            float cos = (float) Math.cos(a), sin = (float) Math.sin(a);
            buffer.addVertex(pose, cx + cos * r1, cy + sin * r1, 0).setUv(1, t).setColor(argb);
            buffer.addVertex(pose, cx + cos * r0, cy + sin * r0, 0).setUv(0, t).setColor(argb);
        }
        BufferUploader.drawWithShader(buffer.buildOrThrow());
        return true;
    }
}
