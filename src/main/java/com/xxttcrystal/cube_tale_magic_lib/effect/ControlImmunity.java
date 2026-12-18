package com.xxttcrystal.cube_tale_magic_lib.effect;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.effect.ActionRestrictions;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** Timed control immunity shared by skills and entities. */
public final class ControlImmunity {
    private static final DeferredRegister<AttachmentType<?>> TYPES = DeferredRegister.create(NeoForgeRegistries.Keys.ATTACHMENT_TYPES, CubeTaleMagicLib.MOD_ID);
    private static final DeferredHolder<AttachmentType<?>, AttachmentType<Long>> UNTIL = TYPES.register("control_immunity_until",
            () -> AttachmentType.builder(() -> 0L).sync(ByteBufCodecs.VAR_LONG).build());

    private ControlImmunity() {}

    public static void register(IEventBus bus) {
        TYPES.register(bus);
        ActionRestrictions.registerControlImmunity(entity -> {
            var until = entity.getExistingDataOrNull(UNTIL);
            return until != null && entity.level().getGameTime() < until;
        });
    }

    public static void grant(LivingEntity entity, int ticks) {
        if (entity.level().isClientSide || ticks <= 0) return;
        long until = entity.level().getGameTime() + ticks;
        if (until > entity.getData(UNTIL)) entity.setData(UNTIL, until);
    }
}
