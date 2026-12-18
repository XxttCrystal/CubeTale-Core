package com.xxttcrystal.cube_tale_magic_lib.item;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.player.PlayerGameplayPayloadEvent;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModItems;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.network.RegistryFriendlyByteBuf;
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

/** Creative codex editing, bound to the held inventory slot and a snapshot of the opened book. */
public final class SpellBookEditing {
    private record OpenBook(int slot, ItemStack snapshot) {}
    private static final Map<ServerPlayer, OpenBook> OPEN_BOOKS = new WeakHashMap<>();

    private SpellBookEditing() {}

    /** Server-side snapshot of the actual opened book, including any extra item components. */
    public static void open(ServerPlayer player, InteractionHand hand, ItemStack stack) {
        if (player.getAbilities().instabuild) {
            int slot = hand == InteractionHand.OFF_HAND ? 40 : player.getInventory().selected;
            OPEN_BOOKS.put(player, new OpenBook(slot, stack.copy()));
        } else OPEN_BOOKS.remove(player);
    }

    public record Payload(int slot, ResourceLocation spell, int previousLevel, int level) implements CustomPacketPayload {
        public static final Type<Payload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "edit_book_level"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Payload> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Payload::slot, ResourceLocation.STREAM_CODEC, Payload::spell,
                ByteBufCodecs.VAR_INT, Payload::previousLevel, ByteBufCodecs.VAR_INT, Payload::level, Payload::new);
        public Type<Payload> type() { return TYPE; }
    }

    public static void register(IEventBus bus) { bus.addListener(SpellBookEditing::registerPayloads); }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(Payload.TYPE, Payload.CODEC, (payload, context) -> context.enqueueWork(() -> {
            if (context.player() instanceof ServerPlayer player && PlayerGameplayPayloadEvent.allows(player, payload)) apply(player, payload);
        }));
    }

    public static void send(Payload payload) { PacketDistributor.sendToServer(payload); }

    /** Returns false without changing anything when the player/book/range no longer matches. */
    public static boolean apply(ServerPlayer player, Payload payload) {
        if (!player.getAbilities().instabuild || (payload.slot() != 40 && payload.slot() != player.getInventory().selected)) return false;
        OpenBook opened = OPEN_BOOKS.get(player);
        if (opened == null || opened.slot() != payload.slot()) return false;
        var stack = player.getInventory().getItem(payload.slot());
        if (!stack.is(ModItems.SPELL_CODEX.get()) || stack.getCount() != opened.snapshot().getCount()
                || !ItemStack.isSameItemSameComponents(stack, opened.snapshot())) return false;
        var holder = ModItems.spellOf(stack).orElse(null);
        if (holder == null || !holder.key().location().equals(payload.spell()) || ModItems.spellLevel(stack) != payload.previousLevel()) return false;
        var props = holder.value().properties();
        if (payload.level() < props.level() || payload.level() > props.maxLevel()) return false;
        stack.set(ModItems.SPELL_LEVEL.get(), payload.level());
        OPEN_BOOKS.put(player, new OpenBook(payload.slot(), stack.copy()));
        player.getInventory().setChanged();
        player.containerMenu.broadcastChanges();
        player.inventoryMenu.broadcastChanges();
        return true;
    }
}
