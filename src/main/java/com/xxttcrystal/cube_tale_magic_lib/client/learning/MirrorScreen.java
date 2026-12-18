package com.xxttcrystal.cube_tale_magic_lib.client.learning;

import static com.xxttcrystal.cube_tale_magic_lib.client.learning.LearningGui.*;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.Spell;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellRarity;
import com.xxttcrystal.cube_tale_magic_lib.client.spell.SpellIcons;
import com.xxttcrystal.cube_tale_magic_lib.item.SpellItemTooltips;
import com.xxttcrystal.cube_tale_magic_lib.item.SpellText;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModItems;
import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import com.xxttcrystal.cube_tale_magic_lib.spell.SpellSlots;
import com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge;
import com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.StudyAccess;
import com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.StudyNetwork;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import org.lwjgl.glfw.GLFW;

/**
 * Magic mirror loadout (design/learning/gui_mirror_mockup.png). Left: learned spells (search, rarity toggles E..S,
 * element cycle). Top right: the spell bar's slots; the selected slot is outlined. Bottom right: the hovered (else
 * selected) spell's description. Left click a learned spell puts it into the selected slot; left click a slot selects
 * it; right click a slot clears it. Forgotten spells stay in their slot and are drawn locked. No inventory.
 */
public class MirrorScreen extends Screen {
    static final int W = 300, H = 184, COLS = 7, ROWS = 7, CELL = 20, SLOT_COLS = 7;
    private static final int MAX_SLOT_ROWS = 5, SLOT_ROW_HEIGHT = 19, LINE_HEIGHT = 10;
    private static final String[] ELEMENTS = {"", "metal", "wood", "water", "fire", "earth", "wind", "lightning", "light", "dark"};
    private final StudyAccess access;
    private final Set<SpellRarity> rarities = EnumSet.allOf(SpellRarity.class);
    private int element;
    private EditBox search;
    private EditBox levelInput;
    @Nullable
    private ResourceLocation editingSpell;
    private int syncedLevel = -1;
    private List<ResourceLocation> shown = List.of();
    private int left, top, scroll, slotScroll, descriptionScroll;
    private int panelHeight = H, visibleSlotRows = 1, learnedRows = ROWS;
    @Nullable
    private ResourceLocation descriptionSpell;

    public MirrorScreen(BlockPos pos) {
        this(new StudyAccess.AtBlock(pos));
    }

    public MirrorScreen(InteractionHand hand) {
        this(new StudyAccess.Held(hand));
    }

    private MirrorScreen(StudyAccess access) {
        super(Component.translatable(access instanceof StudyAccess.Held
                ? "item.cube_tale_magic_lib.handheld_magic_mirror" : "block.cube_tale_magic_lib.magic_mirror"));
        this.access = access;
    }

    @Override
    protected void init() {
        updateLayout();
        String previous = search == null ? "" : search.getValue();
        search = new EditBox(font, left + 11, top + 22, 112, 9, Component.translatable("spell.cube_tale_magic_lib.study.search"));
        search.setBordered(false);
        search.setTextColor(TEXT);
        search.setHint(Component.translatable("spell.cube_tale_magic_lib.mirror.search_hint").withColor(SOFT));
        search.setValue(previous);
        search.setResponder(t -> refilter());
        addRenderableWidget(search);
        levelInput = new EditBox(font, left + 225, levelY() - 2, 62, 14,
                Component.translatable("spell.cube_tale_magic_lib.mirror.level"));
        levelInput.setMaxLength(10);
        levelInput.setFilter(value -> value.matches("[0-9]*"));
        levelInput.setResponder(value -> validateLevelInput());
        addRenderableWidget(levelInput);
        editingSpell = null;
        syncedLevel = -1;
        syncLevelInput();
        refilter();
    }

    @Override
    public void tick() {
        super.tick();
        if (access instanceof StudyAccess.Held held && (minecraft.player == null
                || !minecraft.player.getItemInHand(held.hand()).is(ModItems.HANDHELD_MAGIC_MIRROR.get()))) {
            onClose();
            return;
        }
        syncLevelInput();
    }

