package com.xxttcrystal.cube_tale_magic_lib.item;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.Spell;
import net.minecraft.core.Holder;
import net.neoforged.fml.loading.FMLEnvironment;

/**
 * Common-side entry points that need client classes. Calls are only made on the logical client; the client classes
 * are referenced through a nested holder so a dedicated server never loads them.
 */
public final class SpellItemClientHooks {
    private SpellItemClientHooks() {}

    static void openStudy(HandheldStudyItem.Kind kind, net.minecraft.world.InteractionHand hand) {
        if (FMLEnvironment.dist.isClient()) Client.openStudy(kind, hand);
    }

    static void openCodex(Holder<Spell> spell) {
        if (FMLEnvironment.dist.isClient()) Client.openCodex(spell);
    }

    static void openCodex(Holder<Spell> spell, net.minecraft.world.InteractionHand hand, net.minecraft.world.item.ItemStack stack) {
        if (FMLEnvironment.dist.isClient()) Client.openCodex(spell, hand, stack);
    }

    /** Multipliers of the local player for tooltips; registered values on a server. */
    static SpellText.Scale viewerScale() {
        return FMLEnvironment.dist.isClient() ? Client.viewerScale() : SpellText.Scale.REGISTERED;
    }

    /** Display name of the cast key binding (default V); a literal "V" on a server. */
    static net.minecraft.network.chat.Component castKeyName() {
        return FMLEnvironment.dist.isClient() ? Client.keyName(true) : net.minecraft.network.chat.Component.literal("V");
    }

    /** Display name of the bracelet mode key binding (default right Shift). */
    static net.minecraft.network.chat.Component modeKeyName() {
        return FMLEnvironment.dist.isClient() ? Client.keyName(false) : net.minecraft.network.chat.Component.literal("Right Shift");
    }

    /** Whether Ctrl is held on the client (tooltips show formulas). */
    static boolean controlDown() {
        return FMLEnvironment.dist.isClient() && Client.controlDown();
    }

    /** Whether the local player knows the spell; true on a server (tooltips there are never shown). */
    static boolean viewerKnows(Spell spell) {
        return !FMLEnvironment.dist.isClient() || Client.viewerKnows(spell);
    }

    private static final class Client {
        static void openStudy(HandheldStudyItem.Kind kind, net.minecraft.world.InteractionHand hand) {
            net.minecraft.client.Minecraft.getInstance().setScreen(kind == HandheldStudyItem.Kind.MIRROR
                    ? new com.xxttcrystal.cube_tale_magic_lib.client.learning.MirrorScreen(hand)
                    : new com.xxttcrystal.cube_tale_magic_lib.client.learning.ObservatoryScreen(hand));
        }

        static net.minecraft.network.chat.Component keyName(boolean cast) {
            var key = cast ? com.xxttcrystal.cube_tale_magic_lib.client.spell.CastInputClient.CAST
                    : com.xxttcrystal.cube_tale_magic_lib.client.spell.CastInputClient.MODE;
            return key.getTranslatedKeyMessage();
        }

        static boolean controlDown() { return net.minecraft.client.gui.screens.Screen.hasControlDown(); }

        static boolean viewerKnows(Spell spell) {
            var player = net.minecraft.client.Minecraft.getInstance().player;
            return player == null || com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge.knows(player, spell);
        }

        static void openCodex(Holder<Spell> spell) {
            net.minecraft.client.Minecraft.getInstance().setScreen(
                    new com.xxttcrystal.cube_tale_magic_lib.client.codex.SpellCodexScreen(spell));
        }

        static void openCodex(Holder<Spell> spell, net.minecraft.world.InteractionHand hand, net.minecraft.world.item.ItemStack stack) {
            var mc = net.minecraft.client.Minecraft.getInstance();
            int slot = hand == net.minecraft.world.InteractionHand.OFF_HAND ? 40 : mc.player.getInventory().selected;
            mc.setScreen(new com.xxttcrystal.cube_tale_magic_lib.client.codex.SpellCodexScreen(spell, slot,
                    com.xxttcrystal.cube_tale_magic_lib.registry.ModItems.spellLevel(stack)));
        }

        static SpellText.Scale viewerScale() {
            return SpellText.Scale.of(net.minecraft.client.Minecraft.getInstance().player);
        }
    }
}
