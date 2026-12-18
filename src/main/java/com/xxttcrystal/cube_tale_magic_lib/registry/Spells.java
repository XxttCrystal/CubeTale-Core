package com.xxttcrystal.cube_tale_magic_lib.registry;

import com.mojang.logging.LogUtils;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.Spell;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellChain;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;

/** Static spell and spell-chain registries. Content mods register entries under their own namespace. */
public final class Spells {
    public static boolean isPublic(ResourceLocation id) {
        Spell spell = REGISTRY.get(id);
        return spell != null && !spell.characterSkill();
    }

    private static final Logger LOGGER = LogUtils.getLogger();

    public static final ResourceKey<Registry<Spell>> REGISTRY_KEY = ResourceKey.createRegistryKey(
            ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "spell"));
    public static final ResourceKey<Registry<SpellChain>> CHAIN_REGISTRY_KEY = ResourceKey.createRegistryKey(
            ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "spell_chain"));

    public static final DeferredRegister<Spell> REGISTER = DeferredRegister.create(REGISTRY_KEY, CubeTaleMagicLib.MOD_ID);
    public static final DeferredRegister<SpellChain> CHAIN_REGISTER =
            DeferredRegister.create(CHAIN_REGISTRY_KEY, CubeTaleMagicLib.MOD_ID);

    public static final Registry<Spell> REGISTRY = REGISTER.makeRegistry(builder -> builder.sync(true)
            .onBake(registry -> LOGGER.info("Spell registry contains {} entries", registry.size())));
    public static final Registry<SpellChain> CHAIN_REGISTRY = CHAIN_REGISTER.makeRegistry(builder -> builder.sync(true)
            .onBake(registry -> LOGGER.info("Spell chain registry contains {} entries", registry.size())));

    private Spells() {}

    public static void register(IEventBus modEventBus) {
        REGISTER.register(modEventBus);
        CHAIN_REGISTER.register(modEventBus);
    }
}
