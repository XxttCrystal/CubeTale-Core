package com.xxttcrystal.cube_tale_magic_lib.client.spell;

import com.mojang.blaze3d.platform.InputConstants;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.spell.SpellSlots;
import com.xxttcrystal.cube_tale_magic_lib.spell.ActiveSpellSlots;
import com.xxttcrystal.cube_tale_magic_lib.spell.SpellNetwork;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;

/**
 * Spell selection input: hold the wheel key (default R, like Iron's Spells), or hold the scroll modifier (default left
 * Shift, rebindable in Controls) and turn the mouse wheel to step slots.
 */
@EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT)
public final class SpellKeys {
    public static final String CATEGORY = "key.categories.cube_tale_magic_lib";
    public static final KeyMapping WHEEL = new KeyMapping("key.cube_tale_magic_lib.spell_wheel", KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, CATEGORY);
    /**
     * Held while scrolling to step spell slots. It shares left Shift with sneaking on purpose: only the held state is
     * read, so both keep working; the Controls screen still marks the shared key, as vanilla does for any shared key.
     */
    public static final KeyMapping SCROLL_MODIFIER = new KeyMapping("key.cube_tale_magic_lib.spell_scroll_modifier",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_SHIFT, CATEGORY);
    public static final KeyMapping TOGGLE_INDICATORS = new KeyMapping("key.cube_tale_magic_lib.toggle_indicators",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_BACKSLASH, CATEGORY);
    /** Cycles the authored form of the selected spell; the server validates the selected slot and form count. */
    public static final KeyMapping CYCLE_FORM = new KeyMapping("key.cube_tale_magic_lib.cycle_spell_form",
            KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, CATEGORY);
    private static boolean indicatorsHeld;

    private SpellKeys() {}

    @EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    static final class Registration {
        @SubscribeEvent
        static void keys(RegisterKeyMappingsEvent event) {
            event.register(WHEEL);
            event.register(SCROLL_MODIFIER);
            event.register(TOGGLE_INDICATORS);
            event.register(CYCLE_FORM);
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!TOGGLE_INDICATORS.isDown()) indicatorsHeld = false;
        if (minecraft.player == null || minecraft.screen != null) {
            while (TOGGLE_INDICATORS.consumeClick()) { /* Do not defer a toggle pressed over a screen. */ }
            while (CYCLE_FORM.consumeClick()) { /* Do not switch a spell after closing a screen. */ }
            indicatorsHeld = TOGGLE_INDICATORS.isDown();
            return;
        }
        while (TOGGLE_INDICATORS.consumeClick()) {
            // KeyboardHandler queues clicks for GLFW_REPEAT too; holding the key must not toggle repeatedly.
            if (indicatorsHeld) continue;
            indicatorsHeld = TOGGLE_INDICATORS.isDown();
            SpellClientConfig.setShowDefaultIndicators(!SpellClientConfig.showDefaultIndicators());
            minecraft.player.displayClientMessage(Component.translatable(SpellClientConfig.showDefaultIndicators()
                    ? "spell.cube_tale_magic_lib.indicators.enabled" : "spell.cube_tale_magic_lib.indicators.disabled"), true);
        }
        while (CYCLE_FORM.consumeClick()) SpellNetwork.requestFormCycle(minecraft.player, 1);
        while (WHEEL.consumeClick()) {
            // Only equipped slots get a sector; with nothing equipped the wheel does not open.
            List<Integer> equipped = SpellBarHud.visibleSlots(minecraft.player);
            if (!equipped.isEmpty()) minecraft.setScreen(new SpellWheelScreen(WHEEL, equipped,
                    ActiveSpellSlots.selected(minecraft.player)));
        }
    }

    /** Scroll modifier + mouse wheel steps the selected spell slot instead of the hotbar, skipping empty slots. */
    @SubscribeEvent
    public static void scroll(InputEvent.MouseScrollingEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || minecraft.screen != null || SCROLL_MODIFIER.isUnbound()
                || !(SCROLL_MODIFIER.isDown() || isPhysicallyDown(SCROLL_MODIFIER))) return;
        List<Integer> equipped = SpellBarHud.visibleSlots(minecraft.player);
        if (equipped.isEmpty() || event.getScrollDeltaY() == 0) return;
        int current = ActiveSpellSlots.selected(minecraft.player);
        int next = step(current, event.getScrollDeltaY() > 0 ? -1 : 1, equipped);
        if (next != current) SpellSlots.requestSelect(minecraft.player, next);
        event.setCanceled(true);
    }

    /**
     * Next equipped slot after {@code current} in direction {@code delta} (+1 / -1), wrapping around. A current slot
     * that is empty steps to the nearest equipped slot in that direction.
     */
    public static int step(int current, int delta, List<Integer> equipped) {
        if (equipped.isEmpty()) return current;
        int n = equipped.size();
        int at = equipped.indexOf(current);
        if (at >= 0) return equipped.get(Math.floorMod(at + delta, n));
        if (delta > 0) return equipped.stream().filter(s -> s > current).findFirst().orElse(equipped.get(0));
        for (int i = n - 1; i >= 0; i--) if (equipped.get(i) < current) return equipped.get(i);
        return equipped.get(n - 1);
    }

    /** Key state read from GLFW, since a key mapping stops updating while a screen is open. */
    static boolean isPhysicallyDown(KeyMapping key) {
        var window = Minecraft.getInstance().getWindow().getWindow();
        InputConstants.Key bound = key.getKey();
        if (bound.getType() == InputConstants.Type.MOUSE)
            return GLFW.glfwGetMouseButton(window, bound.getValue()) == GLFW.GLFW_PRESS;
        return bound.getValue() >= 0 && InputConstants.isKeyDown(window, bound.getValue());
    }
}
