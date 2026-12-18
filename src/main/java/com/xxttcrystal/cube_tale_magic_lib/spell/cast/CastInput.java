package com.xxttcrystal.cube_tale_magic_lib.spell.cast;

import com.xxttcrystal.cube_tale_magic_lib.spell.SpellNetwork;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.player.PlayerGameplayPayloadEvent;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastControl;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastFailure;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastMode;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastResult;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.Spell;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCaster;
import com.xxttcrystal.cube_tale_magic_lib.item.ManaBraceletItem;
import com.xxttcrystal.cube_tale_magic_lib.item.HandheldStudyItem;
import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import com.xxttcrystal.cube_tale_magic_lib.spell.ActiveSpellSlots;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CharacterSkills;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastOptions;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.entity.player.Player;
import io.netty.buffer.ByteBuf;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Casting the selected spell-bar spell: the cast key or an empty-hand right click (both need a worn mana bracelet),
 * or right click with a spell focus (item tag {@code cube_tale_magic_lib:spell_foci}, no bracelet needed). The client
 * reports press / release. The server validates the slot and carrier, then applies pipeline checks for the slot source.
 */
public final class CastInput {
    private static int nextRequestId;
    private static final Map<Trigger, Integer> CLIENT_PRESS_IDS = new EnumMap<>(Trigger.class);
    private static final Map<ServerPlayer, HeldCharge> HELD_CHARGES = new WeakHashMap<>();

