package com.xxttcrystal.cube_tale_magic_lib.client.spell;

import com.mojang.blaze3d.platform.InputConstants;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastMode;
import com.xxttcrystal.cube_tale_magic_lib.item.HandheldStudyItem;
import com.xxttcrystal.cube_tale_magic_lib.item.ManaBraceletItem;
import com.xxttcrystal.cube_tale_magic_lib.mixin.client.MinecraftUseAccessor;
import com.xxttcrystal.cube_tale_magic_lib.spell.SpellNetwork;
import com.xxttcrystal.cube_tale_magic_lib.spell.ActiveSpellSlots;
import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import com.xxttcrystal.cube_tale_magic_lib.spell.cast.BraceletModeInput;
import com.xxttcrystal.cube_tale_magic_lib.spell.cast.CastInput;
import javax.annotation.Nullable;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.npc.Npc;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * Client input for casting: the cast key (default V), empty-hand right click when the worn bracelet is in hand mode,
 * spell foci on right click, and the bracelet mode key (default right Shift, also inside container screens on a
 * hovered bracelet). While in hand mode and aiming at something interactable, right click still casts and the cast
 * key performs the vanilla interaction instead; a hint under the crosshair says so. During an ordinary chant or a
 * continuous channel, either input's next physical press cancels before any interaction or new cast.
 */
@EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT)
public final class CastInputClient {
    public static final KeyMapping CAST = new KeyMapping("key.cube_tale_magic_lib.cast", KeyConflictContext.IN_GAME,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V, SpellKeys.CATEGORY);
    /** The mod's first control key; switches the bracelet mode. Works in game and inside container screens. */
    public static final KeyMapping MODE = new KeyMapping("key.cube_tale_magic_lib.bracelet_mode", KeyConflictContext.UNIVERSAL,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_SHIFT, SpellKeys.CATEGORY);
    /** Blocks and entities that count as interactable for the hint (in addition to the built-in checks). */
    public static final TagKey<Block> INTERACTABLE_BLOCKS = TagKey.create(Registries.BLOCK, id("cast_interactable"));
    public static final TagKey<EntityType<?>> INTERACTABLE_ENTITIES = TagKey.create(Registries.ENTITY_TYPE, id("cast_interactable"));

    /** Trigger whose press was sent and whose release is still owed, or null. */
    @Nullable
    private static CastInput.Trigger holding;
    /** Set while the cast key runs the vanilla use logic, so our right-click interception lets it through. */
    private static boolean interacting;
    /** Physical presses are independent: either input can cancel while the other is still held. */
    private static boolean castHandled, useHandled, suppressUseUntilRelease;
    private static boolean holdingAcknowledged;
    private static int pendingRequestId;
    @Nullable
    private static ClientLevel inputLevel;

    private CastInputClient() {}

