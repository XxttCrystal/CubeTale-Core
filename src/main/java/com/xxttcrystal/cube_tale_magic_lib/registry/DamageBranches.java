package com.xxttcrystal.cube_tale_magic_lib.registry;

import com.mojang.logging.LogUtils;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.damage.DamageBranch;
import java.util.HashSet;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;

/** Static, extensible damage classification tree. Damage types remain in the vanilla registry. */
public final class DamageBranches {
    private static final Logger LOGGER = LogUtils.getLogger();

    public static final ResourceKey<Registry<DamageBranch>> REGISTRY_KEY = ResourceKey.createRegistryKey(
            ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "damage_branch"));
    public static final DeferredRegister<DamageBranch> REGISTER =
            DeferredRegister.create(REGISTRY_KEY, CubeTaleMagicLib.MOD_ID);
    public static final Registry<DamageBranch> REGISTRY = REGISTER.makeRegistry(builder -> builder
            .sync(true)
            .onBake(DamageBranches::validateTree));

    public static final DeferredHolder<DamageBranch, DamageBranch> ROOT = register("root", null);
    public static final DeferredHolder<DamageBranch, DamageBranch> PHYSICAL = register("physical", ROOT.getKey());
    public static final DeferredHolder<DamageBranch, DamageBranch> MAGIC = register("magic", ROOT.getKey());
    public static final DeferredHolder<DamageBranch, DamageBranch> TRUE = register("true", ROOT.getKey());
    public static final DeferredHolder<DamageBranch, DamageBranch> UNDEFINED = register("undefined", ROOT.getKey());
    public static final DeferredHolder<DamageBranch, DamageBranch> ELEMENT = register("element", MAGIC.getKey());
    public static final DeferredHolder<DamageBranch, DamageBranch> METAL = register("metal", ELEMENT.getKey());
    public static final DeferredHolder<DamageBranch, DamageBranch> WOOD = register("wood", ELEMENT.getKey());
    public static final DeferredHolder<DamageBranch, DamageBranch> WATER = register("water", ELEMENT.getKey());
    public static final DeferredHolder<DamageBranch, DamageBranch> FIRE = register("fire", ELEMENT.getKey());
    public static final DeferredHolder<DamageBranch, DamageBranch> EARTH = register("earth", ELEMENT.getKey());
    public static final DeferredHolder<DamageBranch, DamageBranch> WIND = register("wind", ELEMENT.getKey());
    public static final DeferredHolder<DamageBranch, DamageBranch> LIGHTNING = register("lightning", ELEMENT.getKey());
    public static final DeferredHolder<DamageBranch, DamageBranch> LIGHT = register("light", ELEMENT.getKey());
    public static final DeferredHolder<DamageBranch, DamageBranch> DARK = register("dark", ELEMENT.getKey());

    private DamageBranches() {}

    public static void register(IEventBus modEventBus) {
        REGISTER.register(modEventBus);
    }

    private static DeferredHolder<DamageBranch, DamageBranch> register(
            String name, @Nullable ResourceKey<DamageBranch> parent) {
        return REGISTER.register(name, id -> new DamageBranch(
                parent,
                TagKey.create(Registries.DAMAGE_TYPE,
                        ResourceLocation.fromNamespaceAndPath(id.getNamespace(), "tree/" + id.getPath())),
                id.toLanguageKey("damage_branch")));
    }

    private static void validateTree(Registry<DamageBranch> registry) {
        ResourceKey<DamageBranch> root = ROOT.getKey();
        DamageBranch rootBranch = registry.getOptional(root).orElseThrow(() ->
                new IllegalStateException("Damage tree is missing its root " + root.location()));
        if (rootBranch.parent() != null) {
            throw new IllegalStateException("Damage tree root must not have a parent: " + root.location());
        }

        for (var entry : registry.entrySet()) {
            ResourceKey<DamageBranch> start = entry.getKey();
            ResourceKey<DamageBranch> current = start;
            Set<ResourceKey<DamageBranch>> visited = new HashSet<>();
            while (!current.equals(root)) {
                if (!visited.add(current)) {
                    throw new IllegalStateException("Cycle in damage tree from " + start.location()
                            + " at " + current.location());
                }
                DamageBranch node = registry.get(current);
                if (node == null) {
                    throw new IllegalStateException("Damage branch " + start.location()
                            + " refers to missing parent " + current.location());
                }
                ResourceKey<DamageBranch> parent = node.parent();
                if (parent == null) {
                    throw new IllegalStateException("Only " + root.location()
                            + " may have no parent; disconnected branch: " + current.location());
                }
                current = parent;
            }
        }
        LOGGER.info("Damage branch registry {} contains {} connected entries: {}",
                registry.key().location(), registry.size(), registry.keySet());
    }
}
