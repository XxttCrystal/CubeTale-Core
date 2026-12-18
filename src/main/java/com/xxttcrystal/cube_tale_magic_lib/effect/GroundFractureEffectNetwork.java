package com.xxttcrystal.cube_tale_magic_lib.effect;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.effect.GroundFractureEffects;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.domain.GroundFracture;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Synchronizes short-lived ground fractures; the client uses its local block models for appearance. */
public final class GroundFractureEffectNetwork {
    private static final int MAX_PATHS = GroundFractureEffects.MAX_PATHS, MAX_TILES = 192;

    private GroundFractureEffectNetwork() {}

    private static final StreamCodec<FriendlyByteBuf, GroundFracture> PATH = StreamCodec.of((out, path) -> {
        out.writeVec3(path.forward());
        out.writeDouble(path.halfLength()).writeDouble(path.halfWidth()).writeVarInt(path.tiles().size());
        for (GroundFracture.Tile tile : path.tiles()) {
            out.writeVec3(tile.center());
            out.writeVarInt(tile.lane()).writeVarInt(tile.row());
        }
    }, in -> {
        Vec3 forward = in.readVec3();
        double halfLength = in.readDouble(), halfWidth = in.readDouble();
        int count = in.readVarInt();
        if (count < 1 || count > MAX_TILES) throw new IllegalArgumentException("Invalid ground-fracture tile count");
        List<GroundFracture.Tile> tiles = new ArrayList<>(count);
        for (int index = 0; index < count; index++)
            tiles.add(new GroundFracture.Tile(in.readVec3(), in.readVarInt(), in.readVarInt()));
        return new GroundFracture(forward, halfLength, halfWidth, tiles);
    });

    public record Payload(Vec3 centre, List<GroundFracture> paths, int seed, int duration) implements CustomPacketPayload {
        public static final Type<Payload> TYPE =
                new Type<>(ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "ground_fracture_effect"));
        public static final StreamCodec<FriendlyByteBuf, Payload> CODEC = StreamCodec.of((out, payload) -> {
            out.writeVec3(payload.centre());
            out.writeInt(payload.seed()).writeVarInt(payload.duration()).writeVarInt(payload.paths().size());
            payload.paths().forEach(path -> PATH.encode(out, path));
        }, in -> {
            Vec3 centre = in.readVec3();
            int seed = in.readInt(), duration = in.readVarInt(), count = in.readVarInt();
            if (duration < 1 || duration > GroundFractureEffects.MAX_DURATION || count < 1 || count > MAX_PATHS)
                throw new IllegalArgumentException("Invalid ground-fracture effect payload");
            List<GroundFracture> paths = new ArrayList<>(count);
            for (int index = 0; index < count; index++) paths.add(PATH.decode(in));
            return new Payload(centre, List.copyOf(paths), seed, duration);
        });

        public Payload { paths = List.copyOf(paths); }
        @Override public Type<Payload> type() { return TYPE; }
    }

    public static void register(IEventBus modBus) {
        modBus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("1").playToClient(Payload.TYPE,
                Payload.CODEC, (payload, context) -> context.enqueueWork(() -> addClient(payload))));
    }

    public static void addClient(Payload payload) {
        com.xxttcrystal.cube_tale_magic_lib.client.effect.GroundFractureEffectRenderer.add(payload);
    }
}
