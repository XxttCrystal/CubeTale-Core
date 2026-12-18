package com.xxttcrystal.cube_tale_magic_lib.spell.knowledge;

import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.InteractionHand;

/** Where a mirror or observatory screen was opened; the server validates this source on every request. */
public sealed interface StudyAccess {
    /** A placed block; its position and the player's reach must still be valid. */
    record AtBlock(BlockPos pos) implements StudyAccess {
        public AtBlock { pos = Objects.requireNonNull(pos).immutable(); }
    }

    /** A handheld item; the named hand must still hold the corresponding item. */
    record Held(InteractionHand hand) implements StudyAccess {
        public Held { Objects.requireNonNull(hand); }
    }

    StreamCodec<FriendlyByteBuf, StudyAccess> STREAM_CODEC = StreamCodec.of(StudyAccess::write, StudyAccess::read);

    private static void write(FriendlyByteBuf buf, StudyAccess access) {
        buf.writeBoolean(access instanceof Held);
        switch (access) {
            case AtBlock block -> buf.writeBlockPos(block.pos());
            case Held held -> buf.writeEnum(held.hand());
        }
    }

    private static StudyAccess read(FriendlyByteBuf buf) {
        return buf.readBoolean() ? new Held(buf.readEnum(InteractionHand.class)) : new AtBlock(buf.readBlockPos());
    }
}
