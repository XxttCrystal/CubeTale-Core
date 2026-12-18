package com.xxttcrystal.cube_tale_magic_lib.api.spell;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.api.attribute.AttributeMath;
import com.xxttcrystal.cube_tale_magic_lib.api.combat.OffensiveSnapshot;
import com.xxttcrystal.cube_tale_magic_lib.api.combat.OffensiveSnapshotSource;
import com.xxttcrystal.cube_tale_magic_lib.api.damage.ClassifiedDamageSource;
import com.xxttcrystal.cube_tale_magic_lib.registry.DamageBranches;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModDamageTypes;
import java.util.Objects;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentTarget;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.effects.AddValue;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.enchanting.EnchantedEntityLootEvent;
import net.neoforged.neoforge.event.entity.living.GetEquipmentDropChanceEvent;

/** Direct physical spell hits made with a supplied weapon, without changing the caster's equipment. */
@EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID)
public final class SpellWeaponHits {
    private SpellWeaponHits() {}

    /**
     * A server-side summoned melee hit: damage and knockback enchantments use {@code weapon}, the physical spell
     * damage uses the supplied offensive snapshot, and successful hits run vanilla post-attack effects once.
     * Both damage entities are the caster, so direct-melee enchantment conditions (notably Fire Aspect) work;
     * {@code hitPosition} retains the actual weapon impact for shields and knockback direction. This does not
     * perform an inventory attack, consume durability, add vanilla sword attack damage, or schedule repeat hits.
     * Vanilla Looting is carried by this hit's source, including killing blows resolved inside {@code hurt}.
     */
    public static boolean hurt(ServerLevel level, LivingEntity caster, LivingEntity target, ItemStack weapon,
                               Vec3 hitPosition, float damage, OffensiveSnapshot snapshot) {
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(caster, "caster");
        Objects.requireNonNull(target, "target");
        Objects.requireNonNull(weapon, "weapon");
        Objects.requireNonNull(hitPosition, "hitPosition");
        Objects.requireNonNull(snapshot, "snapshot");
        if (!Float.isFinite(damage) || damage < 0)
            throw new IllegalArgumentException("damage must be finite and nonnegative");
        if (!Double.isFinite(hitPosition.x) || !Double.isFinite(hitPosition.y) || !Double.isFinite(hitPosition.z))
            throw new IllegalArgumentException("hit position must be finite");
        if (caster.level() != level || target.level() != level || !caster.isAlive() || !target.isAlive()
                || caster.isRemoved() || target.isRemoved() || weapon.isEmpty()) return false;

        var source = new WeaponSource(level, caster, weapon, hitPosition, snapshot);
        float enchantedDamage = AttributeMath.amount(
                EnchantmentHelper.modifyDamage(level, source.weapon, target, source, damage));
        if (!SpellDamage.hurt(target, source, enchantedDamage, SpellDamage.Invulnerability.IGNORE_AND_GRANT, source.weapon)) return false;

        float knockback = EnchantmentHelper.modifyKnockback(level, source.weapon, target, source, 0);
        if (Float.isFinite(knockback) && knockback > 0) {
            double x = hitPosition.x - target.getX(), z = hitPosition.z - target.getZ();
            if (x * x + z * z < 1.0E-8) {
                x = caster.getX() - target.getX();
                z = caster.getZ() - target.getZ();
            }
            if (x * x + z * z < 1.0E-8) {
                double yaw = Math.toRadians(caster.getYRot());
                x = Math.sin(yaw);
                z = -Math.cos(yaw);
            }
            target.knockback(knockback * 0.5, x, z);
        }
        EnchantmentHelper.doPostAttackEffectsWithItemSource(level, target, source, source.weapon);
        return true;
    }

    /** The weapon is hit-local: later changes to the original stack cannot change this killing blow's Looting. */
    private static final class WeaponSource extends ClassifiedDamageSource implements OffensiveSnapshotSource {
        final LivingEntity caster;
        final ItemStack weapon;
        final OffensiveSnapshot snapshot;

        WeaponSource(ServerLevel level, LivingEntity caster, ItemStack weapon, Vec3 hitPosition, OffensiveSnapshot snapshot) {
            super(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(ModDamageTypes.PHYSICAL),
                    caster, caster, hitPosition, DamageBranches.PHYSICAL.getKey());
            this.caster = caster;
            this.weapon = weapon.copy();
            this.snapshot = snapshot;
        }

        @Override public ItemStack getWeaponItem() { return weapon; }
        @Override public OffensiveSnapshot offensiveSnapshot() { return snapshot; }
    }

    /** Replace the main-hand contribution, retaining any other slots a data pack lets Looting use. */
    @SubscribeEvent
    static void lootLevel(EnchantedEntityLootEvent event) {
        if (!(event.getDamageSource() instanceof WeaponSource source)
                || !event.getEnchantment().is(Enchantments.LOOTING)) return;
        Holder<Enchantment> looting = event.getEnchantment();
        int previous = 0, replacement = 0;
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (!looting.value().matchingSlot(slot)) continue;
            int equipped = source.caster.getItemBySlot(slot).getEnchantmentLevel(looting);
            previous = Math.max(previous, equipped);
            replacement = Math.max(replacement,
                    slot == EquipmentSlot.MAINHAND ? source.weapon.getEnchantmentLevel(looting) : equipped);
        }
        event.setEnchantmentLevel(Math.max(0, event.getEnchantmentLevel() + replacement - previous));
    }

    /**
     * Vanilla Looting changes equipment odds through AddValue effects, separately from loot-table levels. Adjust
     * only that additive contribution, keeping victim equipment and other event listeners' changes intact.
     * Data packs replacing Looting's equipment effect with a non-additive effect need their own integration.
     */
    @SubscribeEvent
    static void equipmentLooting(GetEquipmentDropChanceEvent event) {
        if (!(event.getKillingBlow() instanceof WeaponSource source) || event.isPreserved()) return;
        var looting = event.getLevel().registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolder(Enchantments.LOOTING);
        if (looting.isEmpty() || !looting.get().value().matchingSlot(EquipmentSlot.MAINHAND)) return;
        float previous = additiveEquipmentLooting(event.getLevel(), source.caster.getMainHandItem(), looting.get(),
                event.getEntity(), source);
        float replacement = additiveEquipmentLooting(event.getLevel(), source.weapon, looting.get(), event.getEntity(), source);
        event.setChance(event.getChance() + replacement - previous);
    }

    private static float additiveEquipmentLooting(ServerLevel level, ItemStack stack, Holder<Enchantment> looting,
                                                  LivingEntity victim, DamageSource source) {
        int enchantmentLevel = stack.getEnchantmentLevel(looting);
        if (enchantmentLevel <= 0) return 0;
        float bonus = 0;
        var context = Enchantment.damageContext(level, enchantmentLevel, victim, source);
        for (var effect : looting.value().getEffects(EnchantmentEffectComponents.EQUIPMENT_DROPS)) {
            if (effect.enchanted() == EnchantmentTarget.ATTACKER && effect.affected() == EnchantmentTarget.VICTIM
                    && effect.effect() instanceof AddValue add && effect.matches(context)) {
                bonus += add.process(enchantmentLevel, victim.getRandom(), 0);
            }
        }
        return bonus;
    }
}
