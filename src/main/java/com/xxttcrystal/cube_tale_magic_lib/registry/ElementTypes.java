package com.xxttcrystal.cube_tale_magic_lib.registry;

import com.mojang.logging.LogUtils;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.element.ElementType;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;

/** Static element registry. Other mods may register entries using their own namespace. */
public final class ElementTypes {
    private static final Logger LOGGER = LogUtils.getLogger();

    public static final ResourceKey<Registry<ElementType>> REGISTRY_KEY = ResourceKey.createRegistryKey(
            ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "element_type"));
    public static final DeferredRegister<ElementType> REGISTER =
            DeferredRegister.create(REGISTRY_KEY, CubeTaleMagicLib.MOD_ID);
    public static final Registry<ElementType> REGISTRY = REGISTER.makeRegistry(builder -> builder
            .sync(true)
            .onBake(registry -> LOGGER.info("Element registry {} contains {} entries: {}",
                    registry.key().location(), registry.size(), registry.keySet())));

    public static final DeferredHolder<ElementType, ElementType> METAL = register("metal");
    public static final DeferredHolder<ElementType, ElementType> WOOD = register("wood");
    public static final DeferredHolder<ElementType, ElementType> WATER = register("water");
    public static final DeferredHolder<ElementType, ElementType> FIRE = register("fire");
    public static final DeferredHolder<ElementType, ElementType> EARTH = register("earth");
    public static final DeferredHolder<ElementType, ElementType> WIND = register("wind");
    public static final DeferredHolder<ElementType, ElementType> LIGHTNING = register("lightning");
    public static final DeferredHolder<ElementType, ElementType> LIGHT = register("light");
    public static final DeferredHolder<ElementType, ElementType> DARK = register("dark");

    private ElementTypes() {}

    public static void register(IEventBus modEventBus) {
        REGISTER.register(modEventBus);
    }

    private static DeferredHolder<ElementType, ElementType> register(String name) {
        return REGISTER.register(name, id -> new ElementType(
                ResourceLocation.fromNamespaceAndPath(id.getNamespace(), "textures/gui/elements/" + id.getPath() + ".png"),
                id.toLanguageKey("element")));
    }
}
