package com.xxttcrystal.cube_tale_magic_lib.client.spell;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellChain;
import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import com.xxttcrystal.cube_tale_magic_lib.spell.SpellNetwork.ChainView;
import java.util.LinkedHashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;

/**
 * Multi-segment window, centred above the status bars (hotbar, hearts, food, armour, air): the next segment's spell
 * icon in a frame, the number of the next segment in its corner, and on its right a timer bar exported by
 * design/chainhud/render_chain_hud.py. The bar spans the whole wait before the next segment; its fill is the time
 * left, draining to the left. A mark shows where the lower bound (the node's {@code minTicks}) is reached: before it
 * the fill is violet, after it cyan, and the moment it is reached the whole widget flashes. When the window runs out
 * the widget turns black and fades; a chain that ends otherwise just fades.
 *
 * <p>The first open chain stays at the bottom when the server swaps primary and companion.
 * Each window opened {@code ticks - remaining} ticks before the state packet arrived.
 */
@EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT)
public final class SpellChainHud {
    // Geometry of design/chainhud/render_chain_hud.py.
    private static final int ICON = 22, BAR_W = 84, BAR_H = 12, BAR_X = ICON - 1, BAR_Y = 5;
    private static final int GLASS_X = BAR_X + 3, GLASS_Y = BAR_Y + 3, GLASS_W = 78, GLASS_H = 6;
    static final int WIDTH = BAR_X + BAR_W, HEIGHT = ICON;
    /** Gap above the highest status row. */
    private static final int GAP = 3;
    /** Lower-bound flash length, and how a window that ran out darkens and then fades. */
    static final int FLASH_TICKS = 8, DARKEN_TICKS = 4, FADE_TICKS = 10, END_FADE_TICKS = 5;

    /** Keep the resolved stage icon throughout the fade, even if the bar has reverted to the first stage. */
    private record Window(ResourceLocation icon, int segment, long start, long earliest, long deadline,
                          boolean manual) {}

    private static final Map<ResourceLocation, Row> ROWS = new LinkedHashMap<>();

    private static final class Row {
        @Nullable Window window;
        boolean casting, timedOut;
        long endedAt = -1;

        boolean expired(long time) {
            return endedAt >= 0 && time - endedAt >= (timedOut ? DARKEN_TICKS + FADE_TICKS : END_FADE_TICKS);
        }
    }

    private SpellChainHud() {}

