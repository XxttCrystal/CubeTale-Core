package com.xxttcrystal.cube_tale_magic_lib.client;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.vitality.Vitality;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.event.EventHooks;

/** One row per health/absorption/armor pool, using the vanilla health origin and layout counter. */
@EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT)
public final class VitalityHud {
    private static final ResourceLocation FULL = id("hud/heart/critical_full");
    private static final ResourceLocation HALF = id("hud/heart/critical_half");
    private static final ResourceLocation FULL_BLINKING = id("hud/heart/critical_full_blinking");
    private static final ResourceLocation HALF_BLINKING = id("hud/heart/critical_half_blinking");
    private static final int MAX_POOL_HEARTS = 10;
    private static final ResourceLocation ARMOR_EMPTY = ResourceLocation.withDefaultNamespace("hud/armor_empty");
    private static final ResourceLocation ARMOR_HALF = ResourceLocation.withDefaultNamespace("hud/armor_half");
    private static final ResourceLocation ARMOR_FULL = ResourceLocation.withDefaultNamespace("hud/armor_full");
    private static final ResourceLocation TOUGHNESS = id("hud/armor_toughness");

    private VitalityHud() {}

    @SubscribeEvent
    public static void renderHealth(RenderGuiLayerEvent.Pre event) {
        boolean healthLayer = event.getName().equals(VanillaGuiLayers.PLAYER_HEALTH);
        boolean armorLayer = event.getName().equals(VanillaGuiLayers.ARMOR_LEVEL);
        if (!healthLayer && !armorLayer) return;
        Minecraft minecraft = Minecraft.getInstance();
        if (!(minecraft.getCameraEntity() instanceof Player player) || minecraft.options.hideGui
                || minecraft.gameMode == null || !minecraft.gameMode.canHurtPlayer()) return;
        if (healthLayer) {
            if (!shouldRenderBounded(player)) return;
            event.setCanceled(true); // Never enter vanilla renderHearts with billions of absorption hearts.
            renderBounded(event.getGuiGraphics(), minecraft, player);
        } else {
            double armor = Math.max(0, player.getAttributeValue(Attributes.ARMOR));
            double toughness = Math.max(0, player.getAttributeValue(Attributes.ARMOR_TOUGHNESS));
            if (armor <= 20 && toughness <= 0) return;
            event.setCanceled(true);
            renderArmor(event.getGuiGraphics(), minecraft, armor, toughness);
        }
    }

    /** The ordinary HUD stays entirely vanilla until this precise health layer needs replacement. */
    public static boolean shouldRenderBounded(Player player) {
        return Vitality.isCritical(player) || player.getMaxHealth() > 20
                || player.getHealth() > 20 || player.getAbsorptionAmount() > 0;
    }

