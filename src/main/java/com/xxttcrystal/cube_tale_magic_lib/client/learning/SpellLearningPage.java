package com.xxttcrystal.cube_tale_magic_lib.client.learning;

import static com.xxttcrystal.cube_tale_magic_lib.client.learning.LearningGui.*;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.Spell;
import com.xxttcrystal.cube_tale_magic_lib.client.spell.SpellIcons;
import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellStudy;
import com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellStudyData;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * Read-only, embeddable observatory page. All static study conditions are visible, independently of the viewer's
 * knowledge or paid observations. This page never learns, reveals, or sends requests; its host handles navigation.
 */
public final class SpellLearningPage {
    public static final int WIDTH = 256, HEIGHT = 180;
    private static final int BODY_X = 12, BODY_Y = 82, BODY_WIDTH = 224, BODY_HEIGHT = 78;
    private static final int LINE_HEIGHT = 11;
    private static final int[] PREVIEW_X = {23, 68, 166, 211};
    private static final String KEY = "spell.cube_tale_magic_lib.jei.";
    private final Holder<Spell> spell;
    private final ResourceLocation id;
    private double scroll;

    private record Row(int x, int y, List<FormattedCharSequence> lines, int colour,
                       @Nullable ResourceLocation parent, int height) {}
    private record Layout(List<Row> rows, int height) {
        int maxScroll() { return Math.max(0, height - BODY_HEIGHT); }
    }

    public SpellLearningPage(Holder<Spell> spell) {
        this.spell = spell;
        this.id = spell.unwrapKey().orElseThrow().location();
    }

    /** Mouse coordinates are relative to the page, including when the graphics pose is translated by its host. */
    public void render(GuiGraphics graphics, int x, int y, double localMouseX, double localMouseY) {
        Font font = Minecraft.getInstance().font;
        panel(graphics, x, y, WIDTH, HEIGHT);
        Component name = spell.value().displayName();
        graphics.drawString(font, font.plainSubstrByWidth(name.getString(), WIDTH - 20), x + 10, y + 8,
                rarityColour(spell.value()), false);
        drawChart(graphics, x, y, localMouseX, localMouseY);
        inset(graphics, x + 7, y + 77, x + 248, y + 164, INSET);

        Layout layout = layout();
        scroll = Mth.clamp(scroll, 0, layout.maxScroll());
        // GuiGraphics scissor bounds use screen coordinates, so transform them before clipping an embedded page.
        enableLocalScissor(graphics, x + BODY_X, y + BODY_Y, x + BODY_X + BODY_WIDTH, y + BODY_Y + BODY_HEIGHT);
        try {
            for (Row row : layout.rows()) {
                int rowY = y + BODY_Y + row.y() - (int) scroll;
                if (rowY + row.height() <= y + BODY_Y || rowY >= y + BODY_Y + BODY_HEIGHT) continue;
                int rowX = x + BODY_X + row.x();
                boolean navigable = row.parent() != null && Spells.REGISTRY.containsKey(row.parent());
                boolean hover = navigable && inside(localMouseX, localMouseY, BODY_X, Math.max(BODY_Y, rowY - y),
                        BODY_X + BODY_WIDTH - 1, Math.min(BODY_Y + BODY_HEIGHT - 1, rowY - y + row.height() - 1));
                if (row.parent() != null) {
                    if (hover) graphics.fill(x + BODY_X, rowY, x + BODY_X + BODY_WIDTH, rowY + row.height(), M);
                    slot(graphics, rowX, rowY + 1, hover);
                    Spell parent = Spells.REGISTRY.get(row.parent());
                    if (parent != null) SpellIcons.draw(graphics, parent, rowX + 1, rowY + 2, 16);
                    else graphics.drawString(font, "?", rowX + 6, rowY + 5, SOFT, false);
                    rowX += 24;
                }
                int lineY = rowY + (row.parent() == null ? 0 : 3);
                for (FormattedCharSequence line : row.lines()) {
                    int colour = hover ? 0xFFFFFFFF : row.colour();
                    graphics.drawString(font, line, rowX, lineY, colour, false);
                    if (navigable) graphics.fill(rowX, lineY + 9, rowX + font.width(line), lineY + 10,
                            hover ? 0xFFFFFFFF : (colour & 0x00FFFFFF) | 0x90000000);
                    lineY += LINE_HEIGHT;
                }
            }
        } finally {
            graphics.disableScissor();
        }
        if (layout.maxScroll() > 0) {
            int thumbHeight = Math.max(8, BODY_HEIGHT * BODY_HEIGHT / layout.height());
            int thumbY = y + BODY_Y + (int) Math.round(scroll * (BODY_HEIGHT - thumbHeight) / layout.maxScroll());
            graphics.fill(x + 242, y + BODY_Y, x + 245, y + BODY_Y + BODY_HEIGHT, O);
            graphics.fill(x + 242, thumbY, x + 245, thumbY + thumbHeight, ACCENT);
        }
        Component hint = Component.translatable(KEY + "learning_hint");
        float hintScale = Math.min(1, (WIDTH - 20f) / Math.max(1, font.width(hint)));
        graphics.pose().pushPose();
        graphics.pose().translate(x + 10, y + 168, 0);
        graphics.pose().scale(hintScale, hintScale, 1);
        graphics.drawString(font, hint, 0, 0, ACCENT, false);
        graphics.pose().popPose();
    }

