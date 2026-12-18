package com.xxttcrystal.cube_tale_magic_lib.api.effect;

import java.util.List;
import net.minecraft.world.phys.Vec3;

/**
 * Hard-edged lightning made from square-section rectangular blocks. The core is one Minecraft model pixel wide
 * ({@value #PIXEL} blocks); each enclosing layer adds one pixel on every side, plus its own optional empty gap.
 * Colours and opacity are independent for every layer. This is presentation data, with no gameplay or networking.
 */
public record PixelLightning(List<Layer> layers) {
    public static final double PIXEL = 1.0 / 16;
    public static final int MAX_LAYERS = 8;

    public PixelLightning {
        layers = List.copyOf(layers);
        if (layers.isEmpty() || layers.size() > MAX_LAYERS)
            throw new IllegalArgumentException("Pixel lightning needs 1.." + MAX_LAYERS + " layers");
    }

    /** Layers are ordered from the core outwards; the core's gap is ignored. Gaps are measured in model pixels. */
    public record Layer(int rgb, float opacity, double gapPixels) {
        public Layer {
            rgb &= 0xFFFFFF;
            if (!(opacity >= 0 && opacity <= 1)) throw new IllegalArgumentException("Opacity must be within 0..1");
            if (!(gapPixels >= 0 && gapPixels <= 16)) throw new IllegalArgumentException("Layer gap must be within 0..16 pixels");
        }

        /** Fade is a shared visibility multiplier (0 invisible, 1 fully visible), separate from layer opacity. */
        public int argb(float visibility) {
            if (!Float.isFinite(visibility)) return rgb;
            return Math.round(opacity * Math.clamp(visibility, 0, 1) * 255) << 24 | rgb;
        }
    }

    /** Half the square cross-section's width, in blocks. */
    public double halfWidth(int layer) {
        layers.get(layer); // Reject invalid indices even for the core.
        double half = PIXEL / 2;
        for (int i = 1; i <= layer; i++) half += (1 + layers.get(i).gapPixels()) * PIXEL;
        return half;
    }

    /**
     * Eight corners of one block, in endpoint rings 0..3 and 4..7. Its length may be any positive finite value;
     * orientation is independent of the camera, including vertical blocks. Enclosing blocks also wrap the end caps.
     * Degenerate or non-finite endpoints produce no geometry. No tapering, texture, rounded edge or shader halo.
     */
    public List<Vec3> corners(Vec3 from, Vec3 to, int layer) {
        double half = halfWidth(layer);
        if (!finite(from) || !finite(to)) return List.of();
        Vec3 axis = to.subtract(from);
        double length = axis.length();
        if (!(length > 0) || !Double.isFinite(length)) return List.of();
        Vec3 direction = axis.scale(1 / length);
        Vec3 reference = Math.abs(direction.y) > 0.9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
        Vec3 side = reference.cross(direction).normalize().scale(half);
        Vec3 up = direction.cross(side).normalize().scale(half);
        double cap = half - PIXEL / 2;
        Vec3 a = from.subtract(direction.scale(cap)), b = to.add(direction.scale(cap));
        return List.of(a.subtract(side).subtract(up), a.add(side).subtract(up), a.add(side).add(up), a.subtract(side).add(up),
                b.subtract(side).subtract(up), b.add(side).subtract(up), b.add(side).add(up), b.subtract(side).add(up));
    }

    private static boolean finite(Vec3 point) {
        return Double.isFinite(point.x) && Double.isFinite(point.y) && Double.isFinite(point.z);
    }
}
