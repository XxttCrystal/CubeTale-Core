package com.xxttcrystal.cube_tale_magic_lib.client.codex;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.Spell;
import com.xxttcrystal.cube_tale_magic_lib.item.SpellText;
import com.xxttcrystal.cube_tale_magic_lib.item.SpellBookEditing;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import org.lwjgl.glfw.GLFW;

/** Item-screen lifecycle and creative level editing around the shared, complete codex page. */
public class SpellCodexScreen extends Screen {
    public static final ResourceLocation TEXTURE = SpellCodexPage.TEXTURE;
    static final int W = SpellCodexPage.WIDTH, H = SpellCodexPage.HEIGHT;
    private static final int INK_SOFT = 0xFF6B5A83;

    private final Holder<Spell> spell;
    private final int bookSlot;
    private final SpellCodexPage page;
    private int bookLevel;
    private EditBox levelInput;
    private int left, top;

    public SpellCodexScreen(Holder<Spell> spell) {
        this(spell, -1, spell.value().properties().level());
    }

    public SpellCodexScreen(Holder<Spell> spell, int bookSlot, int bookLevel) {
        super(spell.value().displayName());
        this.spell = spell;
        this.bookSlot = bookSlot;
        this.bookLevel = bookLevel;
        this.page = new SpellCodexPage(spell, bookLevel);
    }

    @Override
    protected void init() {
        left = (width - W) / 2;
        top = Math.max(2, (height - H) / 2);
        page.resetScroll();
        if (bookSlot >= 0 && minecraft.player.getAbilities().instabuild) {
            levelInput = new EditBox(font, left + 70, top + 153, 36, 12, Component.translatable("spell.cube_tale_magic_lib.codex.edit_level"));
            levelInput.setMaxLength(10);
            levelInput.setValue(Integer.toString(bookLevel));
            levelInput.setResponder(text -> levelInput.setTextColor(0xFFE8DCC8));
            addRenderableWidget(levelInput);
        }
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.BOOK_PAGE_TURN, 1.0F));
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void tick() {
        if (spell.value().characterSkill() && (minecraft.player == null
                || !com.xxttcrystal.cube_tale_magic_lib.api.spell.CharacterSkills.canUse(minecraft.player, spell.value()))) {
            onClose();
            return;
        }
        if (bookSlot < 0) return;
        var stack = minecraft.player.getInventory().getItem(bookSlot);
        if (!stack.is(ModItems.SPELL_CODEX.get()) || ModItems.spellOf(stack).filter(h -> h.value() == spell.value()).isEmpty()
                || (bookSlot != 40 && bookSlot != minecraft.player.getInventory().selected)) {
            onClose();
            return;
        }
        int updated = ModItems.spellLevel(stack);
        if (updated != bookLevel) {
            bookLevel = updated;
            page.setLevel(updated);
            if (levelInput != null) levelInput.setValue(Integer.toString(updated));
        }
        if (levelInput != null) levelInput.visible = levelInput.active = minecraft.player.getAbilities().instabuild;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (levelInput != null && levelInput.visible && levelInput.isFocused()
                && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
            try {
                String text = levelInput.getValue();
                int level = Integer.parseInt(text);
                var props = spell.value().properties();
                if (!text.matches("[0-9]+") || level < props.level() || level > props.maxLevel()) throw new NumberFormatException();
                SpellBookEditing.send(new SpellBookEditing.Payload(bookSlot, spell.unwrapKey().orElseThrow().location(), bookLevel, level));
            } catch (NumberFormatException error) {
                levelInput.setTextColor(0xFFFF5555);
            }
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        page.render(graphics, left, top);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        if (levelInput != null && levelInput.visible) {
            graphics.drawString(font, Component.translatable("spell.cube_tale_magic_lib.codex.edit_level"), left + 24, top + 155, INK_SOFT, false);
            if (levelInput.isMouseOver(mouseX, mouseY)) {
                var properties = spell.value().properties();
                graphics.renderTooltip(font, Component.translatable("spell.cube_tale_magic_lib.codex.level_hint",
                        properties.level(), properties.maxLevel()), mouseX, mouseY);
            }
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return page.mouseScrolled(mouseX - left, mouseY - top, scrollY)
                || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    /** For tests: the codex's spell. */
    public Holder<Spell> spell() { return spell; }

    /** For tests: show this view regardless of Shift / Ctrl (null follows the keys). */
    public void forceView(@javax.annotation.Nullable SpellText.Values view) { page.forceView(view); }
}
