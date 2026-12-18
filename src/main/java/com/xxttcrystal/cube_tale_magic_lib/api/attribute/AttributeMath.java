package com.xxttcrystal.cube_tale_magic_lib.api.attribute;

/** Finite nonnegative math at the float boundary used by Minecraft damage/healing. */
public final class AttributeMath {
    private AttributeMath() {}
    public static float amount(double value) {
        if (Double.isNaN(value) || value <= 0) return 0;
        return (float)Math.min(value, Float.MAX_VALUE);
    }
    public static float multiply(double value, double factor) {
        if (!(value > 0) || !(factor > 0)) return 0;
        return amount(value * factor);
    }

    /** Armor remaining after proportional penetration, then flat penetration. */
    public static float effectiveArmor(double original, double ratio, double points) {
        return amount(original * (1 - ratio) - points);
    }
}
