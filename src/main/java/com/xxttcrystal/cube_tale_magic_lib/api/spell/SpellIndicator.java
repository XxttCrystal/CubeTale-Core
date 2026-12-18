package com.xxttcrystal.cube_tale_magic_lib.api.spell;

import java.util.List;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * Client-rendered area indicator, MOBA style. Distances are in blocks; angles in degrees.
 *
 * @param shape outline type
 * @param anchor where the shape is centred
 * @param radius circle/ring/sphere radius, cone length, or line length
 * @param width line width, or cone full angle in degrees
 * @param argb fill colour; outline uses the same colour at full alpha
 */
public record SpellIndicator(Shape shape, Anchor anchor, float radius, float width, int argb,
                             @javax.annotation.Nullable SpellVolume volume) {
    /** Additional world-space marks in the local ready preview. These never select a target or affect a cast. */
    public record Placed(SpellIndicator indicator, Vec3 feet) {
        public Placed {
            java.util.Objects.requireNonNull(indicator);
            java.util.Objects.requireNonNull(feet);
        }
    }

    /** Optional read-only extension for multiple origins, predicted landings or terrain-clipped paths. */
    public interface Layout {
        List<Placed> previewAreas(LivingEntity caster, SpellTarget target, int formIndex);
    }

    public enum Shape {
        /** Filled disc, e.g. an area-of-effect. */
        CIRCLE,
        /** Thin ring, e.g. a landing point or the caster's maximum range. */
        RING,
        /** Sector facing the caster's look direction. */
        CONE,
        /** Rectangle from the anchor along the look direction (skill-shot). */
        LINE,
        /** Beam from the caster to the locked target. */
        TETHER,
        /** Straight three-dimensional movement corridor from the caster's feet to the destination. */
        PATH,
        /** Three-dimensional spherical boundary, centred exactly on the anchor. */
        SPHERE,
        /** Fixed volume whose anchor is its bottom centre. */
        VOLUME
    }

    public enum Anchor { CASTER, TARGET }

    /** Deep blue used for target locks and the default tether. */
    public static final int LOCK_BLUE = 0xF0254BC8;

    public SpellIndicator {
        java.util.Objects.requireNonNull(shape, "shape");
        java.util.Objects.requireNonNull(anchor, "anchor");
        if (!(Float.isFinite(radius) && Float.isFinite(width) && radius >= 0 && width >= 0))
            throw new IllegalArgumentException("invalid indicator size");
        if ((shape == Shape.VOLUME) != (volume != null))
            throw new IllegalArgumentException("Volume geometry is required only for VOLUME indicators");
    }

    public SpellIndicator(Shape shape, Anchor anchor, float radius, float width, int argb) {
        this(shape, anchor, radius, width, argb, null);
    }

    public SpellIndicator withColor(int argb) { return new SpellIndicator(shape, anchor, radius, width, argb, volume); }

    public static SpellIndicator volume(Anchor anchor, SpellVolume volume, int argb) {
        return new SpellIndicator(Shape.VOLUME, anchor, 0, 0, argb, java.util.Objects.requireNonNull(volume));
    }

    public static SpellIndicator circle(Anchor anchor, float radius, int argb) { return new SpellIndicator(Shape.CIRCLE, anchor, radius, 0, argb); }
    public static SpellIndicator ring(Anchor anchor, float radius, int argb) { return new SpellIndicator(Shape.RING, anchor, radius, 0, argb); }
    public static SpellIndicator sphere(Anchor anchor, float radius, int argb) { return new SpellIndicator(Shape.SPHERE, anchor, radius, 0, argb); }
    public static SpellIndicator cone(float length, float angleDegrees, int argb) { return new SpellIndicator(Shape.CONE, Anchor.CASTER, length, angleDegrees, argb); }
    public static SpellIndicator line(float length, float width, int argb) { return new SpellIndicator(Shape.LINE, Anchor.CASTER, length, width, argb); }
    public static SpellIndicator tether() { return tether(LOCK_BLUE); }
    public static SpellIndicator tether(int argb) { return new SpellIndicator(Shape.TETHER, Anchor.TARGET, 0, 0.035f, argb); }
    /** Actual body width, paired edge strokes and forward arrows; requires a destination target. */
    public static SpellIndicator path(int argb) { return new SpellIndicator(Shape.PATH, Anchor.CASTER, 0, 0, argb); }
    public static SpellIndicator path(float horizontalPadding, int argb) {
        return new SpellIndicator(Shape.PATH, Anchor.CASTER, 0, horizontalPadding, argb);
    }
}