    /** Scrolls the complete text and prerequisite list without shrinking the normal GUI font. */
    public boolean mouseScrolled(double localX, double localY, double scrollY) {
        if (!inside(localX, localY, 7, 77, 248, 164) || !Double.isFinite(scrollY) || scrollY == 0) return false;
        Layout layout = layout();
        if (layout.maxScroll() == 0) return false;
        scroll = Mth.clamp(scroll - scrollY * LINE_HEIGHT * 3, 0, layout.maxScroll());
        return true;
    }

    /** Returns a registered prerequisite under the pointer; the host can open that spell's learning page. */
    public Optional<ResourceLocation> parentAt(double localX, double localY) {
        List<ResourceLocation> parents = parents();
        for (int i = 0; i < Math.min(parents.size(), PREVIEW_X.length); i++) {
            if (inside(localX, localY, PREVIEW_X[i], 36, PREVIEW_X[i] + 19, 55)
                    && Spells.REGISTRY.containsKey(parents.get(i))) return Optional.of(parents.get(i));
        }
        if (!inside(localX, localY, BODY_X, BODY_Y, BODY_X + BODY_WIDTH - 1, BODY_Y + BODY_HEIGHT - 1))
            return Optional.empty();
        Layout layout = layout();
        scroll = Mth.clamp(scroll, 0, layout.maxScroll());
        double contentY = localY - BODY_Y + (int) scroll;
        return layout.rows().stream().filter(row -> row.parent() != null)
                .filter(row -> contentY >= row.y() && contentY < row.y() + row.height())
                .map(Row::parent).filter(Spells.REGISTRY::containsKey).findFirst();
    }

    private List<ResourceLocation> parents() {
        return SpellStudy.client().entry(id).map(SpellStudyData.Entry::parents).orElse(List.of());
    }

    private void drawChart(GuiGraphics graphics, int x, int y, double mouseX, double mouseY) {
        inset(graphics, x + 7, y + 22, x + 248, y + 69, INSET);
        StarfieldRenderer.draw(graphics, x + 8, y + 23, x + 248, y + 69, 0, 0);
        List<ResourceLocation> parents = parents();
        for (int i = 0; i < Math.min(parents.size(), PREVIEW_X.length); i++) {
            int px = PREVIEW_X[i];
            StarfieldRenderer.link(graphics, x + px + 10, y + 46, x + 128, y + 46, H);
        }
        for (int i = 0; i < Math.min(parents.size(), PREVIEW_X.length); i++) {
            int px = PREVIEW_X[i];
            Spell parent = Spells.REGISTRY.get(parents.get(i));
            boolean hover = parent != null && inside(mouseX, mouseY, px, 36, px + 19, 55);
            graphics.fill(x + px, y + 36, x + px + 20, y + 56, hover ? W : H);
            graphics.fill(x + px + 1, y + 37, x + px + 19, y + 55, INSET);
            if (parent != null) SpellIcons.draw(graphics, parent, x + px + 2, y + 38, 16);
        }
        graphics.fill(x + 114, y + 32, x + 142, y + 60, rarityColour(spell.value()));
        graphics.fill(x + 115, y + 33, x + 141, y + 59, INSET);
        SpellIcons.draw(graphics, spell.value(), x + 116, y + 34, 24);
        if (parents.size() > PREVIEW_X.length) graphics.drawString(Minecraft.getInstance().font,
                "+" + (parents.size() - PREVIEW_X.length), x + 226, y + 58, ACCENT, false);
    }

