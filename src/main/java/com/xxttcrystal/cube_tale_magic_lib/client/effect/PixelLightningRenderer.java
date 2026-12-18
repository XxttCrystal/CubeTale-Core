package com.xxttcrystal.cube_tale_magic_lib.client.effect;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.effect.PixelLightning;
import java.util.List;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Client-only geometry submission for reusable, untextured pixel-block lightning. */
public final class PixelLightningRenderer {
    /** Initialize render state only when drawing in game, leaving vertex generation usable offline. */
    private static final class RenderTypes {
        private static final RenderType BLOCKS = RenderType.create(CubeTaleMagicLib.MOD_ID + "_pixel_lightning",
                DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 16384, false, true,
                RenderType.CompositeState.builder().setShaderState(RenderStateShard.POSITION_COLOR_SHADER)
                        .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                        .setCullState(RenderStateShard.CULL).setWriteMaskState(RenderStateShard.COLOR_WRITE)
                        .createCompositeState(false));
    }
    /** Outward-wound faces of the two endpoint rings returned by PixelLightning.corners. */
    private static final int[][] FACES = {{0, 3, 2, 1}, {4, 5, 6, 7}, {0, 1, 5, 4},
            {1, 2, 6, 5}, {2, 3, 7, 6}, {3, 0, 4, 7}};

    private PixelLightningRenderer() {}

    /** Alpha blending keeps the selected RGB and opacity, with terrain occlusion and no depth writes. */
    public static RenderType renderType() { return RenderTypes.BLOCKS; }

    /** World-space points and camera; the pose must not subtract the camera again. Visibility is 0..1. */
    public static void draw(VertexConsumer consumer, Matrix4f matrix, Vec3 camera, List<Vec3> points, PixelLightning style,
                            float visibility) {
        for (int layer = style.layers().size() - 1; layer >= 0; layer--) {
            int argb = style.layers().get(layer).argb(visibility);
            if ((argb >>> 24) == 0) continue;
            for (int i = 1; i < points.size(); i++) {
                // Translate in double precision before producing float vertices, preserving the one-pixel core
                // even far from the world origin (a float world coordinate cannot represent that width).
                List<Vec3> corners = style.corners(points.get(i - 1).subtract(camera), points.get(i).subtract(camera), layer);
                if (corners.isEmpty()) continue;
                for (int[] face : FACES)
                    for (int index : face) {
                        Vec3 point = corners.get(index);
                        consumer.addVertex(matrix, (float) point.x, (float) point.y, (float) point.z).setColor(argb);
                    }
            }
        }
    }
}
