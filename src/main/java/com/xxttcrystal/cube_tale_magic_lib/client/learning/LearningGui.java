package com.xxttcrystal.cube_tale_magic_lib.client.learning;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.Spell;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellRarity;
import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/**
 * Drawing helpers shared by the learning screens, matching design/learning/render_gui.py: a raised violet panel,
 * sunken insets, buttons and 18 px spell slots in the spell bar's colours.
 */
final class LearningGui {
    static final int O = 0xFF120C26, D = 0xFF22164A, M = 0xFF35246E, L = 0xFF5A3EA0, H = 0xFF7A60D6, W = 0xFFA690FF;
    static final int INSET = 0xFF0D0A22, INSET_EDGE = 0xFF1A1436, TEXT = 0xFFE8E0FF, SOFT = 0xFF6B5A83, ACCENT = 0xFFB8A8FF;

    private LearningGui() {}

    static void panel(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x + 1, y, x + w - 1, y + h, O);
        g.fill(x, y + 1, x + w, y + h - 1, O);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, M);
        g.fill(x + 2, y + 1, x + w - 2, y + 2, H);
        g.fill(x + 1, y + 2, x + 2, y + h - 2, H);
        g.fill(x + 2, y + h - 2, x + w - 1, y + h - 1, D);
        g.fill(x + w - 2, y + 2, x + w - 1, y + h - 1, D);
    }

    /** Sunken area, inclusive pixel bounds like the design script. */
    static void inset(GuiGraphics g, int x0, int y0, int x1, int y1, int fill) {
        g.fill(x0, y0, x1 + 1, y1 + 1, fill);
        g.fill(x0, y0, x1, y0 + 1, O);
        g.fill(x0, y0, x0 + 1, y1, O);
        g.fill(x0 + 1, y1, x1 + 1, y1 + 1, L);
        g.fill(x1, y0 + 1, x1 + 1, y1 + 1, L);
    }

    static void button(GuiGraphics g, int x0, int y0, int x1, int y1, boolean lit) {
        g.fill(x0, y0, x1 + 1, y1 + 1, O);
        g.fill(x0 + 1, y0 + 1, x1, y1, lit ? L : M);
        g.fill(x0 + 1, y0 + 1, x1 - 1, y0 + 2, lit ? W : H);
        g.fill(x0 + 1, y1 - 1, x1, y1, lit ? M : D);
    }

    static void slot(GuiGraphics g, int x, int y, boolean selected) {
        g.fill(x, y, x + 18, y + 18, selected ? W : O);
        g.fill(x + 1, y + 1, x + 17, y + 17, INSET);
        g.fill(x + 1, y + 1, x + 17, y + 2, INSET_EDGE);
    }

    static boolean inside(double mx, double my, int x0, int y0, int x1, int y1) {
        return mx >= x0 && mx <= x1 && my >= y0 && my <= y1;
    }

    /**
     * Search: plain words match the localised name or id; {@code #A} style tokens match rarity, element path
     * ({@code #fire}) or cast mode ({@code #instant}). All tokens must match.
     */
    static boolean matches(ResourceLocation id, Spell spell, String query) {
        if (query.isBlank()) return true;
        String name = spell.displayName().getString().toLowerCase(Locale.ROOT);
        for (String token : query.toLowerCase(Locale.ROOT).trim().split("\\s+")) {
            if (token.startsWith("#")) {
                String tag = token.substring(1);
                boolean ok = spell.properties().rarity().name().toLowerCase(Locale.ROOT).equals(tag)
                        || spell.properties().mode().name().toLowerCase(Locale.ROOT).startsWith(tag)
                        || spell.properties().primaryElementKey().map(k -> k.location().getPath().equals(tag)).orElse(false);
                if (!ok) return false;
            } else if (!name.contains(token) && !id.toString().contains(token)) {
                return false;
            }
        }
        return true;
    }

    static List<ResourceLocation> sortedSpells() {
        return Spells.REGISTRY.keySet().stream().filter(Spells::isPublic)
                .sorted((a, b) -> {
                    SpellRarity ra = Spells.REGISTRY.get(a).properties().rarity(), rb = Spells.REGISTRY.get(b).properties().rarity();
                    return ra != rb ? ra.compareTo(rb) : a.compareTo(b);
                }).toList();
    }

    static int rarityColour(Spell spell) { return 0xFF000000 | spell.properties().rarity().rgb(); }
}