    /** Rebuilt from the latest synced data and current language, including after a data-pack reload. */
    private Layout layout() {
        Builder builder = new Builder();
        Font font = Minecraft.getInstance().font;
        if (font.width(spell.value().displayName()) > WIDTH - 20) builder.paragraph(spell.value().displayName(), TEXT);
        SpellStudyData.Entry entry = SpellStudy.client().entry(id).orElse(null);
        if (entry == null) {
            builder.paragraph(text("no_study_entry"), TEXT);
        } else {
            if (entry.autoLearn()) builder.paragraph(text("starter"), 0xFF7FE0A0);
            builder.heading(text("prerequisites"));
            if (entry.parents().isEmpty()) builder.paragraph(text("no_prerequisites"), TEXT);
            else entry.parents().forEach(builder::parent);
            builder.heading(Component.translatable("spell.cube_tale_magic_lib.observatory.conditions"));
            if (entry.requirement().isEmpty()) {
                builder.paragraph(Component.translatable("spell.cube_tale_magic_lib.observatory.no_condition"), TEXT);
            } else {
                var method = SpellStudy.clientMethods().get(id);
                if (method == null) builder.paragraph(text("conditions_pending"), TEXT);
                else if (!method.advancementPresent())
                    builder.paragraph(Component.translatable(KEY + "missing_requirement", entry.requirement().get().toString()),
                            0xFFF09898);
                else if (method.requirements().isEmpty()) builder.paragraph(text("empty_requirements"), TEXT);
                else {
                    if (method.requirements().stream().anyMatch(group -> group.size() > 1))
                        builder.paragraph(text("all_groups"), ACCENT);
                    for (List<String> group : method.requirements()) {
                        if (group.isEmpty()) builder.paragraph(text("empty_group"), 0xFFF09898);
                        else {
                            if (group.size() > 1) builder.paragraph(text("any_of"), ACCENT);
                            for (String criterion : group) {
                                String key = "spell_study." + id.getNamespace() + "." + id.getPath() + ".criterion." + criterion;
                                Component label = Component.literal("• ")
                                        .append(Component.translatableWithFallback(key, criterion));
                                builder.paragraph(label, TEXT, group.size() > 1 ? 8 : 0);
                            }
                        }
                    }
                }
            }
            builder.heading(text("first_learning"));
            builder.paragraph(text("lectern"), TEXT);
        }
        builder.heading(text("other_learning"));
        builder.paragraph(text("enchanted_core"), TEXT);
        builder.paragraph(text("book_upgrade"), TEXT);
        builder.paragraph(text("creative_learning"), TEXT);
        return new Layout(List.copyOf(builder.rows), builder.y);
    }

    private static Component text(String key) { return Component.translatable(KEY + key); }

    private static final class Builder {
        private final Font font = Minecraft.getInstance().font;
        private final List<Row> rows = new ArrayList<>();
        private int y;

        void heading(Component text) {
            if (y > 0) y += 4;
            paragraph(text, ACCENT);
        }

        void paragraph(Component text, int colour) { paragraph(text, colour, 0); }

        void paragraph(Component text, int colour, int indent) {
            List<FormattedCharSequence> lines = font.split(text, BODY_WIDTH - indent);
            int height = lines.size() * LINE_HEIGHT;
            rows.add(new Row(indent, y, lines, colour, null, height));
            y += height + 3;
        }

        void parent(ResourceLocation id) {
            Spell parent = Spells.REGISTRY.get(id);
            Component name = parent == null ? Component.literal(id.toString()) : parent.displayName();
            List<FormattedCharSequence> lines = font.split(name, BODY_WIDTH - 24);
            int height = Math.max(20, lines.size() * LINE_HEIGHT + 5);
            rows.add(new Row(0, y, lines, parent == null ? ACCENT : rarityColour(parent), id, height));
            y += height + 2;
        }
    }

    private static void enableLocalScissor(GuiGraphics graphics, int x0, int y0, int x1, int y1) {
        var pose = graphics.pose().last().pose();
        Vector3f start = pose.transformPosition(new Vector3f(x0, y0, 0));
        Vector3f end = pose.transformPosition(new Vector3f(x1, y1, 0));
        graphics.enableScissor((int) Math.floor(Math.min(start.x, end.x)), (int) Math.floor(Math.min(start.y, end.y)),
                (int) Math.ceil(Math.max(start.x, end.x)), (int) Math.ceil(Math.max(start.y, end.y)));
    }
}
