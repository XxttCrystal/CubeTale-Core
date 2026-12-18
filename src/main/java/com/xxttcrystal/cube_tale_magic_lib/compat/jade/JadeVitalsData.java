package com.xxttcrystal.cube_tale_magic_lib.compat.jade;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.vitality.Vitality;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;

/** Server-owned display summary. Absorption is the entire vanilla pool, including potion hearts. */
public record JadeVitalsData(boolean critical, double health, double maxHealth, double absorption,
                             double toughness, double dodge) {
    public static final String KEY = CubeTaleMagicLib.MOD_ID + ":jade_vitals";
    public static final ResourceLocation UID = ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "jade_vitals");
    private static final int VERSION = 1;

    public static JadeVitalsData capture(LivingEntity entity) {
        return new JadeVitalsData(Vitality.isCritical(entity), Vitality.getLogicalHealth(entity), entity.getMaxHealth(),
                entity.getAbsorptionAmount(), entity.getAttributeValue(Attributes.ARMOR_TOUGHNESS),
                ModAttributes.value(entity, "dodge_chance"));
    }

    public void write(CompoundTag root, LivingEntity entity) {
        CompoundTag tag = new CompoundTag();
        tag.putInt("version", VERSION);
        tag.putUUID("entity", entity.getUUID());
        tag.putBoolean("critical", critical);
        tag.putDouble("health", health);
        tag.putDouble("maxHealth", maxHealth);
        tag.putDouble("absorption", absorption);
        tag.putDouble("toughness", toughness);
        tag.putDouble("dodge", dodge);
        root.put(KEY, tag);
    }

    /** An absent, incompatible or stale summary leaves Jade's native display intact. */
    public static Optional<JadeVitalsData> read(CompoundTag root, LivingEntity entity) {
        if (!root.contains(KEY, Tag.TAG_COMPOUND)) return Optional.empty();
        CompoundTag tag = root.getCompound(KEY);
        if (tag.getInt("version") != VERSION || !tag.hasUUID("entity")
                || !tag.getUUID("entity").equals(entity.getUUID()) || !tag.contains("critical", Tag.TAG_BYTE))
            return Optional.empty();
        for (String field : new String[] {"health", "maxHealth", "absorption", "toughness", "dodge"}) {
            if (!tag.contains(field, Tag.TAG_ANY_NUMERIC) || !Double.isFinite(tag.getDouble(field))) return Optional.empty();
        }
        JadeVitalsData data = new JadeVitalsData(tag.getBoolean("critical"), tag.getDouble("health"),
                tag.getDouble("maxHealth"), tag.getDouble("absorption"), tag.getDouble("toughness"), tag.getDouble("dodge"));
        if (data.maxHealth <= 0 || data.absorption < 0 || data.toughness < 0 || data.dodge < 0 || data.dodge > 1
                || (!data.critical && data.health < 0) || (data.critical && data.health > 0)) return Optional.empty();
        return Optional.of(data);
    }
}
