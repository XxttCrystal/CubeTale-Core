package com.xxttcrystal.cube_tale_magic_lib.api.combat;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Objects;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.util.random.WeightedRandom;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentInstance;

/** Construction-time random enchantments, with item support and the registry's mutual exclusions respected. */
public final class CompatibleEnchantments {
    private CompatibleEnchantments() {}

    /**
     * Adds at most {@code count} new enchantments from the caller's pool and returns the same stack. Existing
     * stored enchantments are preserved, including their levels; duplicates and incompatible choices are excluded.
     * Selection uses each enchantment's vanilla weight. {@code powerFraction} is in [0, 1]: zero selects level I,
     * one selects the enchantment's maximum level, and intermediate values select the corresponding lower level.
     * Pool, number and progression are content rules and are deliberately not supplied by this helper.
     */
    public static ItemStack enchantRandom(ItemStack stack, Collection<? extends Holder<Enchantment>> pool,
                                         int count, double powerFraction, RandomSource random) {
        Objects.requireNonNull(stack, "stack");
        Objects.requireNonNull(pool, "pool");
        Objects.requireNonNull(random, "random");
        if (count < 0) throw new IllegalArgumentException("enchantment count must be nonnegative");
        if (!Double.isFinite(powerFraction) || powerFraction < 0 || powerFraction > 1)
            throw new IllegalArgumentException("enchantment power fraction must be in [0, 1]");
        if (stack.isEmpty() || count == 0 || !EnchantmentHelper.canStoreEnchantments(stack)) return stack;

        var existing = EnchantmentHelper.getEnchantmentsForCrafting(stack);
        var seen = new HashSet<Holder<Enchantment>>();
        var candidates = new ArrayList<EnchantmentInstance>();
        for (Holder<Enchantment> holder : pool) {
            Objects.requireNonNull(holder, "enchantment");
            if (!seen.add(holder) || !stack.supportsEnchantment(holder)
                    || !EnchantmentHelper.isEnchantmentCompatible(existing.keySet(), holder)) continue;
            Enchantment enchantment = holder.value();
            int level = enchantment.getMinLevel()
                    + (int)Math.floor((enchantment.getMaxLevel() - enchantment.getMinLevel()) * powerFraction);
            candidates.add(new EnchantmentInstance(holder, level));
        }

        for (int added = 0; added < count && !candidates.isEmpty(); added++) {
            EnchantmentInstance selected = WeightedRandom.getRandomItem(random, candidates).orElseThrow();
            stack.enchant(selected.enchantment, selected.level);
            EnchantmentHelper.filterCompatibleEnchantments(candidates, selected);
        }
        return stack;
    }
}
