package com.xxttcrystal.cube_tale_magic_lib.item;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorItem.Type;
import net.minecraft.world.item.ArmorMaterial;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.crafting.Ingredient;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import static net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_BASE;
import static net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE;

public final class WovenArmor {
    private static final DeferredRegister<ArmorMaterial> MATERIALS =
            DeferredRegister.create(Registries.ARMOR_MATERIAL, CubeTaleMagicLib.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(CubeTaleMagicLib.MOD_ID);
    private static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, CubeTaleMagicLib.MOD_ID);
    private static final ResourceLocation BATTLE_HELMET = modifierKey(Type.HELMET, true);
    private static final ResourceLocation BATTLE_CHEST = modifierKey(Type.CHESTPLATE, true);

    public record Outfit(String name, List<DeferredItem<ArmorItem>> pieces) {}

    public static final List<Outfit> OUTFITS = List.of(
            outfit("astral", false), outfit("aegis", true),
            outfit("vermilion", false), outfit("brand", true));
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register("equipment", () ->
            CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.cube_tale_magic_lib.equipment"))
                    .icon(() -> OUTFITS.getFirst().pieces().getFirst().get().getDefaultInstance())
                    .displayItems((parameters, output) -> {
                        for (var outfit : OUTFITS) for (var piece : outfit.pieces()) output.accept(piece.get());
                    }).build());

    private WovenArmor() {}

    public static void register(IEventBus bus) {
        MATERIALS.register(bus);
        ITEMS.register(bus);
        TABS.register(bus);
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, path);
    }

    private static Outfit outfit(String name, boolean battle) {
        // ArmorMaterial stores only integer defense. The equipped stack carries the exact value.
        var defense = Map.of(Type.HELMET, 2, Type.CHESTPLATE, battle ? 6 : 5,
                Type.LEGGINGS, battle ? 5 : 4, Type.BOOTS, 2, Type.BODY, 0);
        float toughness = battle ? 1.5F : 1F;
        var material = MATERIALS.register(name, () -> new ArmorMaterial(defense, battle ? 11 : 18,
                battle ? SoundEvents.ARMOR_EQUIP_IRON : SoundEvents.ARMOR_EQUIP_LEATHER,
                () -> Ingredient.of(battle ? Items.IRON_INGOT : Items.LEATHER),
                List.of(new ArmorMaterial.Layer(id(name))), toughness, 0F));
        var pieces = List.of(Type.HELMET, Type.CHESTPLATE, Type.LEGGINGS, Type.BOOTS).stream()
                .map(type -> ITEMS.registerItem(name + "_" + type.getName(), properties ->
                        new ArmorItem(material, type, properties.durability(type.getDurability(33))
                                .attributes(modifiers(type, defense.get(type), toughness, battle)))))
                .toList();
        return new Outfit(name, pieces);
    }

    private static ResourceLocation modifierKey(Type type, boolean battle) {
        return id((battle ? "battle." : "mage.") + type.getName());
    }

    private static ItemAttributeModifiers modifiers(Type type, int defense, float toughness, boolean battle) {
        var slot = EquipmentSlotGroup.bySlot(type.getSlot());
        var key = modifierKey(type, battle);
        double armor = defense + (key.equals(BATTLE_HELMET) || key.equals(BATTLE_CHEST) ? 0.5 : 0);
        return ItemAttributeModifiers.builder()
                .add(Attributes.ARMOR, new AttributeModifier(key, armor, ADD_VALUE), slot)
                .add(Attributes.ARMOR_TOUGHNESS, new AttributeModifier(key, toughness, ADD_VALUE), slot)
                .add(ModAttributes.get("max_mana"), new AttributeModifier(key, battle ? 28 : 40, ADD_VALUE), slot)
                .add(ModAttributes.get("spell_power"),
                        new AttributeModifier(key, battle ? 0.025 : 0.04, ADD_MULTIPLIED_BASE), slot)
                .build();
    }

    /** Restore the fraction lost to LivingEntity.getArmorValue only while a half-point modifier is active. */
    public static float armorForHit(LivingEntity wearer, float vanilla) {
        var armor = wearer.getAttribute(Attributes.ARMOR);
        if (armor == null || (!armor.hasModifier(BATTLE_HELMET) && !armor.hasModifier(BATTLE_CHEST))) return vanilla;
        double exact = armor.getValue();
        return Math.floor(exact) == vanilla ? (float) exact : vanilla;
    }
}