    private static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, path); }

    @EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    static final class Registration {
        @SubscribeEvent
        static void keys(RegisterKeyMappingsEvent event) {
            event.register(CAST);
            event.register(MODE);
        }

        @SubscribeEvent
        static void layers(RegisterGuiLayersEvent event) {
            event.registerAbove(VanillaGuiLayers.CROSSHAIR, id("cast_interact_hint"), CastInputClient::renderHint);
        }
    }

    // ---------------------------------------------------------------- state helpers

    @Nullable
    private static ManaBraceletItem.Mode wornMode() {
        var player = Minecraft.getInstance().player;
        return player == null ? null : ManaBraceletItem.wornMode(player);
    }

    private static boolean handMode() {
        var player = Minecraft.getInstance().player;
        return player != null && player.getMainHandItem().isEmpty()
                && !(player.getOffhandItem().getItem() instanceof HandheldStudyItem)
                && wornMode() == ManaBraceletItem.Mode.HAND;
    }

    /** Whether the crosshair is on a block or entity that vanilla right click would interact with. */
    public static boolean aimingAtInteractable() {
        Minecraft mc = Minecraft.getInstance();
        HitResult hit = mc.hitResult;
        if (hit == null || mc.level == null) return false;
        if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK)
            return isInteractable(mc.level, block.getBlockPos());
        if (hit instanceof EntityHitResult entityHit && hit.getType() == HitResult.Type.ENTITY) {
            Entity e = entityHit.getEntity();
            return e instanceof Npc || e instanceof AbstractHorse || e instanceof ItemFrame || e instanceof ArmorStand
                    || e instanceof AbstractMinecart || e instanceof Boat || e.getType().is(INTERACTABLE_ENTITIES);
        }
        return false;
    }

    /**
     * Whether right clicking the block does something: a menu, a block entity (lecterns, chests, modded machines),
     * the {@code cast_interactable} tag (this mod's mirror, observatory, study blocks, vanilla workstations) or a
     * vanilla toggle (doors, trapdoors, buttons, gates, beds, levers).
     */
    public static boolean isInteractable(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.getMenuProvider(level, pos) != null || state.hasBlockEntity() || state.is(INTERACTABLE_BLOCKS)
                || state.is(BlockTags.DOORS) || state.is(BlockTags.TRAPDOORS) || state.is(BlockTags.BUTTONS)
                || state.is(BlockTags.FENCE_GATES) || state.is(BlockTags.BEDS) || state.getBlock() instanceof LeverBlock;
    }

    /** Hand mode + something interactable under the crosshair: the cast key interacts instead of casting. */
    public static boolean castKeyInteracts() {
        var player = Minecraft.getInstance().player;
        return player != null && !fixedSelected(player) && handMode() && aimingAtInteractable();
    }

    private static boolean fixedSelected(net.minecraft.world.entity.player.Player player) {
        return ActiveSpellSlots.entry(player, ActiveSpellSlots.selected(player))
                .map(ActiveSpellSlots.Entry::characterSkill).orElse(false);
    }

    // ---------------------------------------------------------------- input

    @SubscribeEvent
    public static void key(InputEvent.Key event) {
        if (event.getAction() == GLFW.GLFW_PRESS) {
            var key = InputConstants.getKey(event.getKey(), event.getScanCode());
            physicalPress(CAST.isActiveAndMatches(key), Minecraft.getInstance().options.keyUse.isActiveAndMatches(key));
        }
    }

    @SubscribeEvent
    public static void mouse(InputEvent.MouseButton.Pre event) {
        if (event.getAction() == GLFW.GLFW_PRESS) {
            var key = InputConstants.Type.MOUSE.getOrCreate(event.getButton());
            physicalPress(CAST.isActiveAndMatches(key), Minecraft.getInstance().options.keyUse.isActiveAndMatches(key));
        }
    }

    private static void syncInputLevel() {
        var level = Minecraft.getInstance().level;
        if (inputLevel == level) return;
        inputLevel = level;
        holding = null;
        holdingAcknowledged = false;
        pendingRequestId = 0;
        castHandled = useHandled = suppressUseUntilRelease = false;
    }

    private static boolean emergencySelected(net.minecraft.world.entity.player.Player player) {
        return CastInput.emergencySelected(player, ClientSpellState.marker(player).map(ClientSpellState.Marker::spell).orElse(null));
    }

    private static void physicalPress(boolean cast, boolean use) {
        if (!cast && !use) return;
        syncInputLevel();
        Minecraft mc = Minecraft.getInstance();
        if (cast && mc.player != null && mc.screen == null && emergencySelected(mc.player)) {
            castHandled = false;
            if (use) useHandled = suppressUseUntilRelease = true;
            return;
        }
        if (mc.player == null || mc.screen != null
                || com.xxttcrystal.cube_tale_magic_lib.api.effect.ActionRestrictions.stunned(mc.player)) return;
        // If both bindings share this press, use owns it; the queued CAST click must not cancel the cast it starts.
        if (cast) castHandled = use;
        if (use) {
            useHandled = false;
            suppressUseUntilRelease = false;
        }
        // Also works when vanilla is already using an item and won't call startUseItem this tick.
        boolean cancelled = cancelTapCast();
        if (!cancelled && holding != null && !holdingAcknowledged) {
            // A second physical press may beat the first cast's server marker. Let the server decide whether
            // to cancel; retain the original held trigger so a charged spell still gets its real release.
            CastInput.send(Minecraft.getInstance().player, true, holding);
            cancelled = true;
        }
        if (cancelled) {
            if (cast) castHandled = true;
            if (use) useHandled = suppressUseUntilRelease = true;
        }
    }

    private static boolean tapMode(CastMode mode) {
        return mode == CastMode.CHANT_RELEASE || mode == CastMode.CONTINUOUS;
    }

    private static boolean tapCasting() {
        var player = Minecraft.getInstance().player;
        return player != null && ClientSpellState.marker(player)
                .filter(marker -> tapMode(marker.spell().properties().mode())).isPresent();
    }

    private static boolean cancelTapCast() {
        var player = Minecraft.getInstance().player;
        if (player == null) return false;
        var marker = ClientSpellState.marker(player)
                .filter(value -> tapMode(value.spell().properties().mode())).orElse(null);
        if (marker == null) return false;
        PacketDistributor.sendToServer(new SpellNetwork.ControlPayload(marker.castId(), false));
        // A cancelled tap cast no longer owes an unnumbered release that could affect a later charge.
        holding = null;
        return true;
    }

    private static void suppressUse(InputEvent.InteractionKeyMappingTriggered event) {
        event.setCanceled(true);
        event.setSwingHand(false);
    }

    /** Empty-hand right click in hand mode, or right click with a spell focus: cast instead of the vanilla use. */
    @SubscribeEvent
    public static void rightClick(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isUseItem() || interacting) return;
        syncInputLevel();
        var player = Minecraft.getInstance().player;
        if (player == null) return;
        // Apply to both hands, including repeats after the server has removed the cast marker.
        if (suppressUseUntilRelease) {
            suppressUse(event);
            return;
        }
        if (event.getHand() != InteractionHand.MAIN_HAND) return;
        if (!useHandled) {
            useHandled = true;
            if (cancelTapCast()) {
                suppressUseUntilRelease = true;
                suppressUse(event);
                return;
            }
        } else if (tapCasting()) {
            // This is still the original press (e.g. a core's vanilla use retry), never a cancellation.
            suppressUseUntilRelease = true;
            suppressUse(event);
            return;
        }
        CastInput.Trigger trigger = CastInput.isFocus(player.getMainHandItem()) ? CastInput.Trigger.FOCUS
                : (handMode() || fixedSelected(player) && player.getMainHandItem().isEmpty()
                && !(player.getOffhandItem().getItem() instanceof HandheldStudyItem) && !aimingAtInteractable())
                ? CastInput.Trigger.HAND : null;
        if (trigger == null) return;
        suppressUseUntilRelease = true;
        suppressUse(event);
        // Holding right click repeats this event every few ticks; only the first press starts a cast.
        if (holding == null) press(trigger);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        syncInputLevel();
        if (mc.player == null) {
            holding = null;
            castHandled = useHandled = suppressUseUntilRelease = false;
            while (CAST.consumeClick()) {}
            return;
        }
        if (holding != null && ClientSpellState.marker(mc.player).isPresent()) holdingAcknowledged = true;
        // Drain screen-time clicks too, so closing a menu cannot replay a cast/cancellation.
        while (CAST.consumeClick()) {
            if (mc.screen == null && !castHandled && emergencySelected(mc.player)) {
                castHandled = true;
                CastInput.send(mc.player, true, CastInput.Trigger.KEY);
                continue;
            }
            if (mc.screen != null || castHandled) continue;
            if (com.xxttcrystal.cube_tale_magic_lib.api.effect.ActionRestrictions.stunned(mc.player)) {
                CastInput.send(mc.player, true, CastInput.Trigger.KEY);
                continue;
            }
            castHandled = true;
            if (cancelTapCast()) continue;
            if (castKeyInteracts()) {
                interacting = true;
                try {
                    ((MinecraftUseAccessor) mc).cube_tale_magic_lib$startUseItem();
                } finally {
                    interacting = false;
                }
            } else if (holding == null) {
                press(CastInput.Trigger.KEY);
            }
        }
        if (mc.screen == null) {
            while (MODE.consumeClick()) toggleInGame();
        } else {
            castHandled = useHandled = suppressUseUntilRelease = true;
        }
        // Report physical release once; the server applies it only to held-charge spells.
        if (holding != null && !(mc.screen == null && keyFor(holding).isDown())) {
            CastInput.sendRelease(mc.player, holding, pendingRequestId);
            holding = null;
            pendingRequestId = 0;
        }
        if (mc.screen == null) {
            if (!CAST.isDown()) castHandled = false;
            if (!mc.options.keyUse.isDown()) useHandled = suppressUseUntilRelease = false;
        }
    }

    private static KeyMapping keyFor(CastInput.Trigger trigger) {
        return trigger == CastInput.Trigger.KEY ? CAST : Minecraft.getInstance().options.keyUse;
    }

    private static void press(CastInput.Trigger trigger) {
        holding = trigger;
        // Instant spells never send a chant marker; they must not reserve a later interaction as a cancellation.
        var player = Minecraft.getInstance().player;
        var spell = ActiveSpellSlots.entry(player, ActiveSpellSlots.selected(player))
                .map(slot -> Spells.REGISTRY.get(slot.spell())).orElse(null);
        holdingAcknowledged = spell == null || spell.properties().mode() == CastMode.INSTANT;
        pendingRequestId = CastInput.sendPress(player, trigger);
    }

    /** Server processing, including rejection or instant completion, ends the marker-delivery window. */
    public static void acknowledge(int requestId) {
        if (requestId == pendingRequestId) holdingAcknowledged = true;
    }

    /** In game: held bracelet (main hand first), else the worn one. */
    private static void toggleInGame() {
        var player = Minecraft.getInstance().player;
        for (InteractionHand hand : InteractionHand.values()) {
            if (ManaBraceletItem.isBracelet(player.getItemInHand(hand))) {
                BraceletModeInput.send(BraceletModeInput.Target.HAND, hand.ordinal());
                return;
            }
        }
        if (ManaBraceletItem.wearing(player)) BraceletModeInput.send(BraceletModeInput.Target.WORN, 0);
    }

    /** Inside a container screen: the hovered bracelet, else held, else worn. */
    @SubscribeEvent
    public static void screenKey(ScreenEvent.KeyPressed.Pre event) {
        if (!MODE.isActiveAndMatches(InputConstants.getKey(event.getKeyCode(), event.getScanCode()))) return;
        if (!(event.getScreen() instanceof AbstractContainerScreen<?> screen)) return;
        var slot = screen.getSlotUnderMouse();
        if (slot != null && ManaBraceletItem.isBracelet(slot.getItem())) {
            // The creative screen's menu only exists on the client: address player inventory slots directly.
            if (screen instanceof CreativeModeInventoryScreen) {
                if (!(slot.container instanceof Inventory)) return;
                BraceletModeInput.send(BraceletModeInput.Target.INVENTORY, slot.getContainerSlot());
            } else {
                BraceletModeInput.send(BraceletModeInput.Target.MENU_SLOT, slot.index);
            }
            event.setCanceled(true);
            return;
        }
        toggleInGame();
        event.setCanceled(true);
    }

    // ---------------------------------------------------------------- hint

    /** "[V] Interact" under the crosshair while the cast key interacts. */
    private static void renderHint(GuiGraphics graphics, net.minecraft.client.DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.screen != null || tapCasting() || !castKeyInteracts()) return;
        var font = mc.font;
        Component key = CAST.getTranslatedKeyMessage();
        Component text = Component.translatable("spell.cube_tale_magic_lib.cast.interact_hint");
        // Key cap: 1 px outline, lit face, 1 px darker bottom lip; the 8 px glyph fits inside the face.
        int capW = font.width(key) + 5, capH = 12, total = capW + 4 + font.width(text);
        int x = graphics.guiWidth() / 2 - total / 2, y = graphics.guiHeight() / 2 + 10;
        graphics.fill(x - 3, y - 2, x + total + 3, y + capH + 2, 0xA0100820);
        graphics.fill(x, y, x + capW, y + capH, 0xFF120C26);
        graphics.fill(x + 1, y + 1, x + capW - 1, y + capH - 1, 0xFF7A60D6);
        graphics.fill(x + 1, y + 1, x + capW - 1, y + capH - 2, 0xFFB8A8FF);
        graphics.drawString(font, key, x + 3, y + 2, 0xFF22164A, false);
        graphics.drawString(font, text, x + capW + 4, y + 2, 0xFFD8CCFF, true);
    }
}
