package com.xxttcrystal.cube_tale_magic_lib.compat.jade.client;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.compat.jade.JadeVitalsData;
import java.math.BigDecimal;
import java.math.RoundingMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.phys.Vec2;
import snownee.jade.api.theme.IThemeHelper;
import snownee.jade.api.ui.Element;
import snownee.jade.api.ui.IDisplayHelper;

/** Fixed-size sprite units beside numbers; no font-heart glyphs or unbounded heart loops. */
final class JadeVitalsElements {
    private static final ResourceLocation CRITICAL = id("hud/heart/critical_full");
    private static final ResourceLocation TOUGHNESS = id("hud/armor_toughness");

    private JadeVitalsElements() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, path);
    }

    private static String number(double value) {
        return BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    private static int width(String text) {
        return Minecraft.getInstance().font.width(text);
    }

    private static void heart(GuiGraphics graphics, float x, float y, ResourceLocation fill) {
        IDisplayHelper helper = IDisplayHelper.get();
        helper.blitSprite(graphics, Gui.HeartType.CONTAINER.getSprite(false, false, false), (int) x, (int) y, 9, 9);
        helper.blitSprite(graphics, fill, (int) x, (int) y, 9, 9);
    }

    static final class Health extends Element {
        private final JadeVitalsData data;
        private final String health, maximum, absorption, dodge;

        Health(JadeVitalsData data) {
            this.data = data;
            health = number(data.health());
            maximum = "/" + number(data.maxHealth());
            absorption = number(data.absorption());
            dodge = number(data.dodge() * 100) + "%";
        }

        @Override
        public Vec2 getSize() {
            int length = 10 + width(health) + width(maximum);
            if (data.absorption() > 0) length += width("+") + 10 + width(absorption);
            if (data.dodge() > 0) length += 4 + width(dodge) + 2 + 9;
            return new Vec2(length, 9);
        }

        @Override
        public void render(GuiGraphics graphics, float x, float y, float maxX, float maxY) {
            IDisplayHelper helper = IDisplayHelper.get();
            int color = IThemeHelper.get().getNormalColor();
            heart(graphics, x, y, data.critical() ? CRITICAL : Gui.HeartType.NORMAL.getSprite(false, false, false));
            float cursor = x + 10;
            helper.drawText(graphics, health, cursor, y + 1, color);
            cursor += width(health);
            if (data.absorption() > 0) {
                helper.drawText(graphics, "+", cursor, y + 1, color);
                cursor += width("+");
                heart(graphics, cursor, y, Gui.HeartType.ABSORBING.getSprite(false, false, false));
                cursor += 10;
                helper.drawText(graphics, absorption, cursor, y + 1, color);
                cursor += width(absorption);
            }
            helper.drawText(graphics, maximum, cursor, y + 1, color);
            cursor += width(maximum);
            if (data.dodge() > 0) {
                cursor += 4;
                helper.drawText(graphics, dodge, cursor, y + 1, color);
                cursor += width(dodge) + 2;
                // Effect icons belong to the mob-effect atlas, not the GUI sprite atlas used by Jade's sprite helper.
                var sprite = Minecraft.getInstance().getMobEffectTextures().get(MobEffects.MOVEMENT_SPEED);
                graphics.blit((int) cursor, (int) y, 0, 9, 9, sprite, 1, 1, 1, helper.opacity());
            }
        }

        @Override
        public String getMessage() {
            return Component.translatable("narration.cube_tale_magic_lib.jade.vitals", health,
                    number(data.maxHealth()), absorption, number(data.dodge() * 100)).getString();
        }
    }

    static final class Toughness extends Element {
        private final String amount;

        Toughness(double value) {
            amount = number(value);
        }

        @Override
        public Vec2 getSize() {
            return new Vec2(10 + width(amount), 9);
        }

        @Override
        public void render(GuiGraphics graphics, float x, float y, float maxX, float maxY) {
            IDisplayHelper helper = IDisplayHelper.get();
            helper.blitSprite(graphics, TOUGHNESS, (int) x, (int) y, 9, 9);
            helper.drawText(graphics, amount, x + 10, y + 1, IThemeHelper.get().getNormalColor());
        }

        @Override
        public String getMessage() {
            return Component.translatable("narration.cube_tale_magic_lib.jade.toughness", amount).getString();
        }
    }
}
