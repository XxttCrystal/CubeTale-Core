package com.xxttcrystal.cube_tale_magic_lib.client.learning;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.datafixers.util.Either;
import com.mojang.math.Axis;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.client.spell.SpellGuiRenderer;
import com.xxttcrystal.cube_tale_magic_lib.client.spell.SpellIcons;
import com.xxttcrystal.cube_tale_magic_lib.item.SpellCodexItem;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModItems;
import com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientTooltipComponentFactoriesEvent;
import net.neoforged.neoforge.client.event.RegisterItemDecorationsEvent;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;

/**
 * How an unlearned spell looks (user 2026-10-23), built from vanilla assets turned red and glowing: the item
 * enchantment glint tinted red, red enchanting-script letters drifting upward, two vanilla chains crossing corner to
 * corner, the vanilla padlock (cartography table sprite) at about 0.45 scale. Used on unlearned spell books in every
 * slot, and on forgotten spells still sitting in the spell bar / mirror slots. Tooltip: every line becomes red
 * obfuscated text and a large vermilion "你无法理解" is drawn on top. See design/learning/render_bracelet.py.
 */
@EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT)
public final class LockedVisuals {
    private static final ResourceLocation CHAIN = ResourceLocation.withDefaultNamespace("textures/item/chain.png");
    private static final ResourceLocation GLINT = ResourceLocation.withDefaultNamespace("textures/misc/enchanted_glint_item.png");
    private static final ResourceLocation LOCK = ResourceLocation.withDefaultNamespace("container/cartography_table/locked");
    private static final Style ALT = Style.EMPTY.withFont(ResourceLocation.withDefaultNamespace("alt"));
    static final int VERMILION = 0xFFE34234;

    private LockedVisuals() {}

    /** Whether the local player cannot read this stack (an unlearned spell codex). */
    public static boolean locked(ItemStack stack) {
        var player = Minecraft.getInstance().player;
        if (player == null || !(stack.getItem() instanceof SpellCodexItem)) return false;
        return ModItems.spellOf(stack).map(s -> !SpellKnowledge.knows(player, s.value())).orElse(false);
    }

    @EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    static final class Registration {
        @SubscribeEvent
        static void decorators(RegisterItemDecorationsEvent event) {
            event.register(ModItems.SPELL_CODEX.get(), (graphics, font, stack, x, y) -> {
                if (locked(stack)) {
                    drawLock(graphics, x, y, 16);
                    return true;
                }
                var minecraft = Minecraft.getInstance();
                if (!(minecraft.screen instanceof InventoryScreen)
                        && !(minecraft.screen instanceof CreativeModeInventoryScreen)) return false;
                var player = minecraft.player;
                if (player == null || !Screen.hasControlDown()) return false;
                var spell = ModItems.spellOf(stack);
                if (spell.isEmpty() || !SpellKnowledge.knows(player, spell.get().value())) return false;
                // Full-slot preview above the book model, using the same icon as the spell bar and codex.
                graphics.pose().pushPose();
                try {
                    graphics.pose().translate(0, 0, 200);
                    SpellIcons.draw(graphics, spell.get().value(), x, y, 16);
                } finally {
                    graphics.pose().popPose();
                }
                return true;
            });
        }

        @SubscribeEvent
        static void tooltipComponents(RegisterClientTooltipComponentFactoriesEvent event) {
            event.register(Unreadable.class, c -> new UnreadableClient());
        }
    }

    // ---------------------------------------------------------------- slot overlay