    private static void renderBounded(GuiGraphics graphics, Minecraft minecraft, Player player) {
        boolean critical = Vitality.isCritical(player);
        double capacity = critical ? Vitality.getCriticalCapacity(player) : player.getMaxHealth();
        double shown = displayedHealth(player);
        double absorption = Math.max(0, player.getAbsorptionAmount());
        int ticks = minecraft.gui.getGuiTicks();
        BLINK.update(player, critical, shown, ticks);
        int x = graphics.guiWidth() / 2 - 91;
        // The same origin and shared layout counter as Gui.renderHealthLevel. Purple replaces red here.
        int y = graphics.guiHeight() - minecraft.gui.leftHeight;
        boolean hardcore = player.level().getLevelData().isHardcore();
        int healthHearts = countHearts(capacity, true);
        Gui.HeartType normalType = normalHeartType(player);
        boolean blinking = BLINK.blinking(ticks);
        // Vanilla shakes the bar at 4 HP or less (health plus absorption); a critical bar always shakes.
        boolean shake = critical || player.getHealth() + absorption <= 4;
        int wave = player.hasEffect(MobEffects.REGENERATION)
                ? ticks % Mth.ceil(Math.min(capacity, 2.0 * MAX_POOL_HEARTS) + 5) : -1;
        RandomSource random = RandomSource.create(ticks * 312871L);
        int[] offsets = new int[MAX_POOL_HEARTS];
        for (int i = 0; i < MAX_POOL_HEARTS; i++) offsets[i] = (shake ? random.nextInt(2) : 0) - (i == wave ? 2 : 0);

        ResourceLocation container = Gui.HeartType.CONTAINER.getSprite(hardcore, false, blinking);
        ResourceLocation plainContainer = Gui.HeartType.CONTAINER.getSprite(hardcore, false, false);
        ResourceLocation full = critical ? FULL : normalType.getSprite(hardcore, false, false);
        ResourceLocation half = critical ? HALF : normalType.getSprite(hardcore, true, false);
        ResourceLocation fullBlink = critical ? FULL_BLINKING : normalType.getSprite(hardcore, false, true);
        ResourceLocation halfBlink = critical ? HALF_BLINKING : normalType.getSprite(hardcore, true, true);
        double current = Math.min(shown, 2.0 * MAX_POOL_HEARTS);
        double previous = Math.min(BLINK.displayed(), 2.0 * MAX_POOL_HEARTS);
        // As in vanilla, the amount changed by damage flashes; healing only flashes the containers.
        boolean trail = blinking && BLINK.damaged();
        double solid = trail ? Math.min(current, previous) : current;
        for (int i = 0; i < healthHearts; i++) {
            int iconX = x + i * 8, iconY = y + offsets[i];
            graphics.blitSprite(container, iconX, iconY, 9, 9);
            if (trail) drawFill(graphics, iconX, iconY, Math.max(current, previous) - i * 2, fullBlink, halfBlink);
            drawFill(graphics, iconX, iconY, solid - i * 2, full, half);
        }
        minecraft.gui.leftHeight += 10;
        heartSideLabel(graphics, minecraft, formatHealthOverflow(shown, capacity), full, plainContainer,
                x, y, critical ? 0xE2ABFF : 0xFF9A9A);
        int absorptionHearts = countHearts(absorption, false);
        if (absorptionHearts > 0) {
            int absorptionY = graphics.guiHeight() - minecraft.gui.leftHeight;
            double yellow = Math.min(absorption, 2.0 * MAX_POOL_HEARTS);
            for (int i = 0; i < absorptionHearts; i++) {
                int iconX = x + i * 8, iconY = absorptionY + offsets[i];
                graphics.blitSprite(plainContainer, iconX, iconY, 9, 9);
                drawFill(graphics, iconX, iconY, yellow - i * 2, Gui.HeartType.ABSORBING.getSprite(hardcore, false, false),
                        Gui.HeartType.ABSORBING.getSprite(hardcore, true, false));
            }
            heartSideLabel(graphics, minecraft, formatAbsorptionOverflow(absorption),
                    Gui.HeartType.ABSORBING.getSprite(hardcore, false, false), plainContainer, x, absorptionY, 0xFFE38A);
            minecraft.gui.leftHeight += 10;
        }
    }

    /** Critical hearts show the debt (|negative logical health|): damage grows it, healing shrinks it. */
    public static double displayedHealth(Player player) {
        return Vitality.isCritical(player) ? Math.max(0, -Vitality.getLogicalHealth(player)) : player.getHealth();
    }

    private static void drawFill(GuiGraphics graphics, int x, int y, double fill, ResourceLocation full, ResourceLocation half) {
        if (fill > 0) graphics.blitSprite(fill > 1 ? full : half, x, y, 9, 9);
    }

    /**
     * Replica of the vanilla Gui health blink bookkeeping (lastHealth, displayHealth, healthBlinkTime) for the bounded bar.
     * Switching between ordinary and critical display restarts it, so the two scales never mix.
     */
    private static final class BlinkTracker {
        private int last;
        private int displayed;
        private long lastChange;
        private long blinkUntil;
        private boolean damaged;
        private boolean critical;
        private int playerId = Integer.MIN_VALUE;

        void update(Player player, boolean critical, double value, int ticks) {
            int now = Mth.ceil(value);
            long millis = Util.getMillis();
            if (player.getId() != playerId || critical != this.critical) {
                playerId = player.getId();
                this.critical = critical;
                last = displayed = now;
                lastChange = millis;
                blinkUntil = 0;
            }
            // Ordinary health falls on damage; critical debt rises on damage.
            boolean hurt = critical ? now > last : now < last;
            boolean healed = critical ? now < last : now > last;
            if (hurt && player.invulnerableTime > 0) {
                lastChange = millis;
                blinkUntil = ticks + 20;
                damaged = true;
            } else if (healed && player.invulnerableTime > 0) {
                lastChange = millis;
                blinkUntil = ticks + 10;
                damaged = false;
            }
            if (millis - lastChange > 1000L) {
                displayed = now;
                lastChange = millis;
            }
            last = now;
        }

        boolean blinking(int ticks) { return blinkUntil > ticks && (blinkUntil - ticks) / 3L % 2L == 1L; }
        boolean damaged() { return damaged; }
        int displayed() { return displayed; }
    }

    private static final BlinkTracker BLINK = new BlinkTracker();

    private static int countHearts(double capacity, boolean reserveOne) {
        return Math.max(reserveOne ? 1 : 0,
                (int) Math.ceil(Math.min(MAX_POOL_HEARTS, Math.max(0, capacity) / 2)));
    }

