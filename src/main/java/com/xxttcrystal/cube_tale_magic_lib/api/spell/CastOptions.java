package com.xxttcrystal.cube_tale_magic_lib.api.spell;

import javax.annotation.Nullable;
import net.minecraft.world.phys.Vec3;

/** Optional server cast inputs. Level zero uses the caster's normal level. */
public record CastOptions(@Nullable SpellTarget target, int level, @Nullable Vec3 aimPoint,
                          @Nullable Float aimYaw, boolean fixedAim) {
    public static final CastOptions DEFAULT = new CastOptions(null, 0, null, null, false);

    public CastOptions {
        if (level < 0) throw new IllegalArgumentException("level must be non-negative");
        if (aimPoint != null && (!Double.isFinite(aimPoint.x) || !Double.isFinite(aimPoint.y) || !Double.isFinite(aimPoint.z)))
            throw new IllegalArgumentException("aim point must be finite");
        if (aimYaw != null && !Float.isFinite(aimYaw)) throw new IllegalArgumentException("aim yaw must be finite");
    }

    public CastOptions withTarget(@Nullable SpellTarget value) { return new CastOptions(value, level, aimPoint, aimYaw, fixedAim); }
    public CastOptions withLevel(int value) { return new CastOptions(target, value, aimPoint, aimYaw, fixedAim); }
    public CastOptions withFixedAim(boolean value) { return new CastOptions(target, level, aimPoint, aimYaw, value); }
    public CastOptions withAim(Vec3 point) { return new CastOptions(target, level, point, null, true); }
    public CastOptions withAim(Vec3 point, float yaw) { return new CastOptions(target, level, point, yaw, true); }

    /** Entity-target chains capture the target's current position afresh for each new segment. */
    public CastOptions nextSegment() {
        return target instanceof SpellTarget.EntityTarget ? new CastOptions(target, level, null, null, fixedAim) : this;
    }
}