    private void updateLayout() {
        left = (width - W) / 2;
        visibleSlotRows = Math.min(MAX_SLOT_ROWS, slotRows());
        panelHeight = Math.min(H + (visibleSlotRows - 1) * SLOT_ROW_HEIGHT, Math.min(228, Math.max(1, height - 12)));
        // Keep room for the level editor, a readable description viewport and the footer on short windows.
        visibleSlotRows = Math.min(visibleSlotRows, Math.max(1, (panelHeight - 128) / SLOT_ROW_HEIGHT));
        top = (height - panelHeight) / 2;
        learnedRows = Math.min(5, Math.max(1, (panelHeight - 76) / 18 + 1));
        slotScroll = Mth.clamp(slotScroll, 0, maxSlotScroll());
        scroll = Mth.clamp(scroll, 0, maxScroll());
        if (search != null) search.setY(top + 22);
    }

    private int slotRows() { return Math.max(1, (slotCount() + SLOT_COLS - 1) / SLOT_COLS); }

    private int maxSlotScroll() { return Math.max(0, slotRows() - visibleSlotRows); }

    private int levelY() { return top + 31 + visibleSlotRows * SLOT_ROW_HEIGHT; }

    private int descriptionY() {
        return levelY() + (editingSpell == null ? 0 : levelInput.isFocused() ? 29 : 15);
    }

    private boolean hasSelectedSpell() {
        int count = slotCount();
        SpellSlots slots = SpellSlots.get(minecraft.player);
        return count > 0 && slots.spell(slots.selected(count)).filter(Spells::isPublic).isPresent();
    }

    private int footerY() { return top + panelHeight - 17; }

    private int descriptionBottom() {
        return Math.max(descriptionY(), hasSelectedSpell() ? footerY() - 2 : top + panelHeight - 10);
    }

    private int visibleDescriptionLines() { return (descriptionBottom() - descriptionY()) / LINE_HEIGHT; }

    private void syncLevelInput() {
        updateLayout();
        SpellSlots slots = SpellSlots.get(minecraft.player);
        ResourceLocation selected = slotCount() == 0 ? null : slots.spell(slots.selected(slotCount())).filter(Spells::isPublic)
                .filter(id -> Spells.REGISTRY.containsKey(id) && SpellKnowledge.knows(minecraft.player, id)).orElse(null);
        boolean changed = !java.util.Objects.equals(editingSpell, selected);
        if (changed && levelInput.isFocused()) setFocused(null);
        editingSpell = selected;
        levelInput.visible = selected != null;
        levelInput.active = selected != null;
        levelInput.setY(levelY() - 2);
        if (selected == null) {
            syncedLevel = -1;
            return;
        }
        int current = SpellKnowledge.level(minecraft.player, Spells.REGISTRY.get(selected));
        if (changed || (!levelInput.isFocused() && current != syncedLevel)) levelInput.setValue(Integer.toString(current));
        syncedLevel = current;
        validateLevelInput();
    }

    private boolean validLevelInput() {
        Spell spell = editingSpell == null ? null : Spells.REGISTRY.get(editingSpell);
        if (spell == null) return false;
        try {
            int value = Integer.parseInt(levelInput.getValue());
            return value >= spell.properties().level() && value <= SpellKnowledge.maxUsableLevel(minecraft.player, spell);
        } catch (NumberFormatException exception) {
            return false;
        }
    }

    private void validateLevelInput() {
        if (levelInput != null) levelInput.setTextColor(validLevelInput() ? TEXT : 0xFF7979);
    }

