package com.xxttcrystal.cube_tale_magic_lib.client.spell;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.effect.ActionRestrictions;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.MovementInputUpdateEvent;

@EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT)
public final class StunnedInput {
    private StunnedInput() {}

    @SubscribeEvent
    public static void opening(net.neoforged.neoforge.client.event.ScreenEvent.Opening event) {
        var player = Minecraft.getInstance().player;
        if (player != null && (com.xxttcrystal.cube_tale_magic_lib.effect.ColdEffects.frozen(player)
                || com.xxttcrystal.cube_tale_magic_lib.api.effect.PlayerRescue.downed(player))
                && event.getNewScreen() instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>)
            event.setCanceled(true);
    }

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void movement(MovementInputUpdateEvent event) {
        if (!ActionRestrictions.immobilized(event.getEntity())) return;
        var input = event.getInput();
        input.leftImpulse = input.forwardImpulse = 0;
        input.up = input.down = input.left = input.right = input.jumping = input.shiftKeyDown = false;
        if (event.getEntity().isUsingItem()) event.getEntity().stopUsingItem();
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void interact(InputEvent.InteractionKeyMappingTriggered event) {
        var player = Minecraft.getInstance().player;
        if (player == null || !ActionRestrictions.stunned(player) || (!event.isAttack() && !event.isUseItem())) return;
        event.setSwingHand(false);
        event.setCanceled(true);
    }
}
