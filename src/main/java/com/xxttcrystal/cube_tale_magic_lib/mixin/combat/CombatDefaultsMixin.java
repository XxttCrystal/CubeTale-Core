package com.xxttcrystal.cube_tale_magic_lib.mixin.combat;

import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Vanilla persists instantiated base values, even when they match the old registration defaults. */
@Mixin(LivingEntity.class)
abstract class CombatDefaultsMixin {
    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void ctml$markMultiplierDefaults(CompoundTag tag, CallbackInfo ci) {
        tag.putBoolean("CubeMagicMultiplierDefaults", true);
    }

    @Inject(method = "readAdditionalSaveData", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/ai/attributes/AttributeMap;load(Lnet/minecraft/nbt/ListTag;)V",
            shift = At.Shift.AFTER))
    private void ctml$upgradeDefaults(CompoundTag tag, CallbackInfo ci) {
        if (tag.getBoolean("CubeMagicMultiplierDefaults")) return;
        var entity = (LivingEntity)(Object)this;
        for (var entry : tag.getList("attributes", Tag.TAG_COMPOUND)) {
            var data = (CompoundTag)entry;
            if (!data.contains("base", Tag.TAG_ANY_NUMERIC)) continue;
            String path = switch (data.getString("id")) {
                case "cube_tale_magic_lib:projectile_damage_bonus" -> "projectile_damage_bonus";
                case "cube_tale_magic_lib:crit_damage_multiplier" -> "crit_damage_multiplier";
                default -> null;
            };
            if (path == null) continue;
            double oldDefault = path.equals("projectile_damage_bonus") ? 0 : 1;
            var instance = entity.getAttribute(ModAttributes.get(path));
            if (instance != null && instance.getBaseValue() == oldDefault)
                instance.setBaseValue(ModAttributes.get(path).value().getDefaultValue());
        }
    }
}
