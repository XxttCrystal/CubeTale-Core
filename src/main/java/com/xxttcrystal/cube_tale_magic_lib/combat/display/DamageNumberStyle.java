package com.xxttcrystal.cube_tale_magic_lib.combat.display;

import com.xxttcrystal.cube_tale_magic_lib.api.damage.DamageBranch;
import com.xxttcrystal.cube_tale_magic_lib.api.damage.DamageClassification;
import com.xxttcrystal.cube_tale_magic_lib.registry.DamageBranches;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageSource;

/** Server-selected presentation of the most specific known ancestor of this hit's effective branch. */
public enum DamageNumberStyle {
    PHYSICAL(0xFFFFFF), MAGIC(0xFF80C0), TRUE(0xFF3030),
    METAL(0xB0B0B0), WOOD(0x55AA55), WATER(0x4080FF), FIRE(0xFF8C32),
    EARTH(0x9B6A3C), WIND(0x55FFFF), LIGHTNING(0x2454A4), LIGHT(0xFFFF55),
    DARK(0x555555), UNDEFINED(0x000000);

    private final int rgb;
    DamageNumberStyle(int rgb) { this.rgb = rgb; }
    public int rgb() { return rgb; }

    private static final Map<String, DamageNumberStyle> BRANCH_STYLES = Map.ofEntries(
            Map.entry("physical", PHYSICAL), Map.entry("magic", MAGIC), Map.entry("true", TRUE),
            Map.entry("metal", METAL), Map.entry("wood", WOOD), Map.entry("water", WATER),
            Map.entry("fire", FIRE), Map.entry("earth", EARTH), Map.entry("wind", WIND),
            Map.entry("lightning", LIGHTNING), Map.entry("light", LIGHT), Map.entry("dark", DARK),
            Map.entry("undefined", UNDEFINED));

    public static DamageNumberStyle resolve(DamageSource source) {
        return forBranch(DamageClassification.branch(source));
    }

    /** The style of the most specific known ancestor of a branch; unknown branches are undefined. */
    public static DamageNumberStyle forBranch(ResourceKey<DamageBranch> branch) {
        ResourceKey<DamageBranch> current = branch;
        Set<ResourceKey<DamageBranch>> visited = new HashSet<>();
        while (current != null && visited.add(current)) {
            if (current.location().getNamespace().equals("cube_tale_magic_lib")) {
                DamageNumberStyle style = BRANCH_STYLES.get(current.location().getPath());
                if (style != null) return style;
            }
            DamageBranch node = DamageBranches.REGISTRY.get(current);
            current = node == null ? null : node.parent();
        }
        return UNDEFINED;
    }
}