    private void submitLevel() {
        Spell spell = editingSpell == null ? null : Spells.REGISTRY.get(editingSpell);
        if (spell == null) return;
        if (!validLevelInput()) {
            minecraft.player.displayClientMessage(Component.translatable("spell.cube_tale_magic_lib.mirror.invalid_level",
                    spell.properties().level(), SpellKnowledge.maxUsableLevel(minecraft.player, spell)), true);
            return;
        }
        StudyNetwork.send(new StudyNetwork.SetLevelPayload(access, editingSpell, Integer.parseInt(levelInput.getValue())));
        minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1f));
    }

    private void refilter() {
        String query = search == null ? "" : search.getValue();
        shown = sortedSpells().stream()
                .filter(id -> SpellKnowledge.knows(minecraft.player, id))
                .filter(id -> {
                    Spell spell = Spells.REGISTRY.get(id);
                    if (!rarities.contains(spell.properties().rarity())) return false;
                    if (element > 0 && spell.properties().primaryElementKey()
                            .map(k -> !k.location().getPath().equals(ELEMENTS[element])).orElse(true)) return false;
                    return matches(id, spell, query);
                }).toList();
        scroll = Mth.clamp(scroll, 0, maxScroll());
    }

    private int maxScroll() { return Math.max(0, (shown.size() + COLS - 1) / COLS - learnedRows); }

    public List<ResourceLocation> shown() { return shown; }

    @Override
    public boolean isPauseScreen() { return false; }

    // ---------------------------------------------------------------- layout

    private int slotCount() { return SpellSlots.count(minecraft.player); }

    /** 18 px slots at an 18 px pitch: 7 per row fit the 136 px panel without overlapping. */
    private int slotX(int i) { return left + 160 + (i % SLOT_COLS) * 18; }

    private int slotY(int i) { return top + 22 + (i / SLOT_COLS - slotScroll) * SLOT_ROW_HEIGHT; }

    private int cellX(int i) { return left + 10 + (i % COLS) * 17; }

    private int cellY(int i) { return top + 52 + (i / COLS) * 18; }

    @Nullable
    private ResourceLocation hoveredLearned(double mx, double my) {
        for (int i = 0; i < COLS * learnedRows; i++) {
            int index = scroll * COLS + i;
            if (index >= shown.size()) break;
            if (inside(mx, my, cellX(i), cellY(i), cellX(i) + 16, cellY(i) + 16)) return shown.get(index);
        }
        return null;
    }

    private int hoveredSlot(double mx, double my) {
        for (int i = slotScroll * SLOT_COLS; i < Math.min(slotCount(), (slotScroll + visibleSlotRows) * SLOT_COLS); i++)
            if (inside(mx, my, slotX(i), slotY(i), slotX(i) + 17, slotY(i) + 17)) return i;
        return -1;
    }

    @Nullable
    private ResourceLocation describedSpell(double mx, double my) {
        ResourceLocation learned = hoveredLearned(mx, my);
        if (learned != null) return learned;
        int slot = hoveredSlot(mx, my);
        SpellSlots slots = SpellSlots.get(minecraft.player);
        return slots.spell(slot >= 0 ? slot : slots.selected(slotCount())).filter(Spells::isPublic).orElse(null);
    }

    private List<FormattedCharSequence> descriptionLines(double mx, double my) {
        ResourceLocation id = describedSpell(mx, my);
        if (!java.util.Objects.equals(descriptionSpell, id)) {
            descriptionSpell = id;
            descriptionScroll = 0;
        }
        Spell spell = id == null ? null : Spells.REGISTRY.get(id);
        List<Component> lines;
        if (spell == null) lines = List.of();
        else if (SpellKnowledge.knows(minecraft.player, spell))
            lines = SpellItemTooltips.spellLines(spell, SpellText.Scale.of(minecraft.player));
        else {
            lines = new java.util.ArrayList<>();
            lines.add(Component.translatable("spell.cube_tale_magic_lib.unreadable")
                    .withStyle(net.minecraft.ChatFormatting.RED, net.minecraft.ChatFormatting.BOLD));
            lines.addAll(LockedVisuals.unreadableLines(5));
        }
        List<FormattedCharSequence> wrapped = lines.stream().flatMap(line -> font.split(line, 124).stream()).toList();
        descriptionScroll = Mth.clamp(descriptionScroll, 0, Math.max(0, wrapped.size() - visibleDescriptionLines()));
        return wrapped;
    }

    /** Shrink horizontally while preserving line height, so long names and translations stay within their panel. */
    private void fittedText(GuiGraphics g, Component text, int x, int y, int availableWidth, int colour) {
        float scale = Math.min(1f, (float) availableWidth / Math.max(1, font.width(text)));
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, 1, 1);
        g.drawString(font, text, 0, 0, colour, false);
        g.pose().popPose();
    }

    private void hintPair(GuiGraphics graphics, Component leftHint, Component rightHint, int y) {
        int start = left + 160, end = left + 288;
        int leftWidth = font.width(leftHint), rightWidth = font.width(rightHint);
        float scale = Math.min(1f, (end - start - 6f) / Math.max(1, leftWidth + rightWidth));
        int leftSpace = Mth.floor(leftWidth * scale), rightSpace = Mth.floor(rightWidth * scale);
        fittedText(graphics, leftHint, start, y, leftSpace, SOFT);
        fittedText(graphics, rightHint, end - rightSpace, y, rightSpace, SOFT);
    }

    private static void scrollBar(GuiGraphics g, int x, int y, int height, int offset, int maximum, int visible) {
        if (maximum <= 0 || height <= 0) return;
        g.fill(x, y, x + 2, y + height, 0xFF30203D);
        int thumb = Math.max(7, height * visible / (maximum + visible));
        int start = y + (height - thumb) * offset / maximum;
        g.fill(x, start, x + 2, start + thumb, ACCENT);
    }

    // ---------------------------------------------------------------- render

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.renderBackground(g, mouseX, mouseY, partial);
        panel(g, left, top, W, panelHeight);
        inset(g, left + 7, top + 19, left + 124, top + 32, INSET);
        inset(g, left + 7, top + 49, left + 134, top + panelHeight - 8, INSET);
        inset(g, left + 156, top + 19, left + 292, top + 22 + visibleSlotRows * SLOT_ROW_HEIGHT, INSET);
        inset(g, left + 156, levelY() - 3, left + 292, top + panelHeight - 8, 0xFF100018);
        // Rarity toggles and the element cycle button.
        SpellRarity[] all = SpellRarity.values();
        for (int i = 0; i < all.length; i++) {
            int x = left + 7 + i * 17;
            button(g, x, top + 36, x + 15, top + 46, rarities.contains(all[i]));
        }
        button(g, left + 110, top + 36, left + 150, top + 46, element > 0);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        var player = minecraft.player;
        SpellSlots slots = SpellSlots.get(player);
        int count = slotCount(), selected = slots.selected(count);
        fittedText(g, title, left + 7, top + 7, 142, ACCENT);
        int used = (int) java.util.stream.IntStream.range(0, count).filter(i -> slots.spell(i).filter(Spells::isPublic).isPresent()).count();
        fittedText(g, Component.translatable("spell.cube_tale_magic_lib.mirror.equipped", used, count), left + 158, top + 7, 130, ACCENT);

        SpellRarity[] all = SpellRarity.values();
        for (int i = 0; i < all.length; i++)
            g.drawCenteredString(font, all[i].name(), left + 15 + i * 17, top + 38, 0xFF000000 | all[i].rgb());
        Component elementLabel = element == 0 ? Component.translatable("spell.cube_tale_magic_lib.mirror.all_elements")
                : Component.translatable("element.cube_tale_magic_lib." + ELEMENTS[element]);
        int elementWidth = Math.min(36, font.width(elementLabel));
        fittedText(g, elementLabel, left + 130 - elementWidth / 2, top + 38, 36, 0xFFFFFFFF);

        // Learned spells.
        for (int i = 0; i < COLS * learnedRows; i++) {
            int index = scroll * COLS + i;
            slot(g, cellX(i) - 1, cellY(i) - 1, false);
            if (index >= shown.size()) continue;
            Spell spell = Spells.REGISTRY.get(shown.get(index));
            SpellIcons.draw(g, spell, cellX(i), cellY(i), 16);
            g.fill(cellX(i) + 13, cellY(i) - 1, cellX(i) + 16, cellY(i) + 2, rarityColour(spell));
        }
        scrollBar(g, left + 131, top + 52, learnedRows * 18 - 2, scroll, maxScroll(), learnedRows);
        // Equipped slots.
        g.enableScissor(left + 158, top + 21, left + 287, top + 22 + visibleSlotRows * SLOT_ROW_HEIGHT);
        for (int i = slotScroll * SLOT_COLS; i < Math.min(count, (slotScroll + visibleSlotRows) * SLOT_COLS); i++) {
            slot(g, slotX(i), slotY(i), i == selected);
            var spell = slots.spell(i).filter(Spells::isPublic).map(Spells.REGISTRY::get);
            if (spell.isEmpty()) continue;
            SpellIcons.draw(g, spell.get(), slotX(i) + 1, slotY(i) + 1, 16);
            if (!SpellKnowledge.knows(player, spell.get())) LockedVisuals.drawLock(g, slotX(i) + 1, slotY(i) + 1, 16);
        }
        g.disableScissor();
        scrollBar(g, left + 288, top + 22, visibleSlotRows * SLOT_ROW_HEIGHT - 2, slotScroll, maxSlotScroll(), visibleSlotRows);
        // Description of the hovered or selected spell.
        int y = levelY();
        if (editingSpell != null) {
            Spell edited = Spells.REGISTRY.get(editingSpell);
            fittedText(g, Component.translatable("spell.cube_tale_magic_lib.mirror.level"), left + 160, y + 1, 60, TEXT);
            if (levelInput.isFocused()) hintPair(g,
                    Component.translatable("spell.cube_tale_magic_lib.mirror.level_range", edited.properties().level(),
                            SpellKnowledge.maxUsableLevel(player, edited)),
                    Component.translatable("spell.cube_tale_magic_lib.mirror.level_save"), y + 15);
        }
        List<FormattedCharSequence> lines = descriptionLines(mouseX, mouseY);
        g.enableScissor(left + 160, descriptionY(), left + 287, descriptionBottom());
        for (int i = 0; i < visibleDescriptionLines() && descriptionScroll + i < lines.size(); i++)
            g.drawString(font, lines.get(descriptionScroll + i), left + 160, descriptionY() + i * LINE_HEIGHT, TEXT, false);
        g.disableScissor();
        scrollBar(g, left + 288, descriptionY(), descriptionBottom() - descriptionY(), descriptionScroll,
                Math.max(0, lines.size() - visibleDescriptionLines()), visibleDescriptionLines());
        if (hasSelectedSpell()) hintPair(g, Component.translatable("spell.cube_tale_magic_lib.mirror.help_equip"),
                Component.translatable("spell.cube_tale_magic_lib.mirror.help_unequip"), footerY());
    }

    // ---------------------------------------------------------------- input

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (levelInput.visible && levelInput.isMouseOver(mx, my)) return super.mouseClicked(mx, my, button);
        levelInput.setFocused(false);
        int count = slotCount();
        int selected = SpellSlots.get(minecraft.player).selected(count);
        ResourceLocation learned = hoveredLearned(mx, my);
        if (learned != null && button == 0 && count > 0) {
            send(StudyNetwork.LoadoutAction.EQUIP, selected, Optional.of(learned));
            return true;
        }
        int slot = hoveredSlot(mx, my);
        if (slot >= 0) {
            send(button == 1 ? StudyNetwork.LoadoutAction.UNEQUIP : StudyNetwork.LoadoutAction.SELECT, slot, Optional.empty());
            return true;
        }
        SpellRarity[] all = SpellRarity.values();
        for (int i = 0; i < all.length; i++) {
            int x = left + 7 + i * 17;
            if (inside(mx, my, x, top + 36, x + 15, top + 46)) {
                if (!rarities.remove(all[i])) rarities.add(all[i]);
                refilter();
                return true;
            }
        }
        if (inside(mx, my, left + 110, top + 36, left + 150, top + 46)) {
            element = Math.floorMod(element + (button == 1 ? -1 : 1), ELEMENTS.length);
            refilter();
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (levelInput.isFocused() && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
            submitLevel();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    private void send(StudyNetwork.LoadoutAction action, int slot, Optional<ResourceLocation> spell) {
        StudyNetwork.send(new StudyNetwork.LoadoutPayload(access, action, slot, spell));
        minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1f));
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        int direction = (int) Math.signum(dy);
        if (direction == 0) return super.mouseScrolled(mx, my, dx, dy);
        if (inside(mx, my, left + 156, top + 19, left + 292, top + 22 + visibleSlotRows * SLOT_ROW_HEIGHT)) {
            slotScroll = Mth.clamp(slotScroll - direction, 0, maxSlotScroll());
            return true;
        }
        if (inside(mx, my, left + 156, descriptionY(), left + 292, descriptionBottom())) {
            List<FormattedCharSequence> lines = descriptionLines(mx, my);
            descriptionScroll = Mth.clamp(descriptionScroll - direction, 0, Math.max(0, lines.size() - visibleDescriptionLines()));
            return true;
        }
        if (inside(mx, my, left + 7, top + 49, left + 134, top + panelHeight - 8)) {
            scroll = Mth.clamp(scroll - direction, 0, maxScroll());
            return true;
        }
        return super.mouseScrolled(mx, my, dx, dy);
    }
}
