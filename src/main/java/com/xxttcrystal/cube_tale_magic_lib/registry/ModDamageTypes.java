package com.xxttcrystal.cube_tale_magic_lib.registry;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;

/** Keys for data-driven entries in Minecraft's damage type registry. */
public final class ModDamageTypes {
    public static final ResourceKey<DamageType> METAL = key("metal");
    public static final ResourceKey<DamageType> WOOD = key("wood");
    public static final ResourceKey<DamageType> WATER = key("water");
    public static final ResourceKey<DamageType> FIRE = key("fire");
    public static final ResourceKey<DamageType> EARTH = key("earth");
    public static final ResourceKey<DamageType> WIND = key("wind");
    public static final ResourceKey<DamageType> LIGHTNING = key("lightning");
    public static final ResourceKey<DamageType> LIGHT = key("light");
    public static final ResourceKey<DamageType> DARK = key("dark");
    public static final ResourceKey<DamageType> PHYSICAL = key("physical");
    public static final ResourceKey<DamageType> MAGIC = key("magic");
    public static final ResourceKey<DamageType> TRUE = key("true");

    /** Mechanics marker, independent from the selected damage tree branch. */
    public static final TagKey<DamageType> IS_TRUE_DAMAGE = TagKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "is_true_damage"));

    /** Forced technical damage skips custom defenses and critical-life protection. */
    public static final TagKey<DamageType> IS_FORCED_DAMAGE = TagKey.create(Registries.DAMAGE_TYPE,
            ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "is_forced_damage"));

    private ModDamageTypes() {}

    private static ResourceKey<DamageType> key(String name) {
        return ResourceKey.create(Registries.DAMAGE_TYPE,
                ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, name));
    }
}