    private static void drawPool(GuiGraphics graphics, int x, int y, int count, double shown,
                                 ResourceLocation container, ResourceLocation full, ResourceLocation half) {
        for (int i = 0; i < count; i++) {
            int iconX = x + i * 8;
            graphics.blitSprite(container, iconX, y, 9, 9);
            drawFill(graphics, iconX, y, shown - i * 2, full, half);
        }
    }

    private static void renderArmor(GuiGraphics graphics, Minecraft minecraft, double armor, double toughness) {
        int x = graphics.guiWidth() / 2 - 91;
        int y = graphics.guiHeight() - minecraft.gui.leftHeight;
        if (armor > 0) drawPool(graphics, x, y, MAX_POOL_HEARTS, Math.min(armor, 20),
                ARMOR_EMPTY, ARMOR_FULL, ARMOR_HALF);
        String extraArmor = formatArmorOverflow(armor);
        String extraToughness = formatToughness(toughness);
        sideLabel(graphics, minecraft, x, y, 0xD9E2EF, 3,
                new LabelPart(extraArmor, ARMOR_FULL), new LabelPart(extraToughness, TOUGHNESS));
        minecraft.gui.leftHeight += 10;
    }

    private record LabelPart(String text, ResourceLocation icon, ResourceLocation background) {
        private LabelPart(String text, ResourceLocation icon) { this(text, icon, null); }
    }

    private static void heartSideLabel(GuiGraphics graphics, Minecraft minecraft, String text, ResourceLocation sprite,
                                      ResourceLocation container, int x, int y, int color) {
        // The formatter's heart marker is a layout token, never a font glyph on screen.
        var parts = new ArrayList<LabelPart>();
        for (String part : text.split("♥")) if (!part.isEmpty()) parts.add(new LabelPart(part, sprite, container));
        sideLabel(graphics, minecraft, x, y, color, 0, parts.toArray(LabelPart[]::new));
    }

    /** Place compact amounts beside the heart region; do not add a purple row or cover the food bar. */
    private static void sideLabel(GuiGraphics graphics, Minecraft minecraft, int x, int y, int color, int gap, LabelPart... parts) {
        int width = 0;
        int count = 0;
        for (var part : parts) if (!part.text().isEmpty()) {
            width += minecraft.font.width(part.text()) + 11 + (count++ > 0 ? gap : 0);
        }
        if (width == 0) return;
        float scale = Math.min(1, Math.max(1, x - 5) / (float) width);
        graphics.pose().pushPose();
        graphics.pose().scale(scale, scale, 1);
        int cursor = (int) ((x - 3) / scale) - width;
        int top = (int) (y / scale);
        for (var part : parts) if (!part.text().isEmpty()) {
            int textWidth = minecraft.font.width(part.text());
            graphics.drawString(minecraft.font, part.text(), cursor, top + 1, color, true);
            if (part.background() != null) graphics.blitSprite(part.background(), cursor + textWidth + 1, top, 9, 9);
            graphics.blitSprite(part.icon(), cursor + textWidth + 1, top, 9, 9);
            cursor += textWidth + 11 + gap;
        }
        graphics.pose().popPose();
    }

    private static Gui.HeartType normalHeartType(Player player) {
        Gui.HeartType type = player.hasEffect(MobEffects.POISON) ? Gui.HeartType.POISIONED
                : player.hasEffect(MobEffects.WITHER) ? Gui.HeartType.WITHERED
                : player.isFullyFrozen() ? Gui.HeartType.FROZEN : Gui.HeartType.NORMAL;
        return EventHooks.firePlayerHeartTypeEvent(player, type);
    }

    /** Heart units with one decimal: 21.5 HP of 24 HP -> +0.8♥/12♥. Heart markers render as sprites. */
    public static String formatHealthOverflow(double amount, double capacity) {
        return capacity > 20 ? "+" + number(Math.max(0, amount - 20) / 2) + "♥/" + number(capacity / 2) + "♥" : "";
    }

    public static String formatAbsorptionOverflow(double amount) {
        return amount > 20 ? "+" + number((amount - 20) / 2) + "♥" : "";
    }

    public static String formatArmorOverflow(double armor) {
        return armor > 20 ? "+" + number(armor - 20) : "";
    }

    public static String formatToughness(double toughness) {
        return toughness > 0 ? number(toughness) : "";
    }

    private static String number(double amount) {
        if (!Double.isFinite(amount)) return "0";
        return BigDecimal.valueOf(Math.max(0, amount)).setScale(1, RoundingMode.HALF_UP)
                .stripTrailingZeros().toPlainString();
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, path);
    }
}
