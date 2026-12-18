package com.xxttcrystal.cube_tale_magic_lib.vitality;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

public final class VitalityAttachments {
    private static final DeferredRegister<AttachmentType<?>> REGISTER = DeferredRegister.create(
            NeoForgeRegistries.Keys.ATTACHMENT_TYPES, CubeTaleMagicLib.MOD_ID);
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<VitalityState>> STATE = REGISTER.register(
            "vitality", () -> AttachmentType.builder(() -> VitalityState.EMPTY)
                    .serialize(VitalityState.CODEC).sync(VitalityState.STREAM_CODEC).build());

    private VitalityAttachments() {}

    public static void register(IEventBus bus) {
        REGISTER.register(bus);
        bus.addListener(VitalityAttachments::registerPayloads);
    }

    private static void registerPayloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(VitalityRecoveryPayload.TYPE, VitalityRecoveryPayload.CODEC,
                VitalityRecoveryPayload::handle);
    }
}
