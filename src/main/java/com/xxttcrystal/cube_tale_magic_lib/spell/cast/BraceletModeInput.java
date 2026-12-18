package com.xxttcrystal.cube_tale_magic_lib.spell.cast;

import com.xxttcrystal.cube_tale_magic_lib.api.player.PlayerGameplayPayloadEvent;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.item.ManaBraceletItem;
import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Switching a mana bracelet between key casting and empty-hand casting with the mode key (default right Shift).
 * Target, in the client's priority order: the bracelet under the cursor in a container screen (as a menu slot, or as
 * a player-inventory index for the creative screen whose menu exists only on the client), a held bracelet, the worn
 * one. The server checks the target really is a bracelet before toggling.
 */
public final class BraceletModeInput {
    public enum Target {
        MENU_SLOT, INVENTORY, HAND, WORN;
        static final StreamCodec<ByteBuf, Target> CODEC = ByteBufCodecs.idMapper(i -> values()[i], Target::ordinal);
    }

    private BraceletModeInput() {}

    public static void register(IEventBus modBus) { modBus.addListener(BraceletModeInput::registerPayloads); }

    /** {@code index}: menu slot / inventory index, or hand ordinal; unused for {@link Target#WORN}. */
    public record TogglePayload(Target target, int index) implements CustomPacketPayload {
        public static final Type<TogglePayload> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "bracelet_mode"));
        public static final StreamCodec<RegistryFriendlyByteBuf, TogglePayload> CODEC = StreamCodec.composite(
                Target.CODEC.cast(), TogglePayload::target, ByteBufCodecs.VAR_INT, TogglePayload::index, TogglePayload::new);

        public Type<TogglePayload> type() { return TYPE; }
    }

    public static void send(Target target, int index) { PacketDistributor.sendToServer(new TogglePayload(target, index)); }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TogglePayload.TYPE, TogglePayload.CODEC, BraceletModeInput::handle);
    }

    private static void handle(TogglePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player && PlayerGameplayPayloadEvent.allows(player, payload))
                toggle(player, payload.target(), payload.index());
        });
    }

    /** Toggles the targeted bracelet; returns the new mode, or {@code null} when the target holds no bracelet. */
    public static ManaBraceletItem.Mode toggle(ServerPlayer player, Target target, int index) {
        ItemStack stack = switch (target) {
            case MENU_SLOT -> index >= 0 && index < player.containerMenu.slots.size()
                    ? player.containerMenu.getSlot(index).getItem() : ItemStack.EMPTY;
            case INVENTORY -> index >= 0 && index < player.getInventory().getContainerSize()
                    ? player.getInventory().getItem(index) : ItemStack.EMPTY;
            case HAND -> index >= 0 && index < InteractionHand.values().length
                    ? player.getItemInHand(InteractionHand.values()[index]) : ItemStack.EMPTY;
            case WORN -> ManaBraceletItem.worn(player).map(r -> r.stack()).orElse(ItemStack.EMPTY);
        };
        if (!ManaBraceletItem.isBracelet(stack)) return null;
        ManaBraceletItem.Mode mode = ManaBraceletItem.mode(stack).toggled();
        ManaBraceletItem.setMode(stack, mode);
        if (target == Target.MENU_SLOT) player.containerMenu.broadcastChanges();
        player.displayClientMessage(Component.translatable("item.cube_tale_magic_lib.mana_bracelet.switched", mode.label())
                .withStyle(ChatFormatting.LIGHT_PURPLE), true);
        return mode;
    }
}
