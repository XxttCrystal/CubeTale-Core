package com.xxttcrystal.cube_tale_magic_lib.client.effect;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.effect.Shockwave;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/**
 * Draws {@link Shockwave} rings in world space. {@link Shockwave.Style#PIXEL} rings are rasterised on the CPU each
 * frame onto a pixel grid centred on the wave (one quad per run of equal pixels in a row), so they keep the hard
 * pixel-art edge at any radius; sprite rings scale a texture frame so its ring sits on the current radius.
 */
@EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT)
public final class ShockwaveRenderer {
    /** Live waves kept at most; the oldest is dropped first. */
    public static final int MAX_WAVES = 128;
    /** Rings coarser than this many pixels in radius lower their density for that frame. */
    private static final int MAX_PIXEL_RADIUS = 384;
    /** Lift off the plane so ground rings do not z-fight with the block below. */
    private static final double LIFT = 0.03;
    private static final RenderType PIXEL_ALPHA = colour("alpha", RenderStateShard.TRANSLUCENT_TRANSPARENCY);
    private static final RenderType PIXEL_ADDITIVE = colour("additive", RenderStateShard.LIGHTNING_TRANSPARENCY);
    private static final Map<ResourceLocation, RenderType> SPRITE_ALPHA = new HashMap<>(), SPRITE_ADDITIVE = new HashMap<>();
    private static final ArrayDeque<Live> WAVES = new ArrayDeque<>();
    private static int added;

    private record Live(Vec3 centre, Vec3 axisA, Vec3 axisB, Vec3 normal, Shockwave wave, long start) {}

    private ShockwaveRenderer() {}

    private static RenderType colour(String name, RenderStateShard.TransparencyStateShard transparency) {
        return RenderType.create(CubeTaleMagicLib.MOD_ID + "_shockwave_" + name, DefaultVertexFormat.POSITION_COLOR,
                VertexFormat.Mode.QUADS, 16384, false, true, RenderType.CompositeState.builder()
                        .setShaderState(RenderStateShard.POSITION_COLOR_SHADER)
                        .setTransparencyState(transparency)
                        .setCullState(RenderStateShard.NO_CULL)
                        .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                        .createCompositeState(false));
    }

    private static RenderType sprite(ResourceLocation texture, Shockwave.Blend blend) {
        var cache = blend == Shockwave.Blend.ADDITIVE ? SPRITE_ADDITIVE : SPRITE_ALPHA;
        return cache.computeIfAbsent(texture, t -> RenderType.create(CubeTaleMagicLib.MOD_ID + "_shockwave_sprite",
                DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS, 256, false, true,
                RenderType.CompositeState.builder()
                        .setShaderState(new RenderStateShard.ShaderStateShard(GameRenderer::getPositionTexColorShader))
                        .setTextureState(new RenderStateShard.TextureStateShard(t, false, false))
                        .setTransparencyState(blend == Shockwave.Blend.ADDITIVE
                                ? RenderStateShard.LIGHTNING_TRANSPARENCY : RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                        .setCullState(RenderStateShard.NO_CULL)
                        .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                        .createCompositeState(false)));
    }

    /** Adds a wave starting now; {@code normal} must be normalised. Client thread only. */
    public static void add(Vec3 centre, Vec3 normal, Shockwave wave) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        // Horizontal rings use the block axes, so their pixel grid lines up with block textures.
        Vec3 reference = Math.abs(normal.y) > 0.999 ? new Vec3(0, 0, 1) : new Vec3(0, 1, 0);
        Vec3 a = reference.cross(normal).normalize();
        Vec3 b = normal.cross(a).normalize();
        if (Math.abs(normal.y) > 0.999) {
            a = new Vec3(1, 0, 0);
            b = new Vec3(0, 0, Math.signum(normal.y));
        }
        if (WAVES.size() >= MAX_WAVES) WAVES.removeFirst();
        WAVES.addLast(new Live(centre, a, b, normal, wave, level.getGameTime()));
        added++;
    }

    /** Waves added since the client started, for tests. */
    public static int addedCount() { return added; }

    /** Waves currently alive, for tests. */
    public static int activeCount() { return WAVES.size(); }