    private static ResourceLocation sprite(String name) {
        return ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "hud/spell_chain/" + name);
    }

    /** Above the vanilla status layers so their {@code leftHeight}/{@code rightHeight} are final for this frame. */
    @SubscribeEvent
    public static void layers(RegisterGuiLayersEvent event) {
        event.registerAbove(VanillaGuiLayers.AIR_LEVEL, ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "spell_chain"),
                SpellChainHud::render);
    }

    /** Each state packet is a complete snapshot, including any waiting companion. */
    static void sync(@Nullable ChainView primary, @Nullable ChainView companion, long time) {
        ROWS.forEach((id, row) -> {
            if (row.endedAt >= 0 || (primary != null && id.equals(primary.id()))
                    || (companion != null && id.equals(companion.id()))) return;
            row.endedAt = time;
            row.timedOut = row.window != null && time >= row.window.deadline() - 1;
            row.casting = false;
        });
        // Register the older chain first if both arrive in the same initial packet.
        if (companion != null) update(companion, time);
        if (primary != null) update(primary, time);
    }

    static void clear() { ROWS.clear(); }

    private static void update(ChainView view, long time) {
        Row row = ROWS.get(view.id());
        if (row == null || row.endedAt >= 0) {
            // A fresh chain replaces a fading slot. Continuing a chain never changes its order.
            ROWS.values().removeIf(old -> old.endedAt >= 0);
            row = new Row();
            ROWS.put(view.id(), row);
        }
        row.casting = view.casting();
        if (!row.casting) row.window = current(view, time);
    }

    @Nullable
    private static Window current(ChainView view, long time) {
        var holder = Spells.CHAIN_REGISTRY.getHolder(view.id());
        if (holder.isEmpty()) return null;
        SpellChain chain = holder.get().value();
        if (view.node() < 0 || view.node() >= chain.nodes().size()) return null;
        SpellChain.Node node = chain.node(view.node());
        long deadline = time + view.remaining();
        long start = deadline - node.ticks();
        boolean manual = node.advance() == SpellChain.Advance.MANUAL;
        var spell = node.spell().value();
        return new Window(SpellIcons.currentFormTexture(spell), spell.chainStage(view.segments()), start,
                manual ? view.earliest(time, node) : deadline, deadline, manual);
    }

    private static void render(GuiGraphics graphics, DeltaTracker delta) {
        Minecraft minecraft = Minecraft.getInstance();
        if (ROWS.isEmpty() || minecraft.level == null) return;
        long time = minecraft.level.getGameTime();
        ROWS.values().removeIf(row -> row.expired(time));
        if (minecraft.options.hideGui || !(minecraft.getCameraEntity() instanceof Player)) return;
        int x = (graphics.guiWidth() - WIDTH) / 2;
        int y = graphics.guiHeight() - Math.max(minecraft.gui.leftHeight, minecraft.gui.rightHeight) - GAP - HEIGHT;
        if (ClientSpellState.marker(minecraft.getCameraEntity()).isPresent())
            y = Math.min(y, SpellClientRenderer.chantBarY(graphics.guiHeight()) - 13 - HEIGHT);
        float partial = delta.getGameTimeDeltaPartialTick(false);
        for (Row row : ROWS.values()) {
            // Only the chanting chain yields to its chant bar.
            if (row.casting || row.window == null) continue;
            draw(graphics, minecraft, row.window, x, y, time + partial, row.endedAt, row.timedOut);
            y -= HEIGHT + GAP;
        }
    }

    private static void draw(GuiGraphics graphics, Minecraft minecraft, Window window, int x, int y,
                             float t, long endedAt, boolean timedOut) {
        // Brightness and opacity of the whole widget: black fade when the window ran out, a plain fade otherwise.
        float bright = 1, alpha = 1;
        if (endedAt >= 0) {
            float since = t - endedAt;
            if (timedOut) {
                bright = Mth.clamp(1 - since / DARKEN_TICKS, 0, 1);
                alpha = Mth.clamp(1 - (since - DARKEN_TICKS) / FADE_TICKS, 0, 1);
            } else {
                alpha = Mth.clamp(1 - since / END_FADE_TICKS, 0, 1);
            }
            if (alpha <= 0) return;
        }

        float span = Math.max(1, window.deadline() - window.start());
        float left = endedAt >= 0 ? (timedOut ? 0 : Mth.clamp((window.deadline() - endedAt) / span, 0, 1))
                : Mth.clamp((window.deadline() - t) / span, 0, 1);
        boolean ready = !window.manual() || t >= window.earliest() || endedAt >= 0;
        float mark = 1 - (window.earliest() - window.start()) / span;

        RenderSystem.enableBlend();
        RenderSystem.setShaderColor(bright, bright, bright, alpha);
        graphics.blitSprite(sprite("bar_frame"), x + BAR_X, y + BAR_Y, BAR_W, BAR_H);
        graphics.blitSprite(sprite("icon_frame"), x, y, ICON, ICON);
        graphics.blit(window.icon(), x + 3, y + 3, 16, 16, 0, 0, 16, 16, 16, 16);
        RenderSystem.setShaderColor(1, 1, 1, 1);

        int gx = x + GLASS_X, gy = y + GLASS_Y, filled = Math.round(GLASS_W * left);
        if (filled > 0) {
            int top = ready ? 0xBFE8FF : 0xA690FF, body = ready ? 0x4F8FE0 : 0x5A3EA0;
            graphics.fill(gx, gy, gx + filled, gy + 2, tint(top, bright, alpha));
            graphics.fill(gx, gy + 2, gx + filled, gy + GLASS_H, tint(body, bright, alpha));
            graphics.fill(gx + filled - 1, gy, gx + filled, gy + GLASS_H, tint(0xFFFFFF, bright, alpha));
            if (ready && endedAt < 0) SpellGuiRenderer.flow(graphics, gx, gy, filled, new int[][]{{0, 0, filled, GLASS_H}}, 0.45f);
        }
        if (window.manual() && mark > 0 && mark < 1) {
            int mx = gx + Math.round(GLASS_W * mark);
            graphics.fill(mx, y + BAR_Y + 2, mx + 1, y + BAR_Y + BAR_H - 2, tint(0xFFF3B0, bright, alpha));
        }
        RenderSystem.disableBlend();

        String segment = Integer.toString(window.segment());
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 200);
        graphics.drawString(minecraft.font, segment, x + ICON - 2 - minecraft.font.width(segment), y + ICON - 9,
                tint(0xFFFFFF, bright, alpha), true);
        graphics.pose().popPose();

        // Lower bound reached: the whole widget flashes white-cyan.
        float flash = endedAt >= 0 ? 0 : 1 - (t - window.earliest()) / FLASH_TICKS;
        if (window.manual() && flash > 0 && flash <= 1) {
            flash *= flash;
            RenderSystem.enableBlend();
            RenderSystem.blendFunc(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE);
            RenderSystem.setShaderColor(1, 1, 1, flash);
            graphics.blitSprite(sprite("bar_frame"), x + BAR_X, y + BAR_Y, BAR_W, BAR_H);
            graphics.blitSprite(sprite("icon_frame"), x, y, ICON, ICON);
            graphics.blit(window.icon(), x + 3, y + 3, 16, 16, 0, 0, 16, 16, 16, 16);
            RenderSystem.setShaderColor(1, 1, 1, 1);
            RenderSystem.defaultBlendFunc();
            graphics.fill(x + 1, y + 1, x + ICON - 1, y + ICON - 1, Math.round(110 * flash) << 24 | 0xFFFFFF);
            graphics.fill(gx, gy, gx + GLASS_W, gy + GLASS_H, Math.round(110 * flash) << 24 | 0xFFFFFF);
            SpellGuiRenderer.softRect(graphics, x + WIDTH / 2f, y + HEIGHT / 2f, WIDTH / 2f, HEIGHT / 2f, 3f, 2.6f,
                    Math.round(255 * flash) << 24 | 0xCFF4FF, true);
            RenderSystem.disableBlend();
        }
    }

    private static int tint(int rgb, float bright, float alpha) {
        int r = Math.round((rgb >> 16 & 0xFF) * bright), g = Math.round((rgb >> 8 & 0xFF) * bright),
                b = Math.round((rgb & 0xFF) * bright);
        return Math.round(alpha * 255) << 24 | r << 16 | g << 8 | b;
    }
}
