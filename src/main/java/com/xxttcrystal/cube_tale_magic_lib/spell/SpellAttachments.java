package com.xxttcrystal.cube_tale_magic_lib.spell;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import javax.annotation.Nullable;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

/** Server-side spell caster data. Clients receive state through {@link SpellNetwork} instead of attachment sync. */
public final class SpellAttachments {
    private static final DeferredRegister<AttachmentType<?>> REGISTER = DeferredRegister.create(
            NeoForgeRegistries.Keys.ATTACHMENT_TYPES, CubeTaleMagicLib.MOD_ID);
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<SpellCasterData>> CASTER = REGISTER.register(
            "spell_caster", () -> AttachmentType.builder(SpellCasterData::new)
                    .serialize(SpellCasterData.SERIALIZER).copyOnDeath().build());

    private SpellAttachments() {}

    public static void register(IEventBus modBus) { REGISTER.register(modBus); }

    static SpellCasterData data(LivingEntity entity) { return entity.getData(CASTER); }

    @Nullable
    static SpellCasterData existing(LivingEntity entity) { return entity.getExistingDataOrNull(CASTER); }
}
