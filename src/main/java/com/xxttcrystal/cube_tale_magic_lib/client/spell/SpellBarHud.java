package com.xxttcrystal.cube_tale_magic_lib.client.spell;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.Spell;
import com.xxttcrystal.cube_tale_magic_lib.item.SpellText;
import com.xxttcrystal.cube_tale_magic_lib.mana.Mana;
import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import com.xxttcrystal.cube_tale_magic_lib.spell.SpellPipeline;
import com.xxttcrystal.cube_tale_magic_lib.spell.ActiveSpellSlots;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * Spell bar at the bottom left, assembled from the tiles exported by design/spellbar/render_spellbar.py:
 * left end, cap, one full-height 20 px cell per equipped spell, cap, right end, with the pediment centred on top.
 * Only equipped slots are drawn; with nothing equipped the bar is hidden. Blue-purple energy flows through the bands
 * and mullions (spell_gui program). Selected slot: pixel ring with a soft breathing glow and a spark running around it.
 * Cooldowns: violet sheet from the bottom; a cooldown that runs out flashes the cell twice. Low mana: dark violet icon.
 */
@EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT)
public final class SpellBarHud {
    // Geometry of design/spellbar/render_spellbar.py.
    private static final int CELL = 20, END = 4, CAP = 1, HEIGHT = 39;
    private static final int CORNICE_Y = 6, BODY_Y = 11, SILL_Y = 33, BRACKET_Y = 36, ICON_X = 2, ICON_Y = BODY_Y + 3;
    /**
     * The bar sits on the hotbar row, just left of the hotbar (and its off-hand slot or attack indicator when those
     * are drawn on that side), inside the bottom 40 GUI pixels that the chat never covers (user feedback 2026-10-24;
     * earlier it was raised above the hotbar row at the left edge). When the left side is too narrow it moves to the
     * right of the hotbar; only when neither side fits does it fall back to the old spot above the hotbar row.
     */
    static final int MARGIN_X = 6, MARGIN_BOTTOM = 40, HOTBAR_GAP = 4, LEFT_SLOT = 29;
    /** Icon tint while the caster lacks the mana; darkened on user request 2026-10-24 (was 0.62, 0.52, 0.78). */
    private static final float[] LOW_MANA_TINT = {0.36f, 0.30f, 0.48f};

    private SpellBarHud() {}

