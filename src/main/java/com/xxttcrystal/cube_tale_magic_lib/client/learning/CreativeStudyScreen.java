package com.xxttcrystal.cube_tale_magic_lib.client.learning;

import static com.xxttcrystal.cube_tale_magic_lib.client.learning.LearningGui.*;

import com.xxttcrystal.cube_tale_magic_lib.client.spell.SpellIcons;
import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge;
import com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.StudyNetwork;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * Creative spell study (design/learning/gui_study_mockup.png): search box (name, id, #rarity / #element / #mode),
 * a scrolling list where clicking a row learns or forgets the spell, and "learn all" / "forget all". No inventory.
 */
public class CreativeStudyScreen extends Screen {
    static final int W = 200, H = 172, ROW = 18, ROWS = 6;
    private final BlockPos pos;
    private EditBox search;
    private List<ResourceLocation> shown = List.of();
    private int left, top, scroll;

    public CreativeStudyScreen(BlockPos pos) {
        super(Component.translatable("block.cube_tale_magic_lib.creative_spell_study"));
        this.pos = pos;
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
        String previous = search == null ? "" : search.getValue();
        search = new EditBox(font, left + 10, top + 21, 180, 9, Component.translatable("spell.cube_tale_magic_lib.study.search"));
        search.setBordered(false);
        search.setTextColor(TEXT);
        search.setHint(Component.translatable("spell.cube_tale_magic_lib.study.search_hint").withColor(SOFT));
        search.setValue(previous);
        search.setResponder(text -> refilter());
        addRenderableWidget(search);
        setInitialFocus(search);
        refilter();
    }

    private void refilter() {
        String query = search.getValue();
        shown = sortedSpells().stream().filter(id -> matches(id, Spells.REGISTRY.get(id), query)).toList();
        scroll = Mth.clamp(scroll, 0, Math.max(0, shown.size() - ROWS));
    }

    public List<ResourceLocation> shown() { return shown; }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.renderBackground(g, mouseX, mouseY, partial);
        panel(g, left, top, W, H);
        inset(g, left + 7, top + 18, left + 192, top + 30, INSET);
        inset(g, left + 7, top + 34, left + 186, top + 146, INSET);
        g.fill(left + 188, top + 34, left + 193, top + 147, INSET);
        button(g, left + 7, top + 151, left + 96, top + 165, inside(mouseX, mouseY, left + 7, top + 151, left + 96, top + 165));
        button(g, left + 103, top + 151, left + 192, top + 165, inside(mouseX, mouseY, left + 103, top + 151, left + 192, top + 165));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        g.drawString(font, title, left + 7, top + 6, ACCENT, false);
        var player = minecraft.player;
        for (int row = 0; row < ROWS && scroll + row < shown.size(); row++) {
            ResourceLocation id = shown.get(scroll + row);
            var spell = Spells.REGISTRY.get(id);
            int y = top + 37 + row * ROW;
            boolean hover = inside(mouseX, mouseY, left + 8, y, left + 185, y + ROW - 1);
            if (hover) g.fill(left + 8, y, left + 186, y + ROW, 0xFF2A1F5C);
            SpellIcons.draw(g, spell, left + 10, y + 1, 16);
            g.drawString(font, spell.displayName(), left + 30, y + 5, rarityColour(spell), false);
            g.drawString(font, spell.properties().rarity().name(), left + 120, y + 5, rarityColour(spell), false);
            boolean learned = SpellKnowledge.get(player).learned().contains(id);
            Component state = Component.translatable(learned ? (hover ? "spell.cube_tale_magic_lib.study.click_forget"
                    : "spell.cube_tale_magic_lib.study.learned_state") : "spell.cube_tale_magic_lib.study.click_learn");
            g.drawString(font, state, left + 136, y + 5, learned ? (hover ? 0xFFE07070 : 0xFF7FE0A0) : ACCENT, false);
        }
        // Scrollbar thumb.
        if (shown.size() > ROWS) {
            int track = 110, thumb = Math.max(12, track * ROWS / shown.size());
            int ty = top + 35 + (track - thumb) * scroll / (shown.size() - ROWS);
            button(g, left + 188, ty, left + 192, ty + thumb, true);
        }
        g.drawCenteredString(font, Component.translatable("spell.cube_tale_magic_lib.study.learn_all"), left + 52, top + 155, 0xFFFFFFFF);
        g.drawCenteredString(font, Component.translatable("spell.cube_tale_magic_lib.study.forget_all"), left + 148, top + 155, 0xFFFFFFFF);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            for (int row = 0; row < ROWS && scroll + row < shown.size(); row++) {
                int y = top + 37 + row * ROW;
                if (inside(mx, my, left + 8, y, left + 185, y + ROW - 1)) {
                    ResourceLocation id = shown.get(scroll + row);
                    boolean learned = SpellKnowledge.get(minecraft.player).learned().contains(id);
                    send(learned ? StudyNetwork.StudyAction.FORGET : StudyNetwork.StudyAction.LEARN, Optional.of(id));
                    return true;
                }
            }
            if (inside(mx, my, left + 7, top + 151, left + 96, top + 165)) {
                send(StudyNetwork.StudyAction.LEARN_ALL, Optional.empty());
                return true;
            }
            if (inside(mx, my, left + 103, top + 151, left + 192, top + 165)) {
                send(StudyNetwork.StudyAction.FORGET_ALL, Optional.empty());
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    private void send(StudyNetwork.StudyAction action, Optional<ResourceLocation> spell) {
        StudyNetwork.send(new StudyNetwork.StudyPayload(pos, action, spell));
        minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1f));
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        scroll = Mth.clamp(scroll - (int) Math.signum(dy), 0, Math.max(0, shown.size() - ROWS));
        return true;
    }
}
