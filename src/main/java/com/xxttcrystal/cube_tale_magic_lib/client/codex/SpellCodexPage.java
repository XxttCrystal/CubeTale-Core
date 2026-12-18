package com.xxttcrystal.cube_tale_magic_lib.client.codex;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.Spell;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellRarity;
import com.xxttcrystal.cube_tale_magic_lib.client.spell.SpellIcons;
import com.xxttcrystal.cube_tale_magic_lib.item.SpellText;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * The complete two-page codex presentation, shared by the item screen and embedded recipe displays.
 * Coordinates and mouse input are local to a 256 by 180 page. Drawing follows the caller's pose; this component
 * owns only its description scroll and selected level/view, with no screen, sound or item-editing lifecycle.
 */
public final class SpellCodexPage {
    public static final int WIDTH = 256, HEIGHT = 180;
    public static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
            CubeTaleMagicLib.MOD_ID, "textures/gui/spell_codex.png");
    // Layout in texture pixels, matching design/codex/render_codex.py.
    private static final int LEFT_X0 = 10, LEFT_X1 = 125, RIGHT_X0 = 131, RIGHT_X1 = 246;
    private static final int TEXT_X = RIGHT_X0 + 8, TEXT_Y = 99, TEXT_WIDTH = RIGHT_X1 - RIGHT_X0 - 16, TEXT_HEIGHT = 55;
    private static final int INK = 0xFF3A2A52, INK_SOFT = 0xFF6B5A83, INK_ACCENT = 0xFF4B2FA0, INK_SCALED = 0xFF2F7A5A;

    private final Minecraft minecraft = Minecraft.getInstance();
    private final Font font = minecraft.font;
    private final Holder<Spell> spell;
    private int bookLevel;
    private double descriptionScroll;
    private SpellText.Values descriptionView;
    private int descriptionLevel;
    @Nullable
    private SpellText.Values forcedView;

    private record DescriptionLayout(Component description, int colour, Optional<Component> lore,
                                     float scale, int lineWidth, int height) {
        int maxScroll() { return Math.max(0, height - TEXT_HEIGHT); }
    }

    public SpellCodexPage(Holder<Spell> spell, int bookLevel) {
        this.spell = spell;
        this.bookLevel = bookLevel;
    }

    /** Draws the background and all codex information at the supplied origin in the caller's current pose. */
    public void render(GuiGraphics graphics, int x, int y) {
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        try {
            graphics.blit(TEXTURE, 0, 0, 0, 0, WIDTH, HEIGHT, WIDTH, HEIGHT);
            Spell value = spell.value();
            SpellText.Values values = currentView();
            boolean actual = values == SpellText.Values.ACTUAL;
            SpellText.Scale scale = actual ? SpellText.Scale.of(minecraft.player) : SpellText.Scale.REGISTERED;
            renderLeft(graphics, value, actual);
            renderRight(graphics, value, scale, actual, values);
        } finally {
            graphics.pose().popPose();
        }
    }

    /** Updates the level represented by this page; a changed level resets the description scroll. */
    public void setLevel(int bookLevel) {
        if (this.bookLevel != bookLevel) descriptionScroll = 0;
        this.bookLevel = bookLevel;
    }

    /** Shows this view regardless of Shift / Ctrl; null follows the current keys. */
    public void forceView(@Nullable SpellText.Values view) { forcedView = view; }

    /** Current description offset, useful for focused checks of embedded scrolling. */
    public double descriptionScroll() { return descriptionScroll; }

    void resetScroll() { descriptionScroll = 0; }

    private void enableDescriptionScissor(GuiGraphics graphics) {
        // GuiGraphics scissors use screen coordinates in 1.21.1, even when its drawing pose is translated/scaled.
        var pose = graphics.pose().last().pose();
        Vector3f first = new Vector3f(RIGHT_X0, TEXT_Y, 0).mulPosition(pose);
        Vector3f last = new Vector3f(RIGHT_X1, TEXT_Y + TEXT_HEIGHT, 0).mulPosition(pose);
        graphics.enableScissor(Mth.floor(Math.min(first.x(), last.x())), Mth.floor(Math.min(first.y(), last.y())),
                Mth.ceil(Math.max(first.x(), last.x())), Mth.ceil(Math.max(first.y(), last.y())));
    }

    private void renderLeft(GuiGraphics graphics, Spell value, boolean actual) {
        int cx = (LEFT_X0 + LEFT_X1) / 2;
        // 36x36 frame at y=18..55 holds a 32x32 icon (16 px icon at 2x).
        SpellIcons.draw(graphics, value, cx - 16, 21, 32);
        drawRarityBadge(graphics, value.properties().rarity(), cx + 21, 19);
        centered(graphics, value.displayName(), cx, 60, INK);
        ResourceLocation id = value.id();
        if (id != null) {
            // Registry id as the sub-title; the namespace is dropped when the full id does not fit the page.
            int room = LEFT_X1 - LEFT_X0 - 8;
            String shown = font.width(id.toString()) * 0.5f <= room ? id.toString() : id.getPath();
            fitted(graphics, Component.literal(shown), cx, 70, room, INK_SOFT, 0.5f, true);
        }
        if (value.properties().hasCharges()) fitted(graphics, SpellText.charges(value), cx, 79,
                LEFT_X1 - LEFT_X0 - 8, INK_ACCENT, 0.65f, true);

        int x = LEFT_X0 + 14;
        // Element icon in the 18x18 inset at (24, 88).
        value.properties().primaryElementKey()
                .map(key -> com.xxttcrystal.cube_tale_magic_lib.registry.ElementTypes.REGISTRY.get(key))
                .ifPresentOrElse(element -> graphics.blit(element.icon(), x + 1, 89, 0, 0, 16, 16, 16, 16),
                        () -> graphics.blit(SpellIcons.ARCANE, x + 1, 89, 0, 0, 16, 16, 16, 16));
        graphics.drawString(font, Component.translatable("spell.cube_tale_magic_lib.codex.element"), x + 22, 89, INK_SOFT, false);
        graphics.drawString(font, SpellText.element(value), x + 22, 98, INK_ACCENT, false);

        int right = LEFT_X1 - 12;
        row(graphics, "level", SpellText.level(value, bookLevel), x, right, 112,
                actual ? INK_SCALED : INK);
        row(graphics, "mode", SpellText.mode(value), x, right, 125, INK);
        row(graphics, "target", SpellText.target(value), x, right, 138, INK);
    }

    /** 11x11 badge: dark ink plate with a 1 px rim in the rarity colour and the rarity letter. */
    private void drawRarityBadge(GuiGraphics graphics, SpellRarity rarity, int x, int y) {
        int colour = 0xFF000000 | rarity.rgb();
        graphics.fill(x, y, x + 11, y + 11, colour);
        graphics.fill(x + 1, y + 1, x + 10, y + 10, 0xFF241A38);
        graphics.drawString(font, rarity.name(), x + 6 - font.width(rarity.name()) / 2, y + 2, colour, false);
    }

    private void renderRight(GuiGraphics graphics, Spell value, SpellText.Scale scale, boolean actual, SpellText.Values values) {
        int x = RIGHT_X0 + 24, right = RIGHT_X1 - 8;
        int valueColour = actual ? INK_SCALED : INK_ACCENT;
        row(graphics, "mana", SpellText.mana(value, scale, bookLevel), x, right, 20, valueColour, INK);
        row(graphics, "chant", SpellText.chant(value, scale), x, right, 35, valueColour, INK);
        row(graphics, value.properties().hasCharges() ? "recharge" : "cooldown", SpellText.cooldown(value, scale),
                x, right, 50, valueColour, INK);
        graphics.drawString(font, Component.translatable("spell.cube_tale_magic_lib.codex.interrupt"), x, 65, INK, false);
        fitted(graphics, SpellText.interrupt(value), x, 76, right - x, INK_ACCENT, 1f, false);

        drawShiftHint(graphics, (RIGHT_X0 + RIGHT_X1) / 2, 159, actual, values == SpellText.Values.FORMULA);

        DescriptionLayout layout = descriptionLayout(value, values);
        int textX = TEXT_X, textY = TEXT_Y;
        // Keep the page's side margins: wrap() can pull closing punctuation past the nominal line width.
        enableDescriptionScissor(graphics);
        graphics.pose().pushPose();
        try {
            graphics.pose().translate(textX, textY - descriptionScroll, 0);
            graphics.pose().scale(layout.scale(), layout.scale(), 1);
            int y = paragraph(graphics, layout.description(), 0, 0, layout.lineWidth(), layout.colour());
            layout.lore().ifPresent(lore -> paragraph(graphics, lore, 0, y + 4, layout.lineWidth(), INK_SOFT));
        } finally {
            graphics.pose().popPose();
            graphics.disableScissor();
        }
        if (layout.maxScroll() > 0) {
            int barX = RIGHT_X1 - 2;
            int thumbHeight = Math.max(6, TEXT_HEIGHT * TEXT_HEIGHT / layout.height());
            int thumbY = textY + (int) Math.round(descriptionScroll / layout.maxScroll() * (TEXT_HEIGHT - thumbHeight));
            graphics.fill(barX, textY, barX + 1, textY + TEXT_HEIGHT, 0x446B5A83);
            graphics.fill(barX, thumbY, barX + 1, thumbY + thumbHeight, INK_SOFT);
        }
    }

    private SpellText.Values currentView() {
        return forcedView != null ? forcedView : Screen.hasControlDown() ? SpellText.Values.FORMULA
                : Screen.hasShiftDown() ? SpellText.Values.ACTUAL : SpellText.Values.REGISTERED;
    }

    private DescriptionLayout descriptionLayout(Spell value, SpellText.Values values) {
        if (descriptionView != values || descriptionLevel != bookLevel) {
            descriptionScroll = 0;
            descriptionView = values;
            descriptionLevel = bookLevel;
        }
        var described = SpellText.description(value, values, minecraft.player, bookLevel);
        Component description = described.<Component>map(c -> c)
                .orElseGet(() -> Component.translatable("spell.cube_tale_magic_lib.codex.no_description"));
        int colour = described.isPresent() ? INK : INK_SOFT;
        Optional<Component> lore = SpellText.lore(value).map(c -> c.copy().withStyle(st -> st.withItalic(true)));
        // Preserve the existing sizes; text that still overflows at the minimum size can be scrolled in full.
        for (float textScale : new float[]{1f, 0.85f, 0.75f, 0.6f}) {
            int lineWidth = (int) (TEXT_WIDTH / textScale);
            int lines = wrap(description, lineWidth).size() + lore.map(l -> wrap(l, lineWidth).size()).orElse(0);
            int needed = Mth.ceil((lines * (font.lineHeight + 1) + (lore.isPresent() ? 4 : 0)) * textScale);
            if (needed <= TEXT_HEIGHT || textScale == 0.6f) {
                DescriptionLayout layout = new DescriptionLayout(description, colour, lore, textScale, lineWidth, needed);
                descriptionScroll = Mth.clamp(descriptionScroll, 0, layout.maxScroll());
                return layout;
            }
        }
        throw new IllegalStateException("No codex text size selected");
    }

    /** Scrolls the description only when the pointer is inside it; coordinates are relative to this page. */
    public boolean mouseScrolled(double localX, double localY, double scrollY) {
        if (scrollY != 0 && localX >= TEXT_X && localX < RIGHT_X1
                && localY >= TEXT_Y && localY < TEXT_Y + TEXT_HEIGHT) {
            DescriptionLayout layout = descriptionLayout(spell.value(), currentView());
            descriptionScroll = Mth.clamp(descriptionScroll - scrollY * (font.lineHeight + 1) * layout.scale() * 3,
                    0, layout.maxScroll());
            return true;
        }
        return false;
    }

    private void row(GuiGraphics graphics, String key, Component value, int x, int right, int y, int colour) {
        row(graphics, key, value, x, right, y, colour, INK_SOFT);
    }

    private void row(GuiGraphics graphics, String key, Component value, int x, int right, int y, int valueColour,
                     int labelColour) {
        Component label = Component.translatable("spell.cube_tale_magic_lib.codex." + key);
        graphics.drawString(font, label, x, y, labelColour, false);
        // Values that would run into the label are scaled down to the remaining width (never below 60%).
        int room = right - (x + font.width(label) + 4);
        int width = font.width(value);
        if (width <= room) {
            graphics.drawString(font, value, right - width, y, valueColour, false);
            return;
        }
        float scale = Math.max(0.6f, room / (float) width);
        graphics.pose().pushPose();
        graphics.pose().translate(right - width * scale, y + (1 - scale) * font.lineHeight / 2f, 0);
        graphics.pose().scale(scale, scale, 1);
        graphics.drawString(font, value, 0, 0, valueColour, false);
        graphics.pose().popPose();
    }

    /**
     * Footer under the right page: a small key cap reading "Shift" and what it does. While Shift is held the cap is
     * drawn pressed and lit and the text says the actual values are shown; while Ctrl is held the cap reads "Ctrl"
     * and the text says the formulas are shown.
     */
    private void drawShiftHint(GuiGraphics graphics, int cx, int y, boolean actual, boolean formula) {
        Component key = Component.translatable(formula ? "spell.cube_tale_magic_lib.codex.ctrl_key"
                : "spell.cube_tale_magic_lib.codex.shift_key");
        Component text = Component.translatable(formula ? "spell.cube_tale_magic_lib.codex.formula"
                : actual ? "spell.cube_tale_magic_lib.codex.actual" : "spell.cube_tale_magic_lib.codex.registered");
        actual = actual || formula;
        int capW = font.width(key) + 6, capH = 11, gap = 4;
        int total = capW + gap + font.width(text);
        int room = RIGHT_X1 - RIGHT_X0 - 8;
        graphics.pose().pushPose();
        if (total > room) {
            // Long translations shrink as a whole around the centre instead of running off the page.
            float scale = room / (float) total;
            graphics.pose().translate(cx, y + capH / 2f, 0);
            graphics.pose().scale(scale, scale, 1);
            graphics.pose().translate(-cx, -(y + capH / 2f), 0);
        }
        int x = cx - total / 2, press = actual ? 1 : 0;
        // Key cap: ink outline, face, and a 1 px lip under it that disappears when pressed.
        graphics.fill(x, y + press, x + capW, y + capH, INK);
        graphics.fill(x + 1, y + 1 + press, x + capW - 1, y + capH - 2, actual ? 0xFFB8A8FF : 0xFFF3E9CF);
        if (!actual) graphics.fill(x + 1, y + capH - 2, x + capW - 1, y + capH - 1, 0xFFB49F77);
        graphics.drawString(font, key, x + 3, y + 2 + press, actual ? INK_ACCENT : INK, false);
        graphics.drawString(font, text, x + capW + gap, y + 2, actual ? INK_SCALED : INK_SOFT, false);
        graphics.pose().popPose();
    }

    /** Characters that must not start a line (Chinese line-breaking rule); they are pulled up to the previous line. */
    private static final String NO_LINE_START = "。，、！？；：）」』》〉】〕…—·.,!?;:)]%";

    /**
     * Word-wrapped lines of {@code text}, with closing punctuation never starting a line. The previous line's last
     * character is pushed down to join the punctuation; when that is impossible (it is punctuation too, or the line
     * would be empty) the punctuation is pulled up instead and may overflow by a glyph.
     */
    List<String> wrap(Component text, int width) {
        List<String> lines = new java.util.ArrayList<>();
        font.getSplitter().splitLines(text, width, text.getStyle()).forEach(line -> lines.add(line.getString()));
        for (int i = 1; i < lines.size(); i++) {
            String line = lines.get(i), previous = lines.get(i - 1);
            if (line.isEmpty() || NO_LINE_START.indexOf(line.charAt(0)) < 0) continue;
            int pushed = previous.length() - 1;
            while (pushed > 0 && NO_LINE_START.indexOf(previous.charAt(pushed)) >= 0) pushed--;
            String joined = previous.substring(pushed) + line;
            if (pushed > 0 && font.width(Component.literal(joined).withStyle(text.getStyle())) <= width) {
                lines.set(i - 1, previous.substring(0, pushed));
                lines.set(i, joined);
                continue;
            }
            int moved = 0;
            while (moved < line.length() && moved < 2 && NO_LINE_START.indexOf(line.charAt(moved)) >= 0) moved++;
            lines.set(i - 1, previous + line.substring(0, moved));
            String rest = line.substring(moved);
            if (rest.isBlank()) lines.remove(i--);
            else lines.set(i, rest);
        }
        return lines;
    }

    /** Wrapped text, clipped by the description viewport. Returns the next free y. */
    private int paragraph(GuiGraphics graphics, Component text, int x, int y, int width, int colour) {
        for (String line : wrap(text, width)) {
            graphics.drawString(font, Component.literal(line).withStyle(text.getStyle()), x, y, colour, false);
            y += font.lineHeight + 1;
        }
        return y;
    }

    private void centered(GuiGraphics graphics, Component text, int cx, int y, int colour) {
        graphics.drawString(font, text, cx - font.width(text) / 2, y, colour, false);
    }

    /** Draws text at {@code scale}, shrunk further (to 50%) when wider than {@code maxWidth}; centred or left-aligned. */
    private void fitted(GuiGraphics graphics, Component text, int x, int y, int maxWidth, int colour, float scale, boolean centred) {
        float width = font.width(text) * scale;
        if (width > maxWidth) scale = Math.max(0.5f, scale * maxWidth / width);
        graphics.pose().pushPose();
        graphics.pose().translate(x, y, 0);
        graphics.pose().scale(scale, scale, 1);
        graphics.drawString(font, text, centred ? -font.width(text) / 2 : 0, 0, colour, false);
        graphics.pose().popPose();
    }

}
