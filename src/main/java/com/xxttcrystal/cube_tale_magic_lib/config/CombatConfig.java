package com.xxttcrystal.cube_tale_magic_lib.config;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Server-owned simulation budget, synchronized by NeoForge with the world's server config. */
public final class CombatConfig {
    public static final double DEFAULT_MAX_PROJECTILE_SPEED = 128;
    public static final ModConfigSpec SPEC;
    private static final ModConfigSpec.DoubleValue MAX_PROJECTILE_SPEED;

    private static final ModConfigSpec.BooleanValue BANE_ENABLED, BANE_SLOW, BANE_BLEED, BANE_SHRED;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        MAX_PROJECTILE_SPEED = builder.comment(
                "Maximum projectile vector length in blocks per tick after the initial velocity multiplier.",
                "Bounds vanilla per-block collision traversal. Attribute values keep their full INT_MAX range.")
                .defineInRange("maximumProjectileSpeed", DEFAULT_MAX_PROJECTILE_SPEED, 1.0, 1024.0);
        builder.push("enchantments").push("baneOfArthropods");
        BANE_ENABLED = builder.comment("Enable additional effects on core weapon criticals; vanilla Bane is unchanged.").define("enabled", true);
        BANE_SLOW = builder.define("extremeSlowness", true);
        BANE_BLEED = builder.define("bleeding", true);
        BANE_SHRED = builder.define("dismemberment", true);
        builder.pop(2);
        SPEC = builder.build();
    }

    private CombatConfig() {}

    public static boolean baneEnabled() { return !SPEC.isLoaded() || BANE_ENABLED.get(); }
    public static boolean baneSlowness() { return !SPEC.isLoaded() || BANE_SLOW.get(); }
    public static boolean baneBleeding() { return !SPEC.isLoaded() || BANE_BLEED.get(); }
    public static boolean baneDismemberment() { return !SPEC.isLoaded() || BANE_SHRED.get(); }

    public static double maximumProjectileSpeed() {
        return SPEC.isLoaded() ? MAX_PROJECTILE_SPEED.getAsDouble() : DEFAULT_MAX_PROJECTILE_SPEED;
    }
}
