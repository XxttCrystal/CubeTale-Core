package com.xxttcrystal.cube_tale_magic_lib.item;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.Spell;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.world.item.ItemStack;

/** Tooltip lines shared by codex and core items; values use the viewer's actual multipliers. */
public final class SpellItemTooltips {
    /** Soft violet for stat lines, matching the codex ink accent. */
    static final Style STAT = Style.EMPTY.withColor(TextColor.fromRgb(0xB8A8FF));

    /** Element colours for the primary-element line, from the element icon mid tones. */
    private static final java.util.Map<String, Integer> ELEMENT_COLOURS = java.util.Map.of(
            "metal", 0xC8CCD2, "wood", 0x8FD06A, "water", 0x5FB4F0, "fire", 0xFF9A50, "earth", 0xD2A06E,
            "wind", 0x8CDCCC, "lightning", 0x5C8CFF, "light", 0xFFE070, "dark", 0xB79ACB);

    private SpellItemTooltips() {}

    static void common(Spell spell, SpellText.Scale scale, List<Component> tooltip) {
        common(spell, scale, scale.viewer() == null ? spell.properties().level()
                : com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCaster.level(scale.viewer(), spell), tooltip);
    }

    static void common(Spell spell, SpellText.Scale scale, int level, List<Component> tooltip) {
        tooltip.add(Component.translatable("spell.cube_tale_magic_lib.tooltip.rarity", spell.properties().rarity().letter())
                .withStyle(STAT));
        int colour = spell.properties().primaryElementKey()
                .map(key -> ELEMENT_COLOURS.getOrDefault(key.location().getPath(), 0xB8A8FF)).orElse(0xB8A8FF);
        tooltip.add(Component.translatable("spell.cube_tale_magic_lib.tooltip.element", SpellText.element(spell))
                .withStyle(Style.EMPTY.withColor(colour)));
        tooltip.add((spell.properties().mode() == com.xxttcrystal.cube_tale_magic_lib.api.spell.CastMode.INSTANT
                ? Component.translatable("spell.cube_tale_magic_lib.tooltip.level_instant", SpellText.level(spell, level), SpellText.mode(spell))
                : Component.translatable("spell.cube_tale_magic_lib.tooltip.level_mode", SpellText.level(spell, level),
                        SpellText.mode(spell), SpellText.chant(spell, scale))).withStyle(STAT));
        if (spell.properties().hasCharges()) tooltip.add(SpellText.charges(spell).withStyle(STAT));
    }

    /** Full spell description for screens (magic mirror): name, common lines, cost and cooldown, description. */
    public static List<Component> spellLines(Spell spell, SpellText.Scale scale) {
        List<Component> lines = new java.util.ArrayList<>();
        lines.add(spell.displayName().copy().withStyle(spell.properties().rarity().style()));
        common(spell, scale, lines);
        lines.add(Component.translatable("spell.cube_tale_magic_lib.tooltip.cost_cooldown",
                SpellText.mana(spell, scale), SpellText.cooldown(spell, scale)).withStyle(STAT));
        description(spell, scale).ifPresent(d -> lines.add(d.copy().withStyle(net.minecraft.ChatFormatting.GRAY)));
        return lines;
    }

    /** Tooltips show actual values for a viewer (Ctrl: formulas); registered values without one. */
    static java.util.Optional<net.minecraft.network.chat.MutableComponent> description(Spell spell, SpellText.Scale scale) {
        return description(spell, scale, scale.viewer() == null ? spell.properties().level()
                : com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCaster.level(scale.viewer(), spell));
    }

    static java.util.Optional<net.minecraft.network.chat.MutableComponent> description(Spell spell, SpellText.Scale scale, int level) {
        var viewer = scale.viewer();
        return SpellText.description(spell, SpellItemClientHooks.controlDown() ? SpellText.Values.FORMULA
                : viewer == null ? SpellText.Values.REGISTERED : SpellText.Values.ACTUAL, viewer, level);
    }

    /** Whether a stack carries spell data the tooltip can describe. */
    public static boolean describes(ItemStack stack) { return stack.getItem() instanceof SpellCodexItem || stack.getItem() instanceof SpellCoreItem; }
}
