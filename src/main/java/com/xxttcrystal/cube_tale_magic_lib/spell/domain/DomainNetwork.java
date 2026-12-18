package com.xxttcrystal.cube_tale_magic_lib.spell.domain;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellVolume;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.domain.DomainPresentation;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.domain.DomainVisual;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.domain.DomainState;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellTarget;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Sparse area snapshots. No entity, frame, per-tick movement or effect packets are needed for visuals. */
public final class DomainNetwork {
    private DomainNetwork() {}

    public record Upsert(DomainPresentation.Snapshot snapshot) implements CustomPacketPayload {
        public static final Type<Upsert> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "domain_upsert"));
        public static final StreamCodec<FriendlyByteBuf, Upsert> CODEC = StreamCodec.ofMember((packet, buf) -> {
            var s = packet.snapshot();
            buf.writeUUID(s.id());
            buf.writeResourceLocation(s.dimension());
            buf.writeDouble(s.anchor().x).writeDouble(s.anchor().y).writeDouble(s.anchor().z);
            buf.writeNbt(s.volume().save());
            buf.writeVarInt(s.age()).writeVarInt(s.remaining()).writeLong(s.serverTime());
            buf.writeResourceLocation(s.visual().texture());
            buf.writeInt(s.visual().argb()).writeInt(s.visual().seed());
            buf.writeBoolean(s.visual().runes());
            buf.writeNullable(s.visual().insideSound(), FriendlyByteBuf::writeResourceLocation);
            buf.writeNullable(s.visual().outsideSound(), FriendlyByteBuf::writeResourceLocation);
            buf.writeNullable(s.visual().fracture(), (buffer, fracture) -> buffer.writeNbt(fracture.save()));
            buf.writeNullable(s.visual().ripple(), (buffer, ripple) -> buffer.writeNbt(ripple.save()));
            buf.writeVarInt(s.state().form());
            buf.writeDouble(s.state().radius());
            buf.writeVarInt(s.state().remaining());
            buf.writeBoolean(s.state().followingCaster() != null);
            if (s.state().followingCaster() != null) buf.writeUUID(s.state().followingCaster());
            SpellTarget.STREAM_CODEC.encode(buf, s.state().lockedTarget());
        }, buf -> new Upsert(new DomainPresentation.Snapshot(buf.readUUID(), buf.readResourceLocation(),
                new Vec3(buf.readDouble(), buf.readDouble(), buf.readDouble()),
                SpellVolume.load(Objects.requireNonNull(buf.readNbt())), buf.readVarInt(), buf.readVarInt(),
                buf.readLong(), new DomainVisual(buf.readResourceLocation(), buf.readInt(), buf.readInt(), buf.readBoolean(),
                        buf.readNullable(FriendlyByteBuf::readResourceLocation),
                        buf.readNullable(FriendlyByteBuf::readResourceLocation), buf.readNullable(buffer ->
                                com.xxttcrystal.cube_tale_magic_lib.api.spell.domain.GroundFracture.load(Objects.requireNonNull(buffer.readNbt()))),
                        buf.readNullable(buffer -> com.xxttcrystal.cube_tale_magic_lib.api.spell.domain.GroundRipple.load(Objects.requireNonNull(buffer.readNbt())))),
                new DomainState(buf.readVarInt(), buf.readDouble(), buf.readVarInt(),
                        buf.readBoolean() ? buf.readUUID() : null, SpellTarget.STREAM_CODEC.decode(buf)))));

        @Override public Type<Upsert> type() { return TYPE; }
    }

    public record Remove(ResourceLocation dimension, UUID id) implements CustomPacketPayload {
        public static final Type<Remove> TYPE = new Type<>(
                ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "domain_remove"));
        public static final StreamCodec<FriendlyByteBuf, Remove> CODEC = StreamCodec.ofMember((packet, buf) -> {
            buf.writeResourceLocation(packet.dimension());
            buf.writeUUID(packet.id());
        }, buf -> new Remove(buf.readResourceLocation(), buf.readUUID()));

        @Override public Type<Remove> type() { return TYPE; }
    }

    public record Tremor(float strength, int seed) implements CustomPacketPayload {
        public static final Type<Tremor> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "ground_tremor"));
        public static final StreamCodec<FriendlyByteBuf, Tremor> CODEC = StreamCodec.ofMember((pulse, buf) ->
                buf.writeFloat(pulse.strength()).writeInt(pulse.seed()), buf -> new Tremor(buf.readFloat(), buf.readInt()));
        @Override public Type<Tremor> type() { return TYPE; }
    }

    public static void register(IEventBus bus) {
        bus.addListener((RegisterPayloadHandlersEvent event) -> {
            // 3: snapshots also carry the form, following caster and captured target.
            var registrar = event.registrar("5");
            registrar.playToClient(Tremor.TYPE, Tremor.CODEC, (payload, context) -> context.enqueueWork(() ->
                    com.xxttcrystal.cube_tale_magic_lib.client.spell.GroundRippleRenderer.tremor(payload.strength(), payload.seed())));
            registrar.playToClient(Upsert.TYPE, Upsert.CODEC, (payload, context) ->
                    context.enqueueWork(() -> DomainPresentation.accept(payload.snapshot())));
            registrar.playToClient(Remove.TYPE, Remove.CODEC, (payload, context) ->
                    context.enqueueWork(() -> DomainPresentation.remove(payload.dimension(), payload.id())));
        });
    }
}
