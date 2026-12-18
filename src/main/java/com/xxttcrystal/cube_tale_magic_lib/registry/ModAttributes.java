package com.xxttcrystal.cube_tale_magic_lib.registry;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.RangedAttribute;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.BooleanAttribute;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.common.PercentageAttribute;
import net.neoforged.neoforge.event.entity.EntityAttributeModificationEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Shared, synchronized combat and utility attributes. Percentage values use 1 = 100%. */
public final class ModAttributes {
    private static final DeferredRegister<Attribute> REGISTER =
            DeferredRegister.create(Registries.ATTRIBUTE, CubeTaleMagicLib.MOD_ID);
    private static final Map<String, Holder<Attribute>> DEFINITIONS = new LinkedHashMap<>();
    public static final java.util.List<String> ELEMENTS = java.util.List.of(
            "metal", "wood", "water", "fire", "earth", "wind", "lightning", "light", "dark");
    public static final java.util.List<String> DAMAGE_SCOPES = java.util.List.of(
            "metal", "wood", "water", "fire", "earth", "wind", "lightning", "light", "dark",
            "element", "physical", "magic", "final");

    static {
        for (String scope : DAMAGE_SCOPES) {
            percent(scope + "_damage_multiplier", 1, 0, Integer.MAX_VALUE);
            percent(scope + "_damage_resistance", 0, Integer.MIN_VALUE, Integer.MAX_VALUE);
            percent(scope + "_damage_penetration", 0, Integer.MIN_VALUE, Integer.MAX_VALUE);
        }
        percent("spell_power", 1, 0, Integer.MAX_VALUE);
        for (String element : ELEMENTS) percent(element + "_power", 1, 0, Integer.MAX_VALUE);
        for (String path : java.util.List.of("armor_penetration", "armor_toughness_penetration"))
            points(path, 0, Integer.MIN_VALUE, Integer.MAX_VALUE);
        percent("armor_penetration_ratio", 0, 0, 1);
        for (String path : java.util.List.of("projectile_velocity_multiplier", "charge_speed", "experience_multiplier",
                "healing_efficiency", "projectile_damage_bonus")) percent(path, 1, 0, Integer.MAX_VALUE);
        percent("crit_damage_multiplier", 1.5, 0, Integer.MAX_VALUE);
        percent("effect_resistance", 0, Integer.MIN_VALUE, Integer.MAX_VALUE);
        percent("dodge_chance", 0, 0, 1);
        percent("crit_chance", 0, 0, 1);
        for (String path : java.util.List.of("life_steal", "overheal", "critical_health"))
            points(path, 0, 0, Integer.MAX_VALUE);
        DEFINITIONS.put("elytra_flight", REGISTER.register("elytra_flight", () ->
                new BooleanAttribute(key("elytra_flight"), false).setSyncable(true)));
        DEFINITIONS.put("creative_flight", NeoForgeMod.CREATIVE_FLIGHT);
        points("max_mana", 100, 0, Integer.MAX_VALUE);
        percent("mana_regen", 0.02, 0, Integer.MAX_VALUE);
        points("spell_slots", 5, 0, Integer.MAX_VALUE);
        for (String path : java.util.List.of("mana_cost_multiplier", "chant_time_multiplier", "cooldown_multiplier"))
            percent(path, 1, 0, Integer.MAX_VALUE);
        if (DEFINITIONS.size() != 72) throw new IllegalStateException("Expected 72 attribute definitions");
    }

    private ModAttributes() {}

    public static void register(IEventBus bus) {
        REGISTER.register(bus);
        bus.addListener(ModAttributes::install);
    }

    public static Holder<Attribute> get(String path) {
        Holder<Attribute> attribute = DEFINITIONS.get(path);
        if (attribute == null) throw new IllegalArgumentException("Unknown CubeTale attribute: " + path);
        return attribute;
    }

    /** 71 own registrations plus the existing NeoForge creative-flight attribute. */
    public static Map<String, Holder<Attribute>> all() {
        return Collections.unmodifiableMap(DEFINITIONS);
    }

    public static double value(LivingEntity entity, String path) {
        Holder<Attribute> attribute = get(path);
        double value = entity.getAttributes().hasAttribute(attribute)
                ? entity.getAttributeValue(attribute) : attribute.value().getDefaultValue();
        return Double.isFinite(value) ? value : attribute.value().getDefaultValue();
    }

    private static void install(EntityAttributeModificationEvent event) {
        for (var type : event.getTypes()) {
            for (var attribute : DEFINITIONS.values()) {
                if (!event.has(type, attribute)) event.add(type, attribute);
            }
        }
    }

    private static String key(String path) {
        return "attribute.name." + CubeTaleMagicLib.MOD_ID + "." + path;
    }

    private static void percent(String path, double base, double min, double max) {
        DEFINITIONS.put(path, REGISTER.register(path, () ->
                new PercentageAttribute(key(path), base, min, max).setSyncable(true)));
    }

    private static void points(String path, double base, double min, double max) {
        DEFINITIONS.put(path, REGISTER.register(path, () ->
                new RangedAttribute(key(path), base, min, max).setSyncable(true)));
    }
}
