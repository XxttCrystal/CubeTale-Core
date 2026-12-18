package com.xxttcrystal.cube_tale_magic_lib.registry;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.Spell;
import com.xxttcrystal.cube_tale_magic_lib.item.HandheldStudyItem;
import com.xxttcrystal.cube_tale_magic_lib.item.SpellCodexItem;
import com.xxttcrystal.cube_tale_magic_lib.item.SpellCoreItem;
import java.util.Comparator;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Spell items. Every registered spell automatically gets a codex, a spell core and an enchanted spell core: the three
 * items are shared and the {@link #SPELL} data component says which spell they carry.
 */
public final class ModItems {
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(CubeTaleMagicLib.MOD_ID);
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, CubeTaleMagicLib.MOD_ID);
    private static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, CubeTaleMagicLib.MOD_ID);

    /** Spell carried by a codex or core; persisted and synced. */
    public static final DeferredHolder<net.minecraft.core.component.DataComponentType<?>,
            net.minecraft.core.component.DataComponentType<ResourceLocation>> SPELL = COMPONENTS.registerComponentType(
            "spell", builder -> builder.persistent(ResourceLocation.CODEC).networkSynchronized(ResourceLocation.STREAM_CODEC));

    /** Level belonging to this particular book or core, independent of the holder's knowledge. */
    public static final DeferredHolder<net.minecraft.core.component.DataComponentType<?>,
            net.minecraft.core.component.DataComponentType<Integer>> SPELL_LEVEL = COMPONENTS.registerComponentType(
            "spell_level", builder -> builder.persistent(com.mojang.serialization.Codec.INT)
                    .networkSynchronized(net.minecraft.network.codec.ByteBufCodecs.VAR_INT));

    /** Cast mode of a mana bracelet; persisted and synced. */
    public static final DeferredHolder<net.minecraft.core.component.DataComponentType<?>,
            net.minecraft.core.component.DataComponentType<com.xxttcrystal.cube_tale_magic_lib.item.ManaBraceletItem.Mode>>
            BRACELET_MODE = COMPONENTS.registerComponentType("bracelet_mode", builder -> builder
            .persistent(com.xxttcrystal.cube_tale_magic_lib.item.ManaBraceletItem.Mode.CODEC)
            .networkSynchronized(com.xxttcrystal.cube_tale_magic_lib.item.ManaBraceletItem.Mode.STREAM_CODEC));

    public static final DeferredItem<com.xxttcrystal.cube_tale_magic_lib.item.ManaBraceletItem> MANA_BRACELET =
            ITEMS.register("mana_bracelet", () -> new com.xxttcrystal.cube_tale_magic_lib.item.ManaBraceletItem(
                    new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)));

    public static final DeferredItem<SpellCodexItem> SPELL_CODEX = ITEMS.register("spell_codex",
            () -> new SpellCodexItem(new Item.Properties().stacksTo(1)));
    public static final DeferredItem<HandheldStudyItem> HANDHELD_MAGIC_MIRROR = ITEMS.register("handheld_magic_mirror",
            () -> new HandheldStudyItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON), HandheldStudyItem.Kind.MIRROR));
    public static final DeferredItem<HandheldStudyItem> HANDHELD_OBSERVATORY = ITEMS.register("handheld_observatory",
            () -> new HandheldStudyItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON), HandheldStudyItem.Kind.OBSERVATORY));
    public static final DeferredItem<SpellCoreItem> SPELL_CORE = ITEMS.register("spell_core",
            () -> new SpellCoreItem(new Item.Properties().stacksTo(16), false));
    public static final DeferredItem<SpellCoreItem> ENCHANTED_SPELL_CORE = ITEMS.register("enchanted_spell_core",
            () -> new SpellCoreItem(new Item.Properties().stacksTo(16).rarity(Rarity.UNCOMMON), true));

    /** Separate creative tab with a search bar: codex, core and enchanted core for every registered spell. */
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> SPELL_TAB = TABS.register("spells", () ->
            CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.cube_tale_magic_lib.spells"))
                    .icon(() -> new ItemStack(SPELL_CODEX.get()))
                    .withSearchBar()
                    .displayItems((parameters, output) -> Spells.REGISTRY.holders().filter(holder -> !holder.value().characterSkill())
                            .sorted(Comparator.comparing(holder -> holder.key().location().toString()))
                            .forEach(holder -> {
                                int level = holder.value().properties().maxLevel();
                                output.accept(withSpell(SPELL_CODEX.get(), holder, level));
                                output.accept(withSpell(SPELL_CORE.get(), holder, level));
                                output.accept(withSpell(ENCHANTED_SPELL_CORE.get(), holder, level));
                            }))
                    .build());

    private ModItems() {}

    public static void register(IEventBus modBus) {
        COMPONENTS.register(modBus);
        ITEMS.register(modBus);
        TABS.register(modBus);
    }

    public static ItemStack withSpell(Item item, Holder<Spell> spell) {
        return withSpell(item, spell, spell.value().properties().level());
    }

    public static ItemStack withSpell(Item item, Holder<Spell> spell, int level) {
        var props = spell.value().properties();
        if (level < props.level() || level > props.maxLevel()) throw new IllegalArgumentException("Invalid spell level: " + level);
        ItemStack stack = new ItemStack(item);
        stack.set(SPELL.get(), spell.unwrapKey().orElseThrow().location());
        stack.set(SPELL_LEVEL.get(), level);
        return stack;
    }

    public static ItemStack codex(Holder<Spell> spell) { return withSpell(SPELL_CODEX.get(), spell); }

    public static ItemStack codex(Holder<Spell> spell, int level) { return withSpell(SPELL_CODEX.get(), spell, level); }

    public static ItemStack core(Holder<Spell> spell, boolean enchanted) {
        return withSpell((enchanted ? ENCHANTED_SPELL_CORE : SPELL_CORE).get(), spell);
    }

    public static ItemStack core(Holder<Spell> spell, boolean enchanted, int level) {
        return withSpell((enchanted ? ENCHANTED_SPELL_CORE : SPELL_CORE).get(), spell, level);
    }

    /** Old stacks without a level use the registered minimum; malformed/outdated values are bounded on read. */
    public static int spellLevel(ItemStack stack) {
        return spellOf(stack).map(holder -> {
            var props = holder.value().properties();
            return Math.max(props.level(), Math.min(props.maxLevel(), stack.getOrDefault(SPELL_LEVEL.get(), props.level())));
        }).orElse(1);
    }

    /** The spell an item stack carries, if it is registered. */
    public static java.util.Optional<Holder.Reference<Spell>> spellOf(ItemStack stack) {
        ResourceLocation id = stack.get(SPELL.get());
        return id == null ? java.util.Optional.empty() : Spells.REGISTRY.getHolder(id).filter(holder -> !holder.value().characterSkill());
    }

    /**
     * Model index of a spell's primary element: 0 = no element (arcane), 1..9 = the built-in elements in registry
     * order. Elements registered by other mods also show the arcane model.
     */
    public static int elementModelIndex(Spell spell) {
        return spell.properties().primaryElementKey().map(key -> ELEMENT_INDEX.getOrDefault(key.location(), 0)).orElse(0);
    }

    private static final Map<ResourceLocation, Integer> ELEMENT_INDEX = Map.of(
            ElementTypes.METAL.getId(), 1, ElementTypes.WOOD.getId(), 2, ElementTypes.WATER.getId(), 3,
            ElementTypes.FIRE.getId(), 4, ElementTypes.EARTH.getId(), 5, ElementTypes.WIND.getId(), 6,
            ElementTypes.LIGHTNING.getId(), 7, ElementTypes.LIGHT.getId(), 8, ElementTypes.DARK.getId(), 9);

    /** Model/texture names in {@link #elementModelIndex} order. */
    public static final java.util.List<String> MODEL_VARIANTS = java.util.List.of(
            "arcane", "metal", "wood", "water", "fire", "earth", "wind", "lightning", "light", "dark");
}
