package com.xxttcrystal.cube_tale_magic_lib.api.spell;

import java.util.Optional;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** A locked spell target: nothing, the caster, an entity, a block face or a free position. */
public sealed interface SpellTarget {
    None NONE = new None();
    Self SELF = new Self();

    /** Point used for range checks, indicators and effects; empty when the target cannot be resolved. */
    Optional<Vec3> position(Level level);

    Kind kind();

    enum Kind { NONE, SELF, ENTITY, BLOCK, POSITION }

    record None() implements SpellTarget {
        public Optional<Vec3> position(Level level) { return Optional.empty(); }
        public Kind kind() { return Kind.NONE; }
    }

    record Self() implements SpellTarget {
        public Optional<Vec3> position(Level level) { return Optional.empty(); }
        public Kind kind() { return Kind.SELF; }
    }

    /** {@code networkId} is only a client-side lookup hint; the UUID is authoritative and persisted. */
    record EntityTarget(UUID uuid, int networkId) implements SpellTarget {
        public static EntityTarget of(Entity entity) { return new EntityTarget(entity.getUUID(), entity.getId()); }

        @Nullable
        public Entity resolve(Level level) {
            if (level instanceof ServerLevel server) return server.getEntity(uuid);
            Entity entity = level.getEntity(networkId);
            return entity != null && entity.getUUID().equals(uuid) ? entity : null;
        }

        public Optional<Vec3> position(Level level) {
            Entity entity = resolve(level);
            return entity == null ? Optional.empty() : Optional.of(entity.getBoundingBox().getCenter());
        }

        public Kind kind() { return Kind.ENTITY; }
    }

    record BlockTarget(BlockPos pos, Direction face) implements SpellTarget {
        public Optional<Vec3> position(Level level) { return Optional.of(Vec3.atCenterOf(pos).relative(face, 0.5)); }
        public Kind kind() { return Kind.BLOCK; }
    }

    record PositionTarget(Vec3 pos) implements SpellTarget {
        public Optional<Vec3> position(Level level) { return Optional.of(pos); }
        public Kind kind() { return Kind.POSITION; }
    }

    StreamCodec<FriendlyByteBuf, SpellTarget> STREAM_CODEC = StreamCodec.of(SpellTarget::write, SpellTarget::read);

    private static void write(FriendlyByteBuf buf, SpellTarget target) {
        buf.writeEnum(target.kind());
        switch (target) {
            case EntityTarget e -> { buf.writeUUID(e.uuid()); buf.writeVarInt(e.networkId()); }
            case BlockTarget b -> { buf.writeBlockPos(b.pos()); buf.writeEnum(b.face()); }
            case PositionTarget p -> buf.writeVec3(p.pos());
            default -> {}
        }
    }

    private static SpellTarget read(FriendlyByteBuf buf) {
        return switch (buf.readEnum(Kind.class)) {
            case NONE -> NONE;
            case SELF -> SELF;
            case ENTITY -> new EntityTarget(buf.readUUID(), buf.readVarInt());
            case BLOCK -> new BlockTarget(buf.readBlockPos(), buf.readEnum(Direction.class));
            case POSITION -> new PositionTarget(buf.readVec3());
        };
    }

    static CompoundTag save(SpellTarget target) {
        CompoundTag tag = new CompoundTag();
        tag.putString("kind", target.kind().name());
        switch (target) {
            case EntityTarget e -> tag.putUUID("uuid", e.uuid());
            case BlockTarget b -> {
                tag.put("pos", NbtUtils.writeBlockPos(b.pos()));
                tag.putString("face", b.face().getSerializedName());
            }
            case PositionTarget p -> {
                tag.putDouble("x", p.pos().x);
                tag.putDouble("y", p.pos().y);
                tag.putDouble("z", p.pos().z);
            }
            default -> {}
        }
        return tag;
    }

    static SpellTarget load(CompoundTag tag) {
        Kind kind;
        try {
            kind = Kind.valueOf(tag.getString("kind"));
        } catch (IllegalArgumentException e) {
            return NONE;
        }
        return switch (kind) {
            case NONE -> NONE;
            case SELF -> SELF;
            case ENTITY -> tag.hasUUID("uuid") ? new EntityTarget(tag.getUUID("uuid"), -1) : NONE;
            case BLOCK -> NbtUtils.readBlockPos(tag, "pos").<SpellTarget>map(pos -> new BlockTarget(pos,
                    Optional.ofNullable(Direction.byName(tag.getString("face"))).orElse(Direction.UP))).orElse(NONE);
            case POSITION -> new PositionTarget(new Vec3(tag.getDouble("x"), tag.getDouble("y"), tag.getDouble("z")));
        };
    }
}
