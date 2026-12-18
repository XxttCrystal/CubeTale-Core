package com.xxttcrystal.cube_tale_magic_lib.mixin.combat;

import java.util.List;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ProjectileWeaponItem.class)
public interface ProjectileWeaponAccess {
    @Invoker("draw")
    static List<ItemStack> cubeMagic$draw(ItemStack weapon, ItemStack ammo, LivingEntity owner) { throw new AssertionError(); }

    @Invoker("createProjectile")
    Projectile cubeMagic$createProjectile(Level level, LivingEntity owner, ItemStack weapon, ItemStack ammo, boolean critical);
}
