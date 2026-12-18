package com.xxttcrystal.cube_tale_magic_lib.api.combat;

import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;

/** Immutable owner attributes captured at launch; survives unloaded or logged-out owners. */
public record OffensiveSnapshot(@Nullable UUID owner, Map<String, Double> values) {
    public OffensiveSnapshot { values = Map.copyOf(values); }

    public static OffensiveSnapshot capture(@Nullable LivingEntity entity) {
        Map<String, Double> values = new LinkedHashMap<>();
        for (String path : ModAttributes.all().keySet()) {
            if (isOffensive(path)) values.put(path, entity == null
                    ? ModAttributes.get(path).value().getDefaultValue() : ModAttributes.value(entity, path));
        }
        return new OffensiveSnapshot(entity == null ? null : entity.getUUID(), values);
    }

    /** Resolves existing saved attributes before falling back to the causing entity's current attributes. */
    public static OffensiveSnapshot fromSource(DamageSource source) {
        if (source instanceof OffensiveSnapshotSource snapshotSource)
            return snapshotSource.offensiveSnapshot();
        if (source.getDirectEntity() instanceof OffensiveSnapshotSource snapshotSource)
            return snapshotSource.offensiveSnapshot();
        return source.getDirectEntity() instanceof Projectile projectile ? ProjectileCombat.snapshot(projectile)
                : capture(source.getEntity() instanceof LivingEntity owner ? owner : null);
    }

    public double value(String path) {
        return values.getOrDefault(path, ModAttributes.get(path).value().getDefaultValue());
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        if (owner != null) tag.putUUID("Owner", owner);
        CompoundTag attributes = new CompoundTag();
        values.forEach(attributes::putDouble);
        tag.put("Attributes", attributes);
        tag.putBoolean("ProjectileMultiplier", true);
        return tag;
    }

    public static OffensiveSnapshot load(CompoundTag tag) {
        Map<String, Double> values = new LinkedHashMap<>();
        CompoundTag attributes = tag.getCompound("Attributes");
        for (String path : ModAttributes.all().keySet()) {
            if (isOffensive(path) && attributes.contains(path)) {
                double value = attributes.getDouble(path);
                // Old in-flight shots stored a flat bonus, including zero for a normal launch.
                if (path.equals("projectile_damage_bonus") && !tag.getBoolean("ProjectileMultiplier")) value += 1;
                if (Double.isFinite(value)) values.put(path, ModAttributes.get(path).value().sanitizeValue(value));
            }
        }
        return new OffensiveSnapshot(tag.hasUUID("Owner") ? tag.getUUID("Owner") : null, values);
    }

    private static boolean isOffensive(String path) {
        return path.endsWith("_damage_multiplier") || path.endsWith("_damage_penetration")
                || path.equals("armor_penetration") || path.equals("armor_toughness_penetration") || path.equals("armor_penetration_ratio")
                || path.startsWith("projectile_") || path.equals("crit_chance")
                || path.equals("crit_damage_multiplier") || path.equals("life_steal")
                || path.equals("spell_power") || path.endsWith("_power");
    }
}
