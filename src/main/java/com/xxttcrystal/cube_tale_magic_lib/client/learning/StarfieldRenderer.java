package com.xxttcrystal.cube_tale_magic_lib.client.learning;

import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.util.Mth;

/**
 * Observatory sky and node links. The sky is vanilla's end portal effect (user 2026-10-23): the same
 * {@link RenderType#endPortal()} the end portal block uses, a screen-space parallax of end_sky and end_portal layers,
 * drawn as one quad over the viewport.
 */
final class StarfieldRenderer {
    private StarfieldRenderer() {}

    static void draw(GuiGraphics g, int x0, int y0, int x1, int y1, float panX, float panY) {
        g.fill(x0, y0, x1, y1, 0xFF05030C);
        var pose = g.pose().last().pose();
        VertexConsumer buffer = g.bufferSource().getBuffer(RenderType.endPortal());
        buffer.addVertex(pose, x0, y0, 0);
        buffer.addVertex(pose, x0, y1, 0);
        buffer.addVertex(pose, x1, y1, 0);
        buffer.addVertex(pose, x1, y0, 0);
        g.flush();
    }

    /** A pixel line between node centres: 1 px dots every pixel along the longer axis, like the design mockup. */
    static void link(GuiGraphics g, int ax, int ay, int bx, int by, int argb) {
        int steps = Math.max(Math.abs(bx - ax), Math.abs(by - ay));
        for (int i = 0; i <= steps; i++) {
            float t = steps == 0 ? 0 : i / (float) steps;
            int x = Math.round(Mth.lerp(t, ax, bx)), y = Math.round(Mth.lerp(t, ay, by));
            g.fill(x, y, x + 1, y + 1, argb);
        }
    }
}
