package com.xxttcrystal.cube_tale_magic_lib.registry;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.domain.SpellDomainBehavior;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Registered server behaviors; content mods register entries in their own namespace. */
public final class DomainBehaviors {
    public static final ResourceKey<Registry<SpellDomainBehavior>> REGISTRY_KEY = ResourceKey.createRegistryKey(
            ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "spell_domain_behavior"));
    public static final DeferredRegister<SpellDomainBehavior> REGISTER =
            DeferredRegister.create(REGISTRY_KEY, CubeTaleMagicLib.MOD_ID);
    public static final Registry<SpellDomainBehavior> REGISTRY = REGISTER.makeRegistry(builder -> builder.sync(true));

    private DomainBehaviors() {}
    public static void register(IEventBus bus) { REGISTER.register(bus); }
}
