package com.xxttcrystal.cube_tale_magic_lib.spell;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCastContext;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellChain;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellTarget;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellForms;
import com.xxttcrystal.cube_tale_magic_lib.spell.ActiveSpellSlots;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.world.entity.player.Player;
import com.xxttcrystal.cube_tale_magic_lib.api.form.PlayerForms;
import com.xxttcrystal.cube_tale_magic_lib.api.player.PlayerGameplayPayloadEvent;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastSource;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Spell packets. The server sends the owner's full state on change and chant markers on start, speed change and end;
 * clients extrapolate progress between markers, so channels never send per-tick packets.
 */
public final class SpellNetwork {
    private SpellNetwork() {}

    public static void register(IEventBus modBus) { modBus.addListener(SpellNetwork::registerPayloads); }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        var registrar = event.registrar("6");
        registrar.playToClient(StatePayload.TYPE, StatePayload.CODEC, (payload, context) ->
                context.enqueueWork(() -> com.xxttcrystal.cube_tale_magic_lib.client.spell.ClientSpellState.applyState(payload)));
        registrar.playToClient(MarkerPayload.TYPE, MarkerPayload.CODEC, (payload, context) ->
                context.enqueueWork(() -> com.xxttcrystal.cube_tale_magic_lib.client.spell.ClientSpellState.applyMarker(payload)));
        registrar.playToClient(MarkerEndPayload.TYPE, MarkerEndPayload.CODEC, (payload, context) ->
                context.enqueueWork(() -> com.xxttcrystal.cube_tale_magic_lib.client.spell.ClientSpellState.applyMarkerEnd(payload)));
        registrar.playToClient(IndicatorFlashPayload.TYPE, IndicatorFlashPayload.CODEC, (payload, context) ->
                context.enqueueWork(() -> com.xxttcrystal.cube_tale_magic_lib.client.spell.ClientSpellState.applyFlash(payload)));
        registrar.playToClient(RejectedPayload.TYPE, RejectedPayload.CODEC, (payload, context) -> context.enqueueWork(() ->
                com.xxttcrystal.cube_tale_magic_lib.client.spell.SpellIcons.reject(payload.spell())));
        registrar.playToServer(ControlPayload.TYPE, ControlPayload.CODEC, SpellNetwork::handleControl);
        registrar.playToServer(FormCyclePayload.TYPE, FormCyclePayload.CODEC, SpellFormService::handle);
    }

    static void sendState(ServerPlayer player) {
        SpellCasterData data = SpellAttachments.existing(player);
        long now = SpellPipeline.now(player);
        List<Cooldown> cooldowns = new ArrayList<>();
        List<ChargeView> charges = new ArrayList<>();
        List<FormView> forms = new ArrayList<>();
        Optional<ChainView> chain = Optional.empty();
        Optional<ChainView> companion = Optional.empty();
        if (data != null) {
            data.spellCooldowns.forEach((id, expiry) -> {
                if (expiry > now) cooldowns.add(new Cooldown(id, false, (int) (expiry - now), data.cooldownTotals.getOrDefault(id, 0)));
            });
            data.chainCooldowns.forEach((id, expiry) -> {
                if (expiry > now) cooldowns.add(new Cooldown(id, true, (int) (expiry - now), data.cooldownTotals.getOrDefault(id, 0)));
            });
            data.charges.forEach((id, state) -> {
                var holder = com.xxttcrystal.cube_tale_magic_lib.registry.Spells.REGISTRY.getHolder(id);
                if (holder.isEmpty() || !holder.get().value().properties().hasCharges()) return;
                var status = SpellPipeline.charges(player, holder.get());
                charges.add(new ChargeView(id, status.current(), status.max(), status.rechargeRemaining(),
                        status.rechargeTotal(), status.intervalRemaining(), status.intervalTotal()));
            });
            data.spellForms.forEach((id, index) -> {
                var holder = com.xxttcrystal.cube_tale_magic_lib.registry.Spells.REGISTRY.getHolder(id);
                if (holder.isPresent()) forms.add(new FormView(id, SpellForms.clamp(holder.get().value(), index)));
            });
            chain = view(data.chain, now);
            companion = view(data.companion, now);
        }
        PacketDistributor.sendToPlayer(player, new StatePayload(cooldowns, chain, charges, forms, companion));
    }

    private static Optional<ChainView> view(SpellCasterData.ChainState state, long now) {
        return state == null ? Optional.empty() : Optional.of(new ChainView(state.chainId, state.node, state.segments,
                (int) Math.max(0, state.deadline - now), state.casting, state.source == CastSource.FORM,
                (int) Math.max(0, state.earliest - now)));
    }

    public static void requestFormCycle(int direction) {
        PacketDistributor.sendToServer(new FormCyclePayload(direction));
    }

    public static void requestFormCycle(Player player, int direction) {
        PacketDistributor.sendToServer(new FormCyclePayload(direction, PlayerForms.revision(player)));
    }

    static void sendMarker(LivingEntity caster, SpellCastContext context) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(caster, marker(caster, context));
    }

    static void sendMarkerTo(ServerPlayer viewer, LivingEntity caster, SpellCastContext context) {
        PacketDistributor.sendToPlayer(viewer, marker(caster, context));
    }

    private static MarkerPayload marker(LivingEntity caster, SpellCastContext context) {
        return new MarkerPayload(caster.getId(), context.castId(), SpellPipeline.key(context.spellHolder()),
                (float) context.progress(), (float) context.speed(), (float) context.chantLength(), context.target(),
                Optional.ofNullable(context.fixedAimPoint()), context.aimYaw(), context.formIndex());
    }

    static void sendMarkerEnd(LivingEntity caster, int castId) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(caster, new MarkerEndPayload(caster.getId(), castId));
    }

    /** Flashes an instant spell's indicators at the caster's feet and facing at the moment it resolved. */
    static void sendIndicatorFlash(LivingEntity caster, SpellCastContext context) {
        PacketDistributor.sendToPlayersTrackingEntityAndSelf(caster, new IndicatorFlashPayload(caster.getId(),
                SpellPipeline.key(context.spellHolder()), caster.getX(), caster.getY(), caster.getZ(), context.aimYaw(),
                Optional.ofNullable(context.fixedAimPoint()), context.target(), context.formIndex()));
    }

    /** Client control for later key bindings; the server only acts on the sender's own matching cast. */
    private static void handleControl(ControlPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player) || !PlayerGameplayPayloadEvent.allows(player, payload)) return;
            var active = SpellPipeline.active(player).orElse(null);
            if (active == null || active.castId() != payload.castId()) return;
            if (payload.release()) SpellPipeline.release(player, payload.castId());
            else if (!SpellPipeline.cancel(player, payload.castId())) reject(player);
        });
    }

    public record RejectedPayload(ResourceLocation spell) implements CustomPacketPayload {
        public static final Type<RejectedPayload> TYPE = new Type<>(id("cast_rejected"));
        static final StreamCodec<RegistryFriendlyByteBuf, RejectedPayload> CODEC = ResourceLocation.STREAM_CODEC
                .map(RejectedPayload::new, RejectedPayload::spell).cast();
        @Override public Type<RejectedPayload> type() { return TYPE; }
    }

    public static void reject(ServerPlayer player) {
        ActiveSpellSlots.entry(player, ActiveSpellSlots.selected(player)).ifPresent(slot ->
                PacketDistributor.sendToPlayer(player, new RejectedPayload(slot.spell())));
    }

    public record Cooldown(ResourceLocation id, boolean chain, int remaining, int total) {
        static final StreamCodec<FriendlyByteBuf, Cooldown> CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, Cooldown::id, ByteBufCodecs.BOOL, Cooldown::chain,
                ByteBufCodecs.VAR_INT, Cooldown::remaining, ByteBufCodecs.VAR_INT, Cooldown::total, Cooldown::new);
    }

    public record ChainView(ResourceLocation id, int node, int segments, int remaining, boolean casting, boolean fromForm,
                            int minimumRemaining) {
        public ChainView(ResourceLocation id, int node, int segments, int remaining, boolean casting, boolean fromForm) {
            this(id, node, segments, remaining, casting, fromForm, Integer.MAX_VALUE);
        }
        public ChainView(ResourceLocation id, int node, int segments, int remaining, boolean casting) {
            this(id, node, segments, remaining, casting, false);
        }

        /** A refresh moves the deadline without moving a previously reached minimum. */
        public long earliest(long receivedAt, SpellChain.Node step) {
            return receivedAt + Math.min(minimumRemaining, remaining - step.ticks() + step.minTicks());
        }

        static final StreamCodec<FriendlyByteBuf, ChainView> CODEC = StreamCodec.of((buf, v) -> {
            buf.writeResourceLocation(v.id());
            buf.writeVarInt(v.node());
            buf.writeVarInt(v.segments());
            buf.writeVarInt(v.remaining());
            buf.writeBoolean(v.casting());
            buf.writeBoolean(v.fromForm());
            buf.writeVarInt(v.minimumRemaining());
        }, buf -> new ChainView(buf.readResourceLocation(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                buf.readBoolean(), buf.readBoolean(), buf.readVarInt()));
    }

    public record ChargeView(ResourceLocation id, int current, int max, int rechargeRemaining, int rechargeTotal,
                             int intervalRemaining, int intervalTotal) {
        static final StreamCodec<FriendlyByteBuf, ChargeView> CODEC = StreamCodec.of((buf, value) -> {
            buf.writeResourceLocation(value.id());
            buf.writeVarInt(value.current());
            buf.writeVarInt(value.max());
            buf.writeVarInt(value.rechargeRemaining());
            buf.writeVarInt(value.rechargeTotal());
            buf.writeVarInt(value.intervalRemaining());
            buf.writeVarInt(value.intervalTotal());
        }, buf -> new ChargeView(buf.readResourceLocation(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                buf.readVarInt(), buf.readVarInt(), buf.readVarInt()));
    }

    /** The server-authoritative selected form for one spell. */
    public record FormView(ResourceLocation spell, int form) {
        static final StreamCodec<FriendlyByteBuf, FormView> CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, FormView::spell, ByteBufCodecs.VAR_INT, FormView::form,
                FormView::new);
    }

    public record StatePayload(List<Cooldown> cooldowns, Optional<ChainView> chain, List<ChargeView> charges,
                               List<FormView> forms, Optional<ChainView> companion) implements CustomPacketPayload {
        public StatePayload(List<Cooldown> cooldowns, Optional<ChainView> chain, List<ChargeView> charges, List<FormView> forms) {
            this(cooldowns, chain, charges, forms, Optional.empty());
        }
        public StatePayload(List<Cooldown> cooldowns, Optional<ChainView> chain) { this(cooldowns, chain, List.of()); }
        public StatePayload(List<Cooldown> cooldowns, Optional<ChainView> chain, List<ChargeView> charges) {
            this(cooldowns, chain, charges, List.of());
        }
        public static final Type<StatePayload> TYPE = new Type<>(id("spell_state"));
        public static final StreamCodec<RegistryFriendlyByteBuf, StatePayload> CODEC = StreamCodec.composite(
                Cooldown.CODEC.apply(ByteBufCodecs.list(512)), StatePayload::cooldowns,
                ByteBufCodecs.optional(ChainView.CODEC), StatePayload::chain,
                ChargeView.CODEC.apply(ByteBufCodecs.list(512)), StatePayload::charges,
                FormView.CODEC.apply(ByteBufCodecs.list(512)), StatePayload::forms,
                ByteBufCodecs.optional(ChainView.CODEC), StatePayload::companion, StatePayload::new);

        public Type<StatePayload> type() { return TYPE; }
    }

    public record MarkerPayload(int entityId, int castId, ResourceLocation spell, float progress, float speed,
                                float chantLength, SpellTarget target, Optional<Vec3> aimPoint, float aimYaw,
                                int formIndex) implements CustomPacketPayload {
        public MarkerPayload(int entityId, int castId, ResourceLocation spell, float progress, float speed,
                             float chantLength, SpellTarget target, Optional<Vec3> aimPoint, float aimYaw) {
            this(entityId, castId, spell, progress, speed, chantLength, target, aimPoint, aimYaw, 0);
        }
        public MarkerPayload(int entityId, int castId, ResourceLocation spell, float progress, float speed,
                             float chantLength, SpellTarget target) {
            this(entityId, castId, spell, progress, speed, chantLength, target, Optional.empty(), 0);
        }
        public static final Type<MarkerPayload> TYPE = new Type<>(id("spell_marker"));
        // Seven fields exceed StreamCodec.composite's arity, so the codec is written out.
        public static final StreamCodec<RegistryFriendlyByteBuf, MarkerPayload> CODEC = StreamCodec.of((buf, value) -> {
            buf.writeVarInt(value.entityId());
            buf.writeVarInt(value.castId());
            buf.writeResourceLocation(value.spell());
            buf.writeFloat(value.progress());
            buf.writeFloat(value.speed());
            buf.writeFloat(value.chantLength());
            SpellTarget.STREAM_CODEC.encode(buf, value.target());
            buf.writeBoolean(value.aimPoint().isPresent());
            value.aimPoint().ifPresent(buf::writeVec3);
            buf.writeFloat(value.aimYaw());
            buf.writeVarInt(value.formIndex());
        }, buf -> new MarkerPayload(buf.readVarInt(), buf.readVarInt(), buf.readResourceLocation(), buf.readFloat(),
                buf.readFloat(), buf.readFloat(), SpellTarget.STREAM_CODEC.decode(buf),
                buf.readBoolean() ? Optional.of(buf.readVec3()) : Optional.empty(), buf.readFloat(), buf.readVarInt()));

        public Type<MarkerPayload> type() { return TYPE; }
    }

    public record MarkerEndPayload(int entityId, int castId) implements CustomPacketPayload {
        public static final Type<MarkerEndPayload> TYPE = new Type<>(id("spell_marker_end"));
        public static final StreamCodec<RegistryFriendlyByteBuf, MarkerEndPayload> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, MarkerEndPayload::entityId, ByteBufCodecs.VAR_INT, MarkerEndPayload::castId,
                MarkerEndPayload::new);

        public Type<MarkerEndPayload> type() { return TYPE; }
    }

    public record IndicatorFlashPayload(int entityId, ResourceLocation spell, double x, double y, double z, float yaw,
                                        Optional<Vec3> aimPoint, SpellTarget target, int formIndex)
            implements CustomPacketPayload {
        public IndicatorFlashPayload(int entityId, ResourceLocation spell, double x, double y, double z, float yaw,
                                     Optional<Vec3> aimPoint, SpellTarget target) {
            this(entityId, spell, x, y, z, yaw, aimPoint, target, 0);
        }
        public IndicatorFlashPayload(int entityId, ResourceLocation spell, double x, double y, double z, float yaw) {
            this(entityId, spell, x, y, z, yaw, Optional.empty(), SpellTarget.NONE);
        }
        public static final Type<IndicatorFlashPayload> TYPE = new Type<>(id("spell_indicator_flash"));
        public static final StreamCodec<RegistryFriendlyByteBuf, IndicatorFlashPayload> CODEC = StreamCodec.of((buf, value) -> {
            buf.writeVarInt(value.entityId());
            buf.writeResourceLocation(value.spell());
            buf.writeDouble(value.x());
            buf.writeDouble(value.y());
            buf.writeDouble(value.z());
            buf.writeFloat(value.yaw());
            buf.writeBoolean(value.aimPoint().isPresent());
            value.aimPoint().ifPresent(buf::writeVec3);
            SpellTarget.STREAM_CODEC.encode(buf, value.target());
            buf.writeVarInt(value.formIndex());
        }, buf -> new IndicatorFlashPayload(buf.readVarInt(), buf.readResourceLocation(), buf.readDouble(), buf.readDouble(),
                buf.readDouble(), buf.readFloat(), buf.readBoolean() ? Optional.of(buf.readVec3()) : Optional.empty(),
                SpellTarget.STREAM_CODEC.decode(buf), buf.readVarInt()));

        public Type<IndicatorFlashPayload> type() { return TYPE; }
    }

    /** {@code release = true} releases a held or channelled cast, otherwise cancels it. */
    public record ControlPayload(int castId, boolean release) implements CustomPacketPayload {
        public static final Type<ControlPayload> TYPE = new Type<>(id("spell_control"));
        public static final StreamCodec<RegistryFriendlyByteBuf, ControlPayload> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, ControlPayload::castId, ByteBufCodecs.BOOL, ControlPayload::release,
                ControlPayload::new);

        public Type<ControlPayload> type() { return TYPE; }
    }

    /** Client request to cycle the currently selected spell's authored form. Direction is clamped server-side. */
    public record FormCyclePayload(int direction, UUID revision) implements CustomPacketPayload {
        public FormCyclePayload(int direction) { this(direction, PlayerForms.localRevision()); }
        public static final Type<FormCyclePayload> TYPE = new Type<>(id("spell_form_cycle"));
        public static final StreamCodec<RegistryFriendlyByteBuf, FormCyclePayload> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, FormCyclePayload::direction, UUIDUtil.STREAM_CODEC, FormCyclePayload::revision, FormCyclePayload::new);
        public Type<FormCyclePayload> type() { return TYPE; }
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, path);
    }
}
