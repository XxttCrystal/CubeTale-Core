package com.xxttcrystal.cube_tale_magic_lib.client.effect;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellVolume;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Shared enchanting glyphs and a world-space, flat script border following an actual spell volume. */
public final class RuneScriptRenderer {
    private static final Style ALT = Style.EMPTY.withFont(ResourceLocation.withDefaultNamespace("alt"));
    private static final String LETTERS = "abcdefghijklmnopqrstuvwxyz";
    private static final Map<RenderType, RenderType> TRANSLUCENT_TEXT = new HashMap<>();

    private RuneScriptRenderer() {}

    /** Each glyph changes on its own 6..30 tick period. Shared with the mana bracelet. */
    public static Component glyph(int seed, int index, float ticks) {
        int hash = hash(seed, index, 0);
        int period = 6 + Math.floorMod(hash, 25);
        int epoch = (int) Math.floor((ticks + Math.floorMod(hash >> 8, period)) / period);
        char letter = LETTERS.charAt(Math.floorMod(hash(seed, index, epoch + 1), LETTERS.length()));
        return Component.literal(String.valueOf(letter)).withStyle(ALT);
    }

    private static int hash(int a, int b, int c) {
        int hash = a * 0x27D4EB2D ^ b * 0x165667B1 ^ c * 0x61C88647;
        hash ^= hash >>> 15;
        hash *= 0x2C1B3C6D;
        return hash ^ (hash >>> 13);
    }

    /** Draw in font-pixel coordinates; optional inner face preserves the bracelet's two-sided text. */
    public static void drawGlyph(PoseStack pose, MultiBufferSource buffers, Font font, Component glyph,
                                 int width, int argb, int halo, int innerArgb) {
        float x = -width / 2f;
        pose.pushPose();
        pose.translate(width / 2f, 0, -0.5f);
        pose.scale(1.35f, 1.35f, 1);
        pose.translate(-width / 2f, 0, 0);
        font.drawInBatch(glyph, x, -4, halo, false, pose.last().pose(), buffers,
                Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        pose.popPose();
        font.drawInBatch(glyph, x, -4, argb, false, pose.last().pose(), buffers,
                Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
        if (innerArgb != 0) {
            pose.pushPose();
            pose.mulPose(Axis.YP.rotationDegrees(180));
            font.drawInBatch(glyph, x, -4, innerArgb, false, pose.last().pose(), buffers,
                    Font.DisplayMode.NORMAL, 0, LightTexture.FULL_BRIGHT);
            pose.popPose();
        }
    }

    /**
     * Flat letters travel at constant world speed around the closed perimeter, including rectangular corners.
     * The caller translates to the volume's bottom centre. Glyph count is bounded for large reusable volumes.
     */
    public static void drawBoundary(PoseStack pose, MultiBufferSource buffers, Font font, SpellVolume volume,
                                    int seed, float ticks, double travel, float scale, int argb) {
        double perimeter = volume.perimeter();
        int count = Mth.clamp((int) Math.floor(perimeter / (scale * 8)), 4, 192);
        double spacing = perimeter / count;
        MultiBufferSource transparent = type -> buffers.getBuffer(TRANSLUCENT_TEXT.computeIfAbsent(type, TranslucentText::new));
        for (int index = 0; index < count; index++) {
            var boundary = volume.boundary(index * spacing + travel);
            var offset = boundary.offset();
            var tangent = boundary.tangent();
            Component glyph = glyph(seed, index, ticks);
            int width = font.width(glyph) + 1;
            pose.pushPose();
            pose.translate(offset.x, 0, offset.z);
            pose.mulPose(Axis.YP.rotation((float) Math.atan2(-tangent.z, tangent.x)));
            pose.mulPose(Axis.XP.rotationDegrees(-90));
            pose.scale(scale, scale, scale);
            int alpha = argb >>> 24;
            int halo = Math.max(4, Math.round(alpha * 0.28f)) << 24 | argb & 0xFFFFFF;
            drawGlyph(pose, transparent, font, glyph, width, argb, halo, 0);
            pose.popPose();
        }
    }

    /** Flush only the script's own font batches; it never changes the normal bracelet/font render types. */
    public static void endBoundaryBatch(MultiBufferSource.BufferSource buffers) {
        TRANSLUCENT_TEXT.values().forEach(buffers::endBatch);
    }

    /** Delegate the actual vanilla glyph texture/shader, overriding only depth writes and face culling. */
    private static final class TranslucentText extends RenderType {
        TranslucentText(RenderType original) {
            super("cube_tale_magic_lib_domain_script", original.format(), original.mode(), original.bufferSize(),
                    false, true, () -> {
                        original.setupRenderState();
                        RenderSystem.enableDepthTest();
                        RenderSystem.disableCull();
                        RenderSystem.depthMask(false);
                    }, () -> {
                        original.clearRenderState();
                        RenderSystem.depthMask(true);
                        RenderSystem.enableCull();
                    });
        }
    }
}