    public static void clear() { WAVES.clear(); }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            WAVES.clear();
            return;
        }
        long now = minecraft.level.getGameTime();
        WAVES.removeIf(live -> now < live.start() || now - live.start() >= live.wave().duration());
        if (WAVES.isEmpty()) return;
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        Vec3 camera = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(-camera.x, -camera.y, -camera.z);
        Matrix4f matrix = pose.last().pose();
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        for (Live live : WAVES) {
            float t = Mth.clamp((now - live.start() + partial) / live.wave().duration(), 0, 1);
            Shockwave wave = live.wave();
            int argb = wave.argb(t);
            if ((argb >>> 24) == 0) continue;
            Vec3 centre = live.centre().add(live.normal().scale(LIFT));
            if (wave.style() == Shockwave.Style.SPRITE) {
                ResourceLocation frame = wave.frame(t);
                spriteQuad(buffers.getBuffer(sprite(frame, wave.blend())), matrix, centre, live, wave.radius(t), argb);
            } else {
                VertexConsumer consumer = buffers.getBuffer(wave.blend() == Shockwave.Blend.ADDITIVE ? PIXEL_ADDITIVE : PIXEL_ALPHA);
                if (wave.pixelsPerBlock() == 0) smoothRing(consumer, matrix, centre, live, wave, t, argb);
                else pixelRing(consumer, matrix, centre, live, wave, t, argb);
            }
        }
        pose.popPose();
        buffers.endBatch(PIXEL_ALPHA);
        buffers.endBatch(PIXEL_ADDITIVE);
        SPRITE_ALPHA.values().forEach(buffers::endBatch);
        SPRITE_ADDITIVE.values().forEach(buffers::endBatch);
    }

    /** Pixel indices inside the band; {@code band(...)} picks one of three shades per pixel. */
    private static void pixelRing(VertexConsumer consumer, Matrix4f matrix, Vec3 centre, Live live, Shockwave wave,
                                  float t, int argb) {
        float radius = wave.radius(t);
        int density = wave.pixelsPerBlock();
        float outerLimit = radius + wave.width() / 2;
        if (outerLimit * density > MAX_PIXEL_RADIUS) density = Math.max(1, (int) (MAX_PIXEL_RADIUS / outerLimit));
        double size = 1.0 / density;
        // At least ~1.5 pixels thick so the rasterised circle stays connected on its diagonals.
        double half = Math.max(wave.width() / 2, size * 0.75);
        double inner = Math.max(0, radius - half), outer = radius + half;
        double inner2 = inner * inner, outer2 = outer * outer;
        int[] shades = shades(argb, wave.edgeShading());
        int rows = (int) Math.ceil(outer / size);
        for (int j = -rows; j < rows; j++) {
            double y = (j + 0.5) * size;
            double rest = outer2 - y * y;
            if (rest <= 0) continue;
            int maxI = (int) Math.ceil(Math.sqrt(rest) / size);
            if (inner2 > y * y) {
                // Two spans per row: columns left and right of the hollow middle (pixel i mirrors to -i-1).
                int right = Math.max(0, (int) Math.ceil(Math.sqrt(inner2 - y * y) / size - 0.5));
                span(consumer, matrix, centre, live, wave, shades, -maxI, -right, j, size, inner, outer);
                span(consumer, matrix, centre, live, wave, shades, right, maxI, j, size, inner, outer);
            } else {
                span(consumer, matrix, centre, live, wave, shades, -maxI, maxI, j, size, inner, outer);
            }
        }
    }

    /** Columns {@code [from, to)} of row {@code j}, merged into one quad per run of equal shade. */
    private static void span(VertexConsumer consumer, Matrix4f matrix, Vec3 centre, Live live, Shockwave wave,
                             int[] shades, int from, int to, int j, double size, double inner, double outer) {
        double y = (j + 0.5) * size, inner2 = inner * inner, outer2 = outer * outer;
        int runStart = from, runShade = -1;
        for (int i = from; i <= to; i++) {
            int shade = -1;
            if (i < to) {
                double x = (i + 0.5) * size, d2 = x * x + y * y;
                if (d2 >= inner2 && d2 < outer2)
                    shade = band((Math.sqrt(d2) - inner) / (outer - inner), wave.outward(), wave.edgeShading());
            }
            if (shade != runShade) {
                if (runShade >= 0) pixelRun(consumer, matrix, centre, live, runStart * size, i * size, j * size,
                        (j + 1) * size, shades[runShade]);
                runShade = shade;
                runStart = i;
            }
        }
    }

    /** 0 trailing, 1 middle, 2 leading edge; a single shade without edge shading. */
    private static int band(double across, boolean outward, boolean shading) {
        if (!shading) return 1;
        double lead = outward ? across : 1 - across;
        return lead >= 2 / 3.0 ? 2 : lead >= 1 / 3.0 ? 1 : 0;
    }

    private static int[] shades(int argb, boolean shading) {
        int alpha = argb >>> 24, rgb = argb & 0xFFFFFF;
        if (!shading) return new int[] {argb, argb, argb};
        int trailing = Math.round(alpha * 0.55f) << 24 | rgb;
        int lead = alpha << 24 | lighten(rgb, 0.35f);
        return new int[] {trailing, argb, lead};
    }

    private static int lighten(int rgb, float amount) {
        int r = rgb >> 16 & 0xFF, g = rgb >> 8 & 0xFF, b = rgb & 0xFF;
        r += Math.round((255 - r) * amount);
        g += Math.round((255 - g) * amount);
        b += Math.round((255 - b) * amount);
        return r << 16 | g << 8 | b;
    }

    private static void pixelRun(VertexConsumer consumer, Matrix4f matrix, Vec3 centre, Live live, double x0, double x1,
                                 double y0, double y1, int argb) {
        vertex(consumer, matrix, centre, live, x0, y0, argb);
        vertex(consumer, matrix, centre, live, x1, y0, argb);
        vertex(consumer, matrix, centre, live, x1, y1, argb);
        vertex(consumer, matrix, centre, live, x0, y1, argb);
    }

    /** Smooth ring: segmented band split into the same three shades, blended between them. */
    private static void smoothRing(VertexConsumer consumer, Matrix4f matrix, Vec3 centre, Live live, Shockwave wave,
                                   float t, int argb) {
        float radius = wave.radius(t);
        double half = wave.width() / 2;
        double inner = Math.max(0, radius - half), outer = radius + half;
        int[] shades = shades(argb, wave.edgeShading());
        int trailing = shades[0], lead = shades[2];
        int innerColour = wave.outward() ? trailing : lead, outerColour = wave.outward() ? lead : trailing;
        double middle = (inner + outer) / 2;
        int segments = Mth.clamp((int) (outer * 16), 24, 256);
        for (int s = 0; s < segments; s++) {
            double a0 = Math.PI * 2 * s / segments, a1 = Math.PI * 2 * (s + 1) / segments;
            double c0 = Math.cos(a0), s0 = Math.sin(a0), c1 = Math.cos(a1), s1 = Math.sin(a1);
            vertex(consumer, matrix, centre, live, c0 * inner, s0 * inner, innerColour);
            vertex(consumer, matrix, centre, live, c1 * inner, s1 * inner, innerColour);
            vertex(consumer, matrix, centre, live, c1 * middle, s1 * middle, argb);
            vertex(consumer, matrix, centre, live, c0 * middle, s0 * middle, argb);
            vertex(consumer, matrix, centre, live, c0 * middle, s0 * middle, argb);
            vertex(consumer, matrix, centre, live, c1 * middle, s1 * middle, argb);
            vertex(consumer, matrix, centre, live, c1 * outer, s1 * outer, outerColour);
            vertex(consumer, matrix, centre, live, c0 * outer, s0 * outer, outerColour);
        }
    }

    private static void spriteQuad(VertexConsumer consumer, Matrix4f matrix, Vec3 centre, Live live, float radius, int argb) {
        double half = radius / Shockwave.SPRITE_RING_FRACTION;
        float[][] corners = {{-1, -1, 0, 0}, {1, -1, 1, 0}, {1, 1, 1, 1}, {-1, 1, 0, 1}};
        for (float[] c : corners) {
            Vec3 p = point(centre, live, c[0] * half, c[1] * half);
            consumer.addVertex(matrix, (float) p.x, (float) p.y, (float) p.z).setUv(c[2], c[3]).setColor(argb);
        }
    }

    private static void vertex(VertexConsumer consumer, Matrix4f matrix, Vec3 centre, Live live, double x, double y, int argb) {
        Vec3 p = point(centre, live, x, y);
        consumer.addVertex(matrix, (float) p.x, (float) p.y, (float) p.z).setColor(argb);
    }

    private static Vec3 point(Vec3 centre, Live live, double x, double y) {
        return centre.add(live.axisA().scale(x)).add(live.axisB().scale(y));
    }

    /** Pixel count a {@link Shockwave.Style#PIXEL} ring draws at life fraction {@code t}; for tests and budgets. */
    public static int pixelCount(Shockwave wave, float t) {
        float radius = wave.radius(t);
        int density = Math.max(1, wave.pixelsPerBlock());
        double size = 1.0 / density;
        double half = Math.max(wave.width() / 2, size * 0.75);
        double inner = Math.max(0, radius - half), outer = radius + half;
        int rows = (int) Math.ceil(outer / size), count = 0;
        for (int j = -rows; j < rows; j++)
            for (int i = -rows; i < rows; i++) {
                double x = (i + 0.5) * size, y = (j + 0.5) * size, d2 = x * x + y * y;
                if (d2 >= inner * inner && d2 < outer * outer) count++;
            }
        return count;
    }

    /** Snapshot of the live waves' radii, for tests. */
    public static List<Float> radii(float partial) {
        var level = Minecraft.getInstance().level;
        if (level == null) return List.of();
        long now = level.getGameTime();
        return WAVES.stream().map(l -> l.wave().radius(Mth.clamp((now - l.start() + partial) / l.wave().duration(), 0, 1))).toList();
    }
}
