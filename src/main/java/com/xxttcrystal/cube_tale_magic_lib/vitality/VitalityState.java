package com.xxttcrystal.cube_tale_magic_lib.vitality;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

/** Immutable, saved and synchronized health reserve and owned yellow-heart contribution. */
public record VitalityState(boolean critical, double debt, double absorption) {
    public static final VitalityState EMPTY = new VitalityState(false, 0, 0);
    public static final Codec<VitalityState> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.BOOL.optionalFieldOf("critical", false).forGetter(VitalityState::critical),
            Codec.doubleRange(0, Double.MAX_VALUE).optionalFieldOf("debt", 0.0).forGetter(VitalityState::debt),
            Codec.doubleRange(0, Double.MAX_VALUE).optionalFieldOf("absorption", 0.0).forGetter(VitalityState::absorption)
    ).apply(instance, VitalityState::new));
    public static final StreamCodec<RegistryFriendlyByteBuf, VitalityState> STREAM_CODEC = new StreamCodec<>() {
        @Override public VitalityState decode(RegistryFriendlyByteBuf buf) {
            return new VitalityState(buf.readBoolean(), buf.readDouble(), buf.readDouble());
        }
        @Override public void encode(RegistryFriendlyByteBuf buf, VitalityState state) {
            buf.writeBoolean(state.critical());
            buf.writeDouble(state.debt());
            buf.writeDouble(state.absorption());
        }
    };

    public VitalityState {
        debt = finiteNonnegative(debt);
        absorption = finiteNonnegative(absorption);
        if (!critical) debt = 0;
    }

    public VitalityState withHealth(boolean active, double amount) {
        return new VitalityState(active, amount, absorption);
    }

    public VitalityState withAbsorption(double amount) {
        return new VitalityState(critical, debt, amount);
    }

    private static double finiteNonnegative(double amount) {
        return Double.isNaN(amount) ? 0 : Math.clamp(amount, 0, Double.MAX_VALUE);
    }
}
