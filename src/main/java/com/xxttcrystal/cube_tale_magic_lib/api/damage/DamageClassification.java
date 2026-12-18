package com.xxttcrystal.cube_tale_magic_lib.api.damage;

import com.mojang.logging.LogUtils;
import com.xxttcrystal.cube_tale_magic_lib.registry.DamageBranches;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModDamageTypes;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import org.slf4j.Logger;

/** Queries the current damage tags without caching world-specific holders or reloadable tags. */
public final class DamageClassification {
    private static final Logger LOGGER = LogUtils.getLogger();

    private DamageClassification() {}

    public static ResourceKey<DamageBranch> branch(DamageSource source) {
        Objects.requireNonNull(source, "source");
        if (source instanceof ClassifiedDamageSource classified && classified.explicitBranch().isPresent()) {
            ResourceKey<DamageBranch> explicit = classified.explicitBranch().orElseThrow();
            requireBranch(explicit);
            return explicit;
        }
        return defaultBranch(source.typeHolder());
    }

    /** Includes ancestors: a fire hit belongs to fire, element, magic, and root. */
    public static boolean isInBranch(DamageSource source, ResourceKey<DamageBranch> branch) {
        requireBranch(branch);
        ResourceKey<DamageBranch> current = branch(source);
        Set<ResourceKey<DamageBranch>> visited = new HashSet<>();
        while (current != null) {
            if (!visited.add(current)) {
                throw new IllegalStateException("Cycle in damage tree at " + current.location());
            }
            DamageBranch node = requireBranch(current);
            if (current.equals(branch)) {
                return true;
            }
            current = node.parent();
        }
        return false;
    }

    public static boolean isPhysicalDamage(DamageSource source) {
        return isInBranch(source, DamageBranches.PHYSICAL.getKey());
    }

    public static boolean isMagicDamage(DamageSource source) {
        return isInBranch(source, DamageBranches.MAGIC.getKey());
    }

    public static boolean isElementalDamage(DamageSource source) {
        return isInBranch(source, DamageBranches.ELEMENT.getKey());
    }

    /** Tree membership only, including explicit overrides of other damage types. */
    public static boolean isTrueDamage(DamageSource source) {
        return isInBranch(source, DamageBranches.TRUE.getKey());
    }

    /** Type-defined mechanics only; changing a hit's branch never changes this result. */
    public static boolean usesTrueDamageRules(DamageSource source) {
        return Objects.requireNonNull(source, "source").is(ModDamageTypes.IS_TRUE_DAMAGE);
    }

    /** Type marker independent from tree membership and entity numeric attributes. */
    public static boolean usesForcedDamageRules(DamageSource source) {
        return Objects.requireNonNull(source, "source").is(ModDamageTypes.IS_FORCED_DAMAGE);
    }

    /** Invoke after tags are loaded or reloaded, on both the server and the client. */
    public static void validate(RegistryAccess registryAccess) {
        Registry<DamageType> damageTypes = Objects.requireNonNull(registryAccess, "registryAccess")
                .registryOrThrow(Registries.DAMAGE_TYPE);
        List<String> conflicts = new ArrayList<>();
        damageTypes.holders().forEach(type -> {
            List<ResourceKey<DamageBranch>> matches = directBranches(type);
            if (matches.size() > 1) {
                conflicts.add(describe(type) + " -> " + matches.stream().map(key -> key.location().toString()).toList());
            }
        });
        if (!conflicts.isEmpty()) {
            throw new IllegalStateException("Damage types must have exactly one direct default branch at most; "
                    + "conflicting direct assignments: " + String.join("; ", conflicts));
        }
        LOGGER.info("Validated unique direct damage branches for {} loaded damage types", damageTypes.size());
    }

    static DamageBranch requireBranch(ResourceKey<DamageBranch> key) {
        Objects.requireNonNull(key, "branch");
        return DamageBranches.REGISTRY.getOptional(key).orElseThrow(() ->
                new IllegalArgumentException("Unknown damage branch " + key.location()
                        + " in " + DamageBranches.REGISTRY_KEY.location()));
    }

    private static ResourceKey<DamageBranch> defaultBranch(Holder<DamageType> type) {
        List<ResourceKey<DamageBranch>> matches = directBranches(type);
        if (matches.size() > 1) {
            throw new IllegalStateException("Damage type " + describe(type)
                    + " has conflicting direct default branches: "
                    + matches.stream().map(key -> key.location().toString()).toList());
        }
        ResourceKey<DamageBranch> result = matches.isEmpty() ? DamageBranches.UNDEFINED.getKey() : matches.getFirst();
        requireBranch(result);
        return result;
    }

    private static List<ResourceKey<DamageBranch>> directBranches(Holder<DamageType> type) {
        List<ResourceKey<DamageBranch>> matches = new ArrayList<>();
        for (var entry : DamageBranches.REGISTRY.entrySet()) {
            if (type.is(entry.getValue().directTypes())) {
                matches.add(entry.getKey());
            }
        }
        return matches;
    }

    private static String describe(Holder<DamageType> type) {
        return type.unwrapKey().map(key -> key.location().toString()).orElse("unregistered:" + type.value().msgId());
    }
}
