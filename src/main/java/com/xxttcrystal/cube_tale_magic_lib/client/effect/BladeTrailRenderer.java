package com.xxttcrystal.cube_tale_magic_lib.client.effect;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import java.io.IOException;
import java.util.List;
import java.util.Objects;
import javax.annotation.Nullable;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import org.joml.Matrix4f;

/**
 * Client-only swept blade surfaces: actual blade-root and blade-tip paths, never camera-facing billboards.
 * Callers retain their own bounded history and submit samples from newest to oldest in pose-local coordinates.
 */
public final class BladeTrailRenderer {
    @Nullable private static ShaderInstance shader;

    /** Render state stays lazy, so geometry submission can also be checked without a running client. */
    private static final class RenderTypes {
        static final RenderType BLADE = create("_blade_trail", RenderStateShard.LIGHTNING_TRANSPARENCY);
        static final RenderType FLAMING = create("_flaming_blade", RenderStateShard.TRANSLUCENT_TRANSPARENCY);

        private static RenderType create(String name, RenderStateShard.TransparencyStateShard blend) {
            return RenderType.create(CubeTaleMagicLib.MOD_ID + name,
                DefaultVertexFormat.POSITION_TEX_COLOR, VertexFormat.Mode.QUADS, 16384, false, false,
                RenderType.CompositeState.builder()
                        .setShaderState(new RenderStateShard.ShaderStateShard(() -> shader))
                        .setTransparencyState(blend)
                        .setCullState(RenderStateShard.NO_CULL)
                        .setWriteMaskState(RenderStateShard.COLOR_WRITE)
                        .createCompositeState(false));
        }
    }

    @EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    static final class ModEvents {
        @SubscribeEvent
        static void registerShader(RegisterShadersEvent event) throws IOException {
            event.registerShader(new ShaderInstance(event.getResourceProvider(),
                    ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "blade_trail"),
                    DefaultVertexFormat.POSITION_TEX_COLOR), loaded -> shader = loaded);
        }
    }

    /** A blade at a past instant; age is 0 at the current blade and 1 at the expired tail. */
    public record Section(Vec3 root, Vec3 tip, float age) {
        public Section {
            Objects.requireNonNull(root);
            Objects.requireNonNull(tip);
            if (!finite(root) || !finite(tip) || !Float.isFinite(age) || age < 0 || age > 1)
                throw new IllegalArgumentException("Finite endpoints and age 0..1 required");
        }
    }

    /** Terrain depth testing remains active; additive, double-sided colour never writes into the depth buffer. */
    public static RenderType renderType() { return RenderTypes.BLADE; }
    public static RenderType flamingRenderType() { return RenderTypes.FLAMING; }
    public static boolean ready() { return shader != null; }

    /**
     * Draw a continuous swept blade, coloured from rootArgb to tipArgb. Older sections narrow towards their true tip
     * on a smootherstep curve and fade in the shader. The tail ends in a point; the tip rim has a thin white core,
     * a wider coloured halo and a translucent inner face. The matrix already includes any camera translation.
     */
    public static void draw(VertexConsumer consumer, Matrix4f matrix, List<Section> sections,
                            int rootArgb, int tipArgb, float visibility) {
        drawProfile(consumer, matrix, sections, rootArgb, tipArgb, visibility, 0);
    }

    public static void drawFlaming(VertexConsumer consumer, Matrix4f matrix, List<Section> sections,
                                   int rootArgb, int tipArgb, float visibility) {
        drawProfile(consumer, matrix, sections, rootArgb, tipArgb, visibility, 2);
    }

    public static void drawFireWake(VertexConsumer consumer, Matrix4f matrix, List<Section> sections,
                                    int tongues, double height, int fireArgb, float visibility) {
        if (sections.size() < 2 || tongues <= 0 || height <= 0 || visibility <= 0) return;
        Vec3 previousBase = Vec3.ZERO;
        Vec3 previousTop = Vec3.ZERO;
        int previousColour = 0;
        float previousPhase = 0;
        for (int index = 0; index < sections.size(); index++) {
            Section section = sections.get(index);
            float along = index / (float) (sections.size() - 1);
            double endFade = Math.sin(Math.PI * along);
            double taper = taper(section.age());
            double rise = height * Math.sqrt(Math.max(0, endFade)) * (0.38 + 0.62 * taper);
            Vec3 tangent = sections.get(Math.min(index + 1, sections.size() - 1)).tip()
                    .subtract(sections.get(Math.max(index - 1, 0)).tip()).normalize();
            Vec3 base = section.tip().lerp(section.root(), 0.48 * taper);
            Vec3 top = base.add(tangent.scale(0.72 * rise)).add(0, rise * 0.85, 0);
            int colour = opacity(fireArgb, visibility * (float) (Math.min(1, endFade * 5) * (0.45 + 0.55 * taper)));
            float phase = along * tongues;
            if (index > 0) {
                vertex(consumer, matrix, previousBase, previousColour, 4, previousPhase);
                vertex(consumer, matrix, base, colour, 4, phase);
                vertex(consumer, matrix, top, colour, 5, phase);
                vertex(consumer, matrix, previousTop, previousColour, 5, previousPhase);
            }
            previousBase = base;
            previousTop = top;
            previousColour = colour;
            previousPhase = phase;
        }
    }

    private static void drawProfile(VertexConsumer consumer, Matrix4f matrix, List<Section> sections,
                                    int rootArgb, int tipArgb, float visibility, float profileOffset) {
        if (!Float.isFinite(visibility) || visibility <= 0 || sections.size() < 2) return;
        int rootColor = opacity(rootArgb, visibility), tipColor = opacity(tipArgb, visibility);
        for (int i = 1; i < sections.size(); i++) {
            Section a = sections.get(i - 1), b = sections.get(i);
            if (b.age() < a.age()) throw new IllegalArgumentException("Sections must be newest first");
            Vec3 ar = a.tip().lerp(a.root(), taper(a.age()));
            Vec3 br = b.tip().lerp(b.root(), taper(b.age()));
            vertex(consumer, matrix, ar, rootColor, profileOffset, a.age());
            vertex(consumer, matrix, a.tip(), tipColor, profileOffset + 1, a.age());
            vertex(consumer, matrix, b.tip(), tipColor, profileOffset + 1, b.age());
            vertex(consumer, matrix, br, rootColor, profileOffset, b.age());
        }
    }

    public static double taper(double age) {
        double t = Math.clamp(age, 0, 1);
        return 1 - t * t * t * (t * (t * 6 - 15) + 10);
    }

    private static boolean finite(Vec3 point) {
        return Double.isFinite(point.x) && Double.isFinite(point.y) && Double.isFinite(point.z);
    }

    private static int opacity(int argb, float visibility) {
        return Math.round((argb >>> 24) * Math.min(1, visibility)) << 24 | argb & 0xFFFFFF;
    }

    private static void vertex(VertexConsumer consumer, Matrix4f matrix, Vec3 point, int argb, float u, float v) {
        consumer.addVertex(matrix, (float) point.x, (float) point.y, (float) point.z).setColor(argb).setUv(u, v);
    }

    private BladeTrailRenderer() {}
}