    private static ResourceLocation sprite(String name) {
        return ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "hud/spell_bar/" + name);
    }

    @SubscribeEvent
    public static void layers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.HOTBAR, ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "spell_bar"),
                SpellBarHud::render);
    }

    /** Slot indices (within {@code spell_slots}) that hold a spell, in bar order. Empty slots are not drawn. */
    public static List<Integer> visibleSlots(Player player) {
        return ActiveSpellSlots.visible(player);
    }

    /** Spell ids currently shown in the bar. */
    public static List<ResourceLocation> equipped(Player player) {
        return visibleSlots(player).stream().map(slot -> ActiveSpellSlots.entry(player, slot).orElseThrow().spell()).toList();
    }

    /** Assembled width for a number of shown cells; always even so the pediment sits on the exact centre. */
    public static int width(int cells) { return cells * CELL + 2 * (END + CAP); }

    public static int height() { return HEIGHT; }

    /** Top-left of the assembled bar on screen for {@code cells} shown spells. */
    public static int originX(int screenWidth, int cells, Player player) {
        return switch (side(screenWidth, cells, player)) {
            case LEFT -> leftX(screenWidth, cells, player);
            case RIGHT -> rightX(screenWidth, player);
            case ABOVE -> MARGIN_X;
        };
    }

    public static int originY(int screenWidth, int screenHeight, int cells, Player player) {
        return side(screenWidth, cells, player) == Side.ABOVE ? screenHeight - MARGIN_BOTTOM - height() : screenHeight - MARGIN_BOTTOM;
    }

    /** Where the bar goes: beside the hotbar on the left, else on the right, else above the hotbar row. */
    public enum Side { LEFT, RIGHT, ABOVE }

    public static Side side(int screenWidth, int cells, Player player) {
        if (leftX(screenWidth, cells, player) >= MARGIN_X) return Side.LEFT;
        if (rightX(screenWidth, player) + width(cells) <= screenWidth - MARGIN_X) return Side.RIGHT;
        return Side.ABOVE;
    }

    private static int leftX(int screenWidth, int cells, Player player) {
        int edge = screenWidth / 2 - 91 - HOTBAR_GAP - (slotBeside(player, true) ? LEFT_SLOT : 0);
        return edge - width(cells);
    }

    private static int rightX(int screenWidth, Player player) {
        return screenWidth / 2 + 91 + HOTBAR_GAP + (slotBeside(player, false) ? LEFT_SLOT : 0);
    }

    /** Vanilla draws the off-hand slot opposite the main arm and the hotbar attack indicator on the main arm side. */
    private static boolean slotBeside(Player player, boolean left) {
        boolean offhandLeft = player.getMainArm() == net.minecraft.world.entity.HumanoidArm.RIGHT;
        if (offhandLeft == left && !player.getOffhandItem().isEmpty()) return true;
        return offhandLeft != left
                && Minecraft.getInstance().options.attackIndicator().get() == net.minecraft.client.AttackIndicatorStatus.HOTBAR;
    }

    /** Left edge of cell {@code i} relative to the bar origin. */
    static int cellX(int i) { return END + CAP + i * CELL; }

    private static void render(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.options.hideGui || !(minecraft.getCameraEntity() instanceof Player player) || player.isSpectator()) return;
        List<Integer> visible = visibleSlots(player);
        if (visible.isEmpty()) return;
        int maxCells = Math.max(1, (graphics.guiWidth() - 2 * MARGIN_X - 2 * (END + CAP)) / CELL);
        if (visible.size() > maxCells) {
            int selectedIndex = Math.max(0, visible.indexOf(ActiveSpellSlots.selected(player)));
            int start = Math.min(visible.size() - maxCells, selectedIndex / maxCells * maxCells);
            visible = visible.subList(start, start + maxCells);
        }
        int cells = visible.size();
        int x0 = originX(graphics.guiWidth(), cells, player), y0 = originY(graphics.guiWidth(), graphics.guiHeight(), cells, player);
        int w = width(cells);
        float partial = delta.getGameTimeDeltaPartialTick(false);
        long gameTime = player.level().getGameTime();

        RenderSystem.enableBlend();
        drawFrame(graphics, x0, y0, cells);
        SpellGuiRenderer.flow(graphics, x0, y0, w, energyRects(cells), 0.55f);

        for (int c = 0; c < cells; c++) {
            var slot = ActiveSpellSlots.entry(player, visible.get(c)).orElseThrow();
            Spell spell = Spells.REGISTRY.get(slot.spell());
            int ix = x0 + cellX(c) + ICON_X, iy = y0 + ICON_Y;
            boolean lowMana = !player.getAbilities().instabuild && Mana.get(player) + 1e-9 < manaCost(player, slot, spell);
            if (lowMana) RenderSystem.setShaderColor(LOW_MANA_TINT[0], LOW_MANA_TINT[1], LOW_MANA_TINT[2], 1f);
            SpellIcons.drawCurrentForm(graphics, spell, ix, iy, 16);
            RenderSystem.setShaderColor(1, 1, 1, 1);
            // Forgotten spells stay in the bar, locked like an unlearned book (user 2026-10-23).
            if (slot.fromForm()) graphics.fill(ix, iy - 2, ix + 16, iy - 1, 0xFFA3E7E3);
            if (!slot.canCast(player, spell)) {
                com.xxttcrystal.cube_tale_magic_lib.client.learning.LockedVisuals.drawLock(graphics, ix, iy, 16);
                continue;
            }
            ResourceLocation id = spell.id();
            if (id == null) continue;
            var cooldown = ClientSpellState.cooldown(id);
            if (cooldown.isPresent()) {
                int h = Mth.ceil(16 * cooldown.get().fractionAt(gameTime));
                if (h > 0) graphics.fill(ix, iy + 15, ix + h, iy + 16, 0xFFA28AD3);
            }
            float flash = ClientSpellState.readyFlash(id, gameTime, partial);
            if (flash > 0) readyFlash(graphics, spell, x0 + cellX(c), y0, flash);
            drawFormBadge(graphics, minecraft, spell, ix, iy);
        }

        int selected = visible.indexOf(ActiveSpellSlots.selected(player));
        if (selected >= 0) drawSelection(graphics, x0 + cellX(selected) - 2, y0 + BODY_Y - 1);
        for (int c = 0; c < cells; c++) {
            Spell spell = Spells.REGISTRY.get(ActiveSpellSlots.entry(player, visible.get(c)).orElseThrow().spell());
            // On the sill right under the icon, so the counter stays inside the bar's footprint.
            SpellIcons.drawCharges(graphics, spell, x0 + cellX(c) + CELL / 2, y0 + SILL_Y, CELL - 2);
        }
        RenderSystem.disableBlend();

        if (selected >= 0) {
            var slot = ActiveSpellSlots.entry(player, visible.get(selected)).orElseThrow();
            Spell spell = Spells.REGISTRY.get(slot.spell());
            Component name = spell.displayName().copy().append(" " + SpellText.roman(slot.level(player, spell)));
            // Multi-form spells name the locally mirrored form; the server still validates it at cast start.
            if (ClientSpellState.formCount(spell) > 1)
                name = name.copy().append(" · ").append(Component.translatable(ClientSpellState.currentFormTranslationKey(spell)));
            int colour = 0xFF000000 | spell.properties().rarity().rgb();
            int nameWidth = minecraft.font.width(name);
            // Outside the bar on the same row, away from the hotbar; above it only when there is no room for that.
            Side side = side(graphics.guiWidth(), cells, player);
            int nameX = side == Side.RIGHT ? x0 + w + 4 : x0 - 4 - nameWidth;
            boolean fits = side != Side.ABOVE && nameX >= 2 && nameX + nameWidth <= graphics.guiWidth() - 2;
            if (fits) graphics.drawString(minecraft.font, name, nameX, y0 + BODY_Y + 7, colour, true);
            else graphics.drawString(minecraft.font, name,
                    Math.max(2, Math.min(x0 + 4, graphics.guiWidth() - nameWidth - 2)), y0 - 10, colour, true);
        }
    }

    private static double manaCost(Player player, ActiveSpellSlots.Entry slot, Spell spell) {
        int segment = 0;
        var pending = ClientSpellState.chainFor(spell.id()).orElse(null);
        if (pending != null && pending.id().equals(spell.id()) && pending.fromForm() == slot.fromForm()) {
            var chain = Spells.CHAIN_REGISTRY.get(pending.id());
            if (chain != null && pending.node() >= 0 && pending.node() < chain.nodes().size()) {
                if (chain.upfrontMana() && pending.segments() > 0) return 0;
                spell = chain.node(pending.node()).spell().value();
                segment = pending.segments();
            }
        }
        return spell.manaCost(player, slot.level(player, spell), segment)
                * SpellPipeline.multiplier(player, "mana_cost_multiplier");
    }

    private static void drawFrame(GuiGraphics graphics, int x0, int y0, int cells) {
        int w = width(cells);
        graphics.blitSprite(sprite("end_left"), x0, y0, END, HEIGHT);
        graphics.blitSprite(sprite("cap"), x0 + END, y0, CAP, HEIGHT);
        for (int c = 0; c < cells; c++) graphics.blitSprite(sprite("cell"), x0 + cellX(c), y0, CELL, HEIGHT);
        graphics.blitSprite(sprite("cap"), x0 + cellX(cells), y0, CAP, HEIGHT);
        graphics.blitSprite(sprite("end_right"), x0 + cellX(cells) + CAP, y0, END, HEIGHT);
        graphics.blitSprite(sprite("pediment"), x0 + w / 2 - 11, y0, 22, 7);
        if (cells % 2 == 1) graphics.blitSprite(sprite("drop"), x0 + w / 2 - 2, y0 + BRACKET_Y, 4, 3);
    }

    /**
     * Where the energy flows, relative to the bar origin: cornice and sill bands, the top bevel of the body, the
     * pediment, and every mullion from the cornice down through the sill so the bands are joined top to bottom.
     * Icon windows are never covered.
     */
    static int[][] energyRects(int cells) {
        int w = width(cells), centre = w / 2;
        List<int[]> rects = new ArrayList<>();
        rects.add(new int[]{1, CORNICE_Y + 1, w - 1, CORNICE_Y + 3});
        rects.add(new int[]{END, BODY_Y + 1, w - END, BODY_Y + 2});
        rects.add(new int[]{1, SILL_Y, w - 1, SILL_Y + 2});
        rects.add(new int[]{centre - 7, 2, centre + 7, 6});
        for (int i = 0; i <= cells; i++) {
            int mx = cellX(i) - 1;
            rects.add(new int[]{mx, CORNICE_Y + 1, mx + 2, SILL_Y + 2});
        }
        return rects.toArray(int[][]::new);
    }

    /**
     * Current form of a multi-form spell: its 1-based number at half scale in the icon's top-left corner, on a dark
     * plate so it reads over any icon. Single-form spells draw nothing.
     */
    private static void drawFormBadge(GuiGraphics graphics, Minecraft minecraft, Spell spell, int ix, int iy) {
        int count = ClientSpellState.formCount(spell);
        if (count <= 1) return;
        String text = Integer.toString(ClientSpellState.currentForm(spell) + 1);
        int width = minecraft.font.width(text);
        graphics.fill(ix - 1, iy - 1, ix + Mth.ceil(width * 0.5f) + 1, iy + 5, 0xC0141028);
        graphics.pose().pushPose();
        graphics.pose().translate(ix, iy, 0);
        graphics.pose().scale(0.5f, 0.5f, 1);
        graphics.drawString(minecraft.font, text, 0, 0, 0xFFFFD36A, true);
        graphics.pose().popPose();
    }

    /** 24x24 pixel ring, a soft breathing glow hugging it, and a three-pixel spark running clockwise around it. */
    private static void drawSelection(GuiGraphics graphics, int x, int y) {
        graphics.blitSprite(sprite("selection"), x, y, 24, 24);
        SpellGuiRenderer.softRect(graphics, x + 12, y + 12, 10, 10, 2.5f, 1.6f, 0xD09A6BFF);
        int perimeter = 88;
        int head = (int) (SpellGuiRenderer.time() * 40) % perimeter;
        for (int k = 0; k < 3; k++) {
            int[] p = ringPoint((head - k + perimeter) % perimeter);
            graphics.fill(x + p[0], y + p[1], x + p[0] + 1, y + p[1] + 1, k == 0 ? 0xFFFFFFFF : 0xFF6FD0FF);
        }
    }

    /**
     * Cooldown finished, pulsing twice: the icon is brightened additively twice over and washed white, a white-cyan
     * glow hugs the cell and a wider halo spreads past it (strengthened on user request 2026-10-24).
     */
    private static void readyFlash(GuiGraphics graphics, Spell spell, int cellX, int y0, float flash) {
        int ix = cellX + ICON_X, iy = y0 + ICON_Y;
        RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
        RenderSystem.setShaderColor(1, 1, 1, flash);
        SpellIcons.drawCurrentForm(graphics, spell, ix, iy, 16);
        SpellIcons.drawCurrentForm(graphics, spell, ix, iy, 16);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        RenderSystem.defaultBlendFunc();
        graphics.fill(ix, iy, ix + 16, iy + 16, Math.round(120 * flash) << 24 | 0xE8FBFF);
        int alpha = Math.round(255 * flash);
        SpellGuiRenderer.softRect(graphics, cellX + 10, y0 + BODY_Y + 11, 9, 9, 2f, 2.2f, alpha << 24 | 0xCFF4FF, true);
        SpellGuiRenderer.softRect(graphics, cellX + 10, y0 + BODY_Y + 11, 11, 11, 3f, 4.5f,
                Math.round(170 * flash) << 24 | 0x8FE4FF, true);
    }

    /** Position along the 1 px ring at inset 1: top, right, bottom, left, clockwise; 88 positions. */
    private static int[] ringPoint(int i) {
        if (i < 22) return new int[]{1 + i, 1};
        if (i < 44) return new int[]{22, 1 + (i - 22)};
        if (i < 66) return new int[]{22 - (i - 44), 22};
        return new int[]{1, 22 - (i - 66)};
    }
}
