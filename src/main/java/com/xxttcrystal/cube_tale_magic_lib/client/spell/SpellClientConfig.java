package com.xxttcrystal.cube_tale_magic_lib.client.spell;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Local presentation preferences. Contains no Minecraft client class references. */
public final class SpellClientConfig {
    public static final ModConfigSpec SPEC;
    private static final ModConfigSpec.BooleanValue SHOW_DEFAULT_INDICATORS;

    static {
        ModConfigSpec.Builder builder = new ModConfigSpec.Builder();
        SHOW_DEFAULT_INDICATORS = builder.comment(
                "Show the selected spell's complete targeting indicators while it can be cast.",
                "The in-game toggle key also saves this preference. Only affects this client's display.")
                .define("showDefaultIndicators", false);
        SPEC = builder.build();
    }

    private SpellClientConfig() {}

    public static boolean showDefaultIndicators() {
        return SPEC.isLoaded() && SHOW_DEFAULT_INDICATORS.get();
    }

    public static void setShowDefaultIndicators(boolean enabled) {
        if (!SPEC.isLoaded()) return;
        SHOW_DEFAULT_INDICATORS.set(enabled);
        SPEC.save();
    }
}