    /** Lock overlay over a {@code size}-px icon at (x, y). */
    public static void drawLock(GuiGraphics g, int x, int y, int size) {
        float s = size / 16f;
        float time = (Util.getMillis() % 100_000L) / 1000f;
        var pose = g.pose();
        pose.pushPose();
        pose.translate(x, y, 200);
        pose.scale(s, s, 1);
        RenderSystem.enableBlend();
        // Soft red glow behind everything, pure red (no violet drift).
        SpellGuiRenderer.softRect(g, 8, 8, 5, 5, 3, 2.6f, 0xC0FF3A2A, true);
        // Red glint: the vanilla glint texture scrolling diagonally, tinted red, clipped to the slot.
        g.enableScissor(x, y, x + size, y + size);
        RenderSystem.setShaderColor(1.4f, 0.3f, 0.25f, 0.55f);
        int offset = (int) (time * 8) % 64;
        g.blit(GLINT, -8, -8, offset, offset, 32, 32, 64, 64);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        g.disableScissor();
        // Red enchanting letters drifting up.
        Font font = Minecraft.getInstance().font;
        for (int i = 0; i < 2; i++) {
            float yy = ((i * 8 + 6 - time * 4) % 16 + 16) % 16;
            pose.pushPose();
            pose.translate(i * 4, yy - 2, 0);
            pose.scale(0.5f, 0.5f, 1);
            g.drawString(font, Component.literal(i == 0 ? "klaatu" : "nikto").withStyle(ALT), 0, 0, 0xB0FF3C32, false);
            pose.popPose();
        }
        // Two vanilla chains (links only, 1:1, tiled) from corner to corner, clipped to the slot. The colour
        // modulator above 1 lifts the dark chain pixels to a glowing red.
        g.enableScissor(x, y, x + size, y + size);
        RenderSystem.setShaderColor(3.2f, 0.9f, 0.75f, 0.95f);
        for (int angle : new int[]{45, -45}) {
            pose.pushPose();
            pose.translate(8, 8, 0);
            pose.mulPose(Axis.ZP.rotationDegrees(angle));
            // The chain's links are the 3x14 region at (6, 1) of item/chain.png; two copies end to end make a 28 px
            // strip centred on the slot, longer than the 22.6 px diagonal, clipped by the scissor below.
            for (int k = 0; k < 2; k++) g.blit(CHAIN, -2, -14 + k * 14, 3, 14, 6, 1, 3, 14, 16, 16);
            pose.popPose();
        }
        RenderSystem.setShaderColor(1, 1, 1, 1);
        g.disableScissor();
        // Vanilla padlock at 0.45 scale, red.
        pose.pushPose();
        pose.translate(8 - 2.25f, 8 - 3.15f, 0);
        pose.scale(0.45f, 0.45f, 1);
        RenderSystem.setShaderColor(1.7f, 0.62f, 0.55f, 1f);
        g.blitSprite(LOCK, 0, 0, 10, 14);
        RenderSystem.setShaderColor(1, 1, 1, 1);
        pose.popPose();
        pose.popPose();
    }

    // ---------------------------------------------------------------- tooltip

    /** Every line red and obfuscated (vanilla §k re-rolls glyphs each frame), same lengths as the real lines. */
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void tooltip(RenderTooltipEvent.GatherComponents event) {
        if (!locked(event.getItemStack())) return;
        var elements = event.getTooltipElements();
        List<Either<FormattedText, TooltipComponent>> replaced = new ArrayList<>();
        replaced.add(Either.right(new Unreadable()));
        for (int i = 0; i < elements.size(); i++) {
            int length = elements.get(i).left().map(t -> Math.max(4, t.getString().length())).orElse(8);
            replaced.add(Either.left(garbled(length, i == 0)));
        }
        elements.clear();
        elements.addAll(replaced);
    }

    @SubscribeEvent
    public static void tooltipColour(RenderTooltipEvent.Color event) {
        if (!locked(event.getItemStack())) return;
        event.setBorderStart(0xFFAA1E28);
        event.setBorderEnd(0xFF500A0F);
        event.setBackground(0xF0100008);
    }

    static Component garbled(int length, boolean first) {
        return Component.literal("x".repeat(length)).withStyle(first ? ChatFormatting.RED : ChatFormatting.DARK_RED)
                .withStyle(ChatFormatting.OBFUSCATED);
    }

    /** Red obfuscated lines for screens that show a locked spell (magic mirror). */
    public static List<Component> unreadableLines(int count) {
        List<Component> lines = new ArrayList<>();
        for (int i = 0; i < count; i++) lines.add(garbled(10 + (i * 7) % 9, i == 0));
        return lines;
    }

    /** The large vermilion title, centred at (cx, y), with a dark drop shadow, above other GUI layers. */
    public static void drawUnreadableTitle(GuiGraphics g, Font font, int cx, int y) {
        Component title = Component.translatable("spell.cube_tale_magic_lib.unreadable");
        var pose = g.pose();
        pose.pushPose();
        pose.translate(cx, y, 450);
        pose.scale(2, 2, 1);
        int w = font.width(title);
        g.drawString(font, title, -w / 2 + 1, 1, 0xFF3A0A06, false);
        g.drawString(font, title, -w / 2, 0, VERMILION, false);
        pose.popPose();
    }

    /** Top row of an unreadable tooltip: the big vermilion title, drawn above other GUI layers. */
    record Unreadable() implements TooltipComponent {}

    static final class UnreadableClient implements ClientTooltipComponent {
        /** Own row for the 2x title (16 px glyphs + 2 px gap), so it never covers a garbled line. */
        @Override
        public int getHeight() { return 20; }

        @Override
        public int getWidth(Font font) {
            return font.width(Component.translatable("spell.cube_tale_magic_lib.unreadable")) * 2;
        }

        @Override
        public void renderImage(Font font, int x, int y, GuiGraphics g) {
            drawUnreadableTitle(g, font, x + getWidth(font) / 2, y + 2);
        }
    }
}
