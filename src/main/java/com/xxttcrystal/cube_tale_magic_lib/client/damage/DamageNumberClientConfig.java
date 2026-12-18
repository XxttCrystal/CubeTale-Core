package com.xxttcrystal.cube_tale_magic_lib.client.damage;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Client-owned presentation budget. This class itself contains no Minecraft client class references. */
public final class DamageNumberClientConfig {
    public static final int DEFAULT_MAXIMUM_ACTIVE = 256;
    public static final ModConfigSpec SPEC;
    private static final ModConfigSpec.IntValue MAXIMUM_ACTIVE;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        MAXIMUM_ACTIVE = builder.comment(
                "Maximum living damage-number particles. Zero disables damage numbers.",
                "Oldest particles are removed when this cap is reached; reduced/minimal particle settings are honored.")
                .defineInRange("maximumActiveDamageNumbers", DEFAULT_MAXIMUM_ACTIVE, 0, 2048);
        SPEC = builder.build();
    }

    private DamageNumberClientConfig() {}

    public static int maximumActive() {
        return SPEC.isLoaded() ? MAXIMUM_ACTIVE.getAsInt() : DEFAULT_MAXIMUM_ACTIVE;
    }
}