    private record HeldCharge(Trigger trigger, int requestId, int castId) {}
    /** Items that cast the selected spell on right click without a bracelet. */
    public static final TagKey<Item> SPELL_FOCI = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "spell_foci"));

    public enum Trigger {
        KEY, HAND, FOCUS;
        static final StreamCodec<ByteBuf, Trigger> CODEC = ByteBufCodecs.idMapper(i -> values()[i], Trigger::ordinal);
    }

    private CastInput() {}

    public static void register(IEventBus modBus) { modBus.addListener(CastInput::registerPayloads); }

    public static boolean isFocus(ItemStack stack) { return !stack.isEmpty() && stack.is(SPELL_FOCI); }

    /** Press starts or cancels a chant/channel; physical release only releases a held charge. */
    public record CastPayload(boolean pressed, Trigger trigger, int requestId, UUID revision) implements CustomPacketPayload {
        public CastPayload(boolean pressed, Trigger trigger) { this(pressed, trigger, 0); }
        public CastPayload(boolean pressed, Trigger trigger, int requestId) {
            this(pressed, trigger, requestId, CharacterSkills.localInputRevision());
        }
        public static final Type<CastPayload> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "cast_selected"));
        public static final StreamCodec<RegistryFriendlyByteBuf, CastPayload> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, CastPayload::pressed, Trigger.CODEC.cast(), CastPayload::trigger,
                ByteBufCodecs.VAR_INT, CastPayload::requestId, UUIDUtil.STREAM_CODEC, CastPayload::revision, CastPayload::new);

        public Type<CastPayload> type() { return TYPE; }
    }

    public static void send(boolean pressed, Trigger trigger) {
        send(pressed, trigger, CharacterSkills.localInputRevision());
    }

    public static void send(Player player, boolean pressed, Trigger trigger) {
        send(pressed, trigger, CharacterSkills.inputRevision(player));
    }

    private static void send(boolean pressed, Trigger trigger, UUID revision) {
        Integer requestId = pressed ? null : CLIENT_PRESS_IDS.remove(trigger);
        PacketDistributor.sendToServer(new CastPayload(pressed, trigger, requestId == null ? 0 : requestId, revision));
    }

    public static void sendRelease(Player player, Trigger trigger, int requestId) {
        CLIENT_PRESS_IDS.remove(trigger, requestId);
        PacketDistributor.sendToServer(new CastPayload(false, trigger, requestId, CharacterSkills.inputRevision(player)));
    }

    /** Correlates a physical press with its server response, including rejected and instant casts. */
    public static int sendPress(Trigger trigger) { return sendPress(trigger, CharacterSkills.localInputRevision()); }

    public static int sendPress(Player player, Trigger trigger) {
        return sendPress(trigger, CharacterSkills.inputRevision(player));
    }

    private static int sendPress(Trigger trigger, UUID revision) {
        if (++nextRequestId == 0) ++nextRequestId;
        CLIENT_PRESS_IDS.put(trigger, nextRequestId);
        PacketDistributor.sendToServer(new CastPayload(true, trigger, nextRequestId, revision));
        return nextRequestId;
    }

    public record AcknowledgedPayload(int requestId) implements CustomPacketPayload {
        public static final Type<AcknowledgedPayload> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "cast_input_ack"));
        public static final StreamCodec<RegistryFriendlyByteBuf, AcknowledgedPayload> CODEC =
                ByteBufCodecs.VAR_INT.map(AcknowledgedPayload::new, AcknowledgedPayload::requestId).cast();
        @Override public Type<AcknowledgedPayload> type() { return TYPE; }
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("5");
        registrar.playToServer(CastPayload.TYPE, CastPayload.CODEC, CastInput::handle);
        registrar.playToClient(AcknowledgedPayload.TYPE, AcknowledgedPayload.CODEC, (payload, context) ->
                context.enqueueWork(() -> com.xxttcrystal.cube_tale_magic_lib.client.spell.CastInputClient
                        .acknowledge(payload.requestId())));
    }

    private static void handle(CastPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) return;
            try {
                if (player.isSpectator() || !PlayerGameplayPayloadEvent.allows(player, payload)) return;
                if (!payload.pressed()) {
                    releaseHeldCharge(player, payload);
                    return;
                }
                boolean emergency = emergencySelected(player);
                if (!CharacterSkills.inputRevision(player).equals(payload.revision())) return;
                if (!emergency && com.xxttcrystal.cube_tale_magic_lib.api.effect.ActionRestrictions.stunned(player)) {
                    SpellNetwork.reject(player);
                    return;
                }
                // A fresh press can arrive before the client receives the cast marker. Cancel before checking
                // the selected slot/carrier; it may have changed since this chant/channel started.
                var active = SpellCaster.activeCast(player).orElse(null);
                if (!emergency && active != null) {
                    if (active.properties().mode() == CastMode.CHANT_RELEASE
                            || active.properties().mode() == CastMode.CONTINUOUS) {
                        if (!SpellCaster.cancel(player, active.castId())) SpellNetwork.reject(player);
                    } else SpellNetwork.reject(player);
                    return;
                }
                CastControl control = castSelected(player, payload.trigger());
                if (control == null) { SpellNetwork.reject(player); return; }
                CastResult result = control.result();
                if (result.succeeded()) {
                    HELD_CHARGES.remove(player);
                    SpellCaster.activeCast(player)
                            .filter(cast -> cast.sessionId().equals(control.sessionId()) && cast.source().usesPlayerInput()
                                    && cast.properties().mode() == CastMode.CHARGE_HOLD)
                            .ifPresent(cast -> HELD_CHARGES.put(player, new HeldCharge(payload.trigger(), payload.requestId(), cast.castId())));
                }
                if (!result.succeeded()) SpellNetwork.reject(player);
                if (!result.succeeded() && result.failureReason().filter(f -> f == CastFailure.CHAIN_TOO_EARLY).isEmpty())
                    player.displayClientMessage(result.message().copy().withStyle(ChatFormatting.RED), true);
            } finally {
                if (payload.pressed() && payload.requestId() != 0)
                    PacketDistributor.sendToPlayer(player, new AcknowledgedPayload(payload.requestId()));
            }
        });
    }

    private static void releaseHeldCharge(ServerPlayer player, CastPayload payload) {
        HeldCharge held = HELD_CHARGES.get(player);
        if (held == null || held.requestId() != payload.requestId() || held.trigger() != payload.trigger()) return;
        HELD_CHARGES.remove(player);
        SpellCaster.activeCast(player).filter(cast -> cast.castId() == held.castId()
                        && cast.source().usesPlayerInput() && cast.properties().mode() == CastMode.CHARGE_HOLD)
                .ifPresent(cast -> SpellCaster.release(player, cast.castId()));
    }

    public static boolean emergencySelected(Player player) {
        return emergencySelected(player, SpellCaster.activeCast(player).map(cast -> cast.spell()).orElse(null));
    }

    public static boolean emergencySelected(Player player, @Nullable Spell active) {
        return ActiveSpellSlots.entry(player, ActiveSpellSlots.selected(player))
                .filter(ActiveSpellSlots.Entry::characterSkill)
                .map(slot -> Spells.REGISTRY.get(slot.spell()))
                .filter(spell -> spell.characterSkill() && CharacterSkills.canUse(player, spell))
                .map(spell -> spell.interruptsCasting() || active != null && spell.canReplaceCast(active)).orElse(false);
    }

    /**
     * Validates the trigger and casts the selected spell. Returns {@code null} after showing its own message (no
     * bracelet, empty slot, wrong trigger state), otherwise the pipeline result.
     */
    public static CastResult cast(ServerPlayer player, Trigger trigger) {
        var control = castSelected(player, trigger);
        return control == null ? null : control.result();
    }

    private static CastControl castSelected(ServerPlayer player, Trigger trigger) {
        var selected = ActiveSpellSlots.entry(player, ActiveSpellSlots.selected(player));
        boolean fixed = selected.map(ActiveSpellSlots.Entry::characterSkill).orElse(false);
        if (!fixed || trigger == Trigger.FOCUS) switch (trigger) {
            case FOCUS -> {
                if (!isFocus(player.getItemInHand(InteractionHand.MAIN_HAND))) return null;
            }
            case HAND -> {
                if (!player.getMainHandItem().isEmpty()
                        || player.getOffhandItem().getItem() instanceof HandheldStudyItem
                        || ManaBraceletItem.wornMode(player) != ManaBraceletItem.Mode.HAND)
                    return null;
            }
            case KEY -> {
                if (!ManaBraceletItem.wearing(player)) {
                    message(player, "spell.cube_tale_magic_lib.cast.no_bracelet");
                    return null;
                }
            }
        }
        if (fixed && trigger == Trigger.HAND && (!player.getMainHandItem().isEmpty()
                || player.getOffhandItem().getItem() instanceof HandheldStudyItem)) return null;
        var spell = selected.flatMap(slot -> Spells.REGISTRY.getHolder(slot.spell()));
        if (spell.isEmpty()) {
            message(player, "spell.cube_tale_magic_lib.cast.empty_slot");
            return null;
        }
        // A spell with a chain registered under the same ID is a multi-segment spell: the bar casts the chain.
        var slot = selected.orElseThrow();
        var chain = Spells.CHAIN_REGISTRY.getHolder(slot.spell());
        if (chain.isPresent()) return SpellCaster.castChainControlled(player, chain.get(), slot.source(), CastOptions.DEFAULT);
        return SpellCaster.castControlled(player, spell.get(), slot.source(), CastOptions.DEFAULT);
    }

    private static void message(ServerPlayer player, String key) {
        player.displayClientMessage(Component.translatable(key).withStyle(ChatFormatting.RED), true);
    }
}
