package com.xxttcrystal.cube_tale_magic_lib.smoke;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.ai.MobAmmo;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.ai.SpellAi;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.ai.SpellAiActions;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.ai.SpellAiBehaviors;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCaster;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.ai.SpellAiConditions;
import com.xxttcrystal.cube_tale_magic_lib.spell.ai.MobRangedItems;
import com.xxttcrystal.cube_tale_magic_lib.spell.ai.SpellAiProfile;
import com.xxttcrystal.cube_tale_magic_lib.spell.ai.SpellAiProfiles;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.enchantment.Enchantments;

final class EntityCombatSmoke {
    private final EntityAiSmokeClient smoke;
    private Zombie zombie;
    private Pig target;
    private int shots;
    private net.minecraft.world.phys.Vec3 fixedAim;
    private EntityCombatSmoke(EntityAiSmokeClient smoke) { this.smoke = smoke; }
    static void install(EntityAiSmokeClient smoke) { new EntityCombatSmoke(smoke).install(); }

    private void install() {
        smoke.once("new combat world", () -> {
            smoke.player().server.setDifficulty(Difficulty.NORMAL, true);
            smoke.player().serverLevel().setDayTime(18000);
            smoke.player().serverLevel().getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_DOMOBSPAWNING).set(false, smoke.player().server);
            smoke.player().teleportTo(3, -60, 3.4);
            smoke.camera(139, 6);
            smoke.player().serverLevel().setBlock(new net.minecraft.core.BlockPos(1, -58, 2), net.minecraft.world.level.block.Blocks.LIGHT.defaultBlockState(), 3);
            check("debug pack registered", SpellAiProfiles.get(ResourceLocation.parse("cube_tale_magic_lib_debug_spells:zombie_combat")).isPresent());
        });
        var potion = new ItemStack(Items.SPLASH_POTION);
        potion.set(DataComponents.POTION_CONTENTS, new PotionContents(Potions.SLOWNESS));
        smoke.once("zombie potion", () -> {
            create("splash_potion", ItemStack.EMPTY, MobAmmo.Mode.INFINITE_ARROWS, MobRangedItems.TridentMode.THROW);
            MobAmmo.insert(zombie, potion);
        });
        smoke.step("potion fired", () -> projectile(ThrownPotion.class).map(projectile -> {
            check("potion components and actual consumption", projectile.getItem().getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).is(Potions.SLOWNESS)
                    && count(Items.SPLASH_POTION) == 0);
            return true;
        }).orElse(false));
        smoke.once("zombie snowball", () -> create("snowball", new ItemStack(Items.SNOWBALL, 2), MobAmmo.Mode.INFINITE_ARROWS, MobRangedItems.TridentMode.THROW));
        smoke.step("snowball fired", () -> projectile(Snowball.class).map(projectile -> {
            check("one held snowball consumed", zombie.getMainHandItem().getCount() == 1);
            return true;
        }).orElse(false));
        smoke.once("zombie bow", () -> {
            create("bow", new ItemStack(Items.BOW), MobAmmo.Mode.INFINITE_ARROWS, MobRangedItems.TridentMode.THROW);
            check("zombie has no native ranged interface", !((Object) zombie instanceof RangedAttackMob));
            var arrow = new ItemStack(Items.TIPPED_ARROW, 2);
            arrow.set(DataComponents.POTION_CONTENTS, new PotionContents(Potions.SLOWNESS));
            MobAmmo.insert(zombie, arrow);
        });
        smoke.step("bow charging", () -> zombie.isUsingItem() && zombie.getTicksUsingItem() >= 3);
        smoke.shot("combat-zombie-bow.png");
        smoke.step("bow fired", () -> projectile(Arrow.class).map(arrow -> {
            check("infinite tipped arrows and bow durability", count(Items.TIPPED_ARROW) == 2 && arrow.pickup != AbstractArrow.Pickup.ALLOWED
                    && zombie.getMainHandItem().getDamageValue() == 1 && !zombie.isUsingItem());
            check("finite attack cooldown", !SpellAi.controller(zombie).orElseThrow().attackCooldowns().isEmpty());
            return true;
        }).orElse(false));
        smoke.once("finite bow without arrow", () -> create("bow", new ItemStack(Items.BOW), MobAmmo.Mode.CONSUME, MobRangedItems.TridentMode.THROW));
        smoke.waitTicks(8);
        smoke.once("supply a finite arrow", () -> {
            check("missing arrows reject bow", !zombie.isUsingItem() && SpellAi.controller(zombie).orElseThrow().reasons().containsValue("no ammunition"));
            MobAmmo.insert(zombie, new ItemStack(Items.ARROW));
        });
        smoke.step("finite bow fired", () -> projectile(Arrow.class).map(arrow -> {
            check("finite bow consumes one arrow", count(Items.ARROW) == 0);
            return true;
        }).orElse(false));
        smoke.once("zombie crossbow", () -> {
            create("crossbow", new ItemStack(Items.CROSSBOW), MobAmmo.Mode.CONSUME, MobRangedItems.TridentMode.THROW);
            MobAmmo.insert(zombie, new ItemStack(Items.ARROW, 2));
        });
        smoke.step("crossbow charging", () -> zombie.isUsingItem() && zombie.getTicksUsingItem() >= 3);
        smoke.shot("combat-zombie-crossbow.png");
        smoke.once("interrupt loading", () -> {
            SpellAi.stop(zombie);
            check("cancelled loading retains ammo", count(Items.ARROW) == 2 && !zombie.isUsingItem() && !CrossbowItem.isCharged(zombie.getMainHandItem()));
        });
        smoke.step("loaded crossbow", () -> CrossbowItem.isCharged(zombie.getMainHandItem()));
        smoke.once("interrupt loaded crossbow", () -> {
            SpellAi.stop(zombie);
            check("loaded crossbow retains one transferred arrow", count(Items.ARROW) == 1 && CrossbowItem.isCharged(zombie.getMainHandItem()));
            var saved = zombie.saveWithoutId(new CompoundTag());
            var loaded = EntityType.ZOMBIE.create(zombie.level());
            loaded.load(saved);
            check("stock and loaded crossbow survive save", CrossbowItem.isCharged(loaded.getMainHandItem())
                    && MobAmmo.contents(loaded).stream().mapToInt(ItemStack::getCount).sum() == 1);
        });
        smoke.step("crossbow fires", () -> projectile(Arrow.class).map(arrow -> {
            check("crossbow fires loaded ammo once", count(Items.ARROW) == 1 && !CrossbowItem.isCharged(zombie.getMainHandItem())
                    && zombie.getMainHandItem().getDamageValue() == 1);
            return true;
        }).orElse(false));
        smoke.once("zombie infinite crossbow", () ->
                create("crossbow", new ItemStack(Items.CROSSBOW), MobAmmo.Mode.INFINITE_ARROWS, MobRangedItems.TridentMode.THROW));
        smoke.step("infinite crossbow fires", () -> projectile(Arrow.class).map(arrow -> {
            check("infinite crossbow arrow cannot be recovered in survival",
                    arrow.pickup != AbstractArrow.Pickup.ALLOWED && count(Items.ARROW) == 0);
            return true;
        }).orElse(false));
        smoke.once("zombie loyalty trident", () -> {
            var stack = new ItemStack(Items.TRIDENT);
            var loyalty = smoke.player().serverLevel().registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(Enchantments.LOYALTY);
            stack.enchant(loyalty, 3);
            create("trident", stack, MobAmmo.Mode.INFINITE_ARROWS, MobRangedItems.TridentMode.THROW);
            zombie.level().setBlock(new net.minecraft.core.BlockPos(0, -59, 5), net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(), 3);
        });
        smoke.step("trident charging", () -> zombie.isUsingItem() && zombie.getTicksUsingItem() >= 2);
        smoke.shot("combat-zombie-trident.png");
        smoke.step("trident transferred", () -> projectile(ThrownTrident.class).map(trident -> {
            check("actual trident leaves hand", zombie.getMainHandItem().isEmpty() && trident.pickup == AbstractArrow.Pickup.ALLOWED
                    && trident.getPersistentData().contains(MobRangedItems.TRIDENT_HAND));
            SpellAi.setProfile(zombie, SpellAiActions.id("disabled"));
            zombie.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
            check("trident leaves under vanilla projectile physics", !trident.isNoPhysics());
            return true;
        }).orElse(false));
        smoke.step("loyalty returns to reserve", () -> {
            if (count(Items.TRIDENT) != 1) return false;
            check("returned exactly one damaged trident", projectile(ThrownTrident.class).isEmpty()
                    && MobAmmo.contents(zombie).stream().filter(stack -> stack.is(Items.TRIDENT)).findFirst().orElseThrow().getDamageValue() == 1);
            return true;
        });
        smoke.once("zombie retaining trident", () -> {
            zombie.level().removeBlock(new net.minecraft.core.BlockPos(0, -59, 5), false);
            create("trident", new ItemStack(Items.TRIDENT), MobAmmo.Mode.INFINITE_ARROWS, MobRangedItems.TridentMode.RETAIN);
        });
        smoke.step("retained weapon", () -> projectile(ThrownTrident.class).map(trident -> {
            check("retained trident replica is not recoverable", trident.pickup == AbstractArrow.Pickup.DISALLOWED
                    && zombie.getMainHandItem().is(Items.TRIDENT) && !trident.getPersistentData().contains(MobRangedItems.TRIDENT_HAND));
            return true;
        }).orElse(false));
        smoke.once("set up mixed combat", () -> {
            create("snowball", new ItemStack(Items.SNOWBALL, 3), MobAmmo.Mode.INFINITE_ARROWS, MobRangedItems.TridentMode.THROW);
            var melee = SpellAiBehaviors.action(SpellAiActions.id("test_melee"), new SpellAiActions.Melee(50)).priority(100).build();
            var ball = SpellAiBehaviors.action(SpellAiActions.id("test_ball"), new SpellAiActions.Item(SpellAiActions.id("snowball"), 150)).build();
            var spell = SpellAiBehaviors.attack(SpellAiActions.id("test_spell"), ResourceLocation.parse("cube_tale_magic_lib_debug_spells:entity_attack"))
                    .priority(500).weight(0).build();
            setProfile(List.of(melee, ball, spell), true);
        });
        smoke.step("ready shot wins over unavailable melee", () -> projectile(Snowball.class).map(ball -> {
            check("ready action beats higher priority approach", zombie.getMainHandItem().getCount() == 2 && !SpellCaster.isCasting(zombie));
            target.teleportTo(0.5, -60, 1.3);
            return true;
        }).orElse(false));
        smoke.step("melee runs during ranged cooldown", () -> SpellAi.controller(zombie).filter(controller ->
                controller.attackCooldowns().containsKey(SpellAiActions.id("test_melee"))).map(controller -> {
            check("both ordinary cooldowns survive an action switch", controller.attackCooldowns().containsKey(SpellAiActions.id("test_ball")));
            return true;
        }).orElse(false));
        smoke.once("set up approach", () -> {
            create("bow", new ItemStack(Items.BOW), MobAmmo.Mode.INFINITE_ARROWS, MobRangedItems.TridentMode.THROW);
            target.teleportTo(0.5, -60, 10.5);
            var ball = SpellAiBehaviors.action(SpellAiActions.id("approach_bow"), new SpellAiActions.Item(SpellAiActions.id("bow"), 150))
                    .distance(0, 5).build();
            setProfile(List.of(ball), true);
        });
        smoke.step("path into range then draw", () -> {
            if (!zombie.isUsingItem()) return false;
            check("ground navigation closes distance before drawing", zombie.getZ() > 4 && zombie.distanceTo(target) <= 5.2);
            return true;
        });
        smoke.step("strafe while drawing", () -> {
            var controller = SpellAi.controller(zombie).orElseThrow();
            if (!controller.movementDetail().startsWith("STRAFE MOVING")) return false;
            check("bow can strafe while drawing", zombie.isUsingItem());
            return true;
        });
        smoke.once("frame strafing zombie", () -> {
            var direction = zombie.position().subtract(smoke.player().position());
            smoke.camera((float) Math.toDegrees(Math.atan2(-direction.x, direction.z)), 5);
        });
        smoke.shot("combat-zombie-strafe.png");
        smoke.once("cast with automatic movement", () -> moveWhileCasting(SpellAiProfile.CastMovement.AUTO));
        smoke.step("stationary warmup", () -> SpellCaster.activeCast(zombie).filter(c -> c.channelWarmup()).map(c -> {
            fixedAim = c.fixedAimPoint();
            check("AUTO holds for movement-sensitive warmup", SpellAi.controller(zombie).orElseThrow().movementDetail().equals("hold"));
            target.teleportTo(2.5, -60, 4.5);
            return true;
        }).orElse(false));
        smoke.step("mobile channel", () -> SpellCaster.activeCast(zombie).filter(c -> c.channeling()
                && SpellAi.controller(zombie).orElseThrow().movementDetail().startsWith("STRAFE MOVING")).map(c -> {
            check("AUTO resumes movement during channel and preserves fixed aim", fixedAim != null && fixedAim.equals(c.fixedAimPoint()));
            return true;
        }).orElse(false));
        smoke.once("cast without movement", () -> moveWhileCasting(SpellAiProfile.CastMovement.HOLD));
        smoke.step("stationary mobile channel", () -> SpellCaster.activeCast(zombie).filter(c -> c.channeling()
                && c.progress() >= 6).map(c -> {
            check("HOLD suppresses movement during a mobile channel", SpellAi.controller(zombie).orElseThrow().movementDetail().equals("hold")
                    && zombie.position().distanceToSqr(new net.minecraft.world.phys.Vec3(0.5, -60, 0.5)) < 0.01);
            return true;
        }).orElse(false));
        smoke.once("clear combat fixtures", this::clear);
    }

    private void moveWhileCasting(SpellAiProfile.CastMovement movement) {
        create("bow", ItemStack.EMPTY, MobAmmo.Mode.INFINITE_ARROWS, MobRangedItems.TridentMode.THROW);
        var spell = SpellAiBehaviors.attack(SpellAiActions.id("mobile_spell"),
                ResourceLocation.parse("cube_tale_magic_lib_debug_spells:entity_mobile_channel"))
                .castMovement(movement).build();
        setProfile(List.of(spell), true);
    }

    private void create(String handler, ItemStack stack, MobAmmo.Mode ammo, MobRangedItems.TridentMode tridentMode) {
        clear();
        var level = smoke.player().serverLevel();
        zombie = EntityType.ZOMBIE.create(level);
        zombie.moveTo(0.5, -60, 0.5, 0, 0);
        zombie.setPersistenceRequired();
        zombie.goalSelector.removeAllGoals(goal -> true);
        zombie.targetSelector.removeAllGoals(goal -> true);
        zombie.setItemInHand(InteractionHand.MAIN_HAND, stack);
        level.addFreshEntity(zombie);
        target = smoke.pig(0.5, 4.5, false);
        zombie.setTarget(target);
        var profile = SpellAiActions.id("combat_smoke_" + shots++);
        var action = new SpellAiActions.Item(SpellAiActions.id(handler), 60, Optional.empty(), tridentMode);
        var behavior = new SpellAiProfile.Behavior(profile, SpellAiProfile.Category.ATTACK, Optional.empty(), Optional.empty(), 1,
                SpellAiProfile.TargetSelector.CURRENT_TARGET, new SpellAiConditions.Always(true), 0, 1, 1, 40,
                0, 14, false, false, Optional.empty(), Optional.of(action), SpellAiProfile.CastMovement.AUTO);
        SpellAiProfiles.registerDefaultProfile(profile, new SpellAiProfile(SpellAiProfile.ResourceMode.COOLDOWN_ONLY, 2, 16,
                List.of(behavior), Optional.of(new SpellAiProfile.Combat(ammo, 1, false, 1))));
        SpellAi.setProfile(zombie, profile);
    }
    private void setProfile(List<SpellAiProfile.Behavior> behaviors, boolean strafe) {
        var id = SpellAiActions.id("combat_smoke_" + shots++);
        SpellAiProfiles.registerDefaultProfile(id, new SpellAiProfile(SpellAiProfile.ResourceMode.COOLDOWN_ONLY, 2, 16,
                behaviors, Optional.of(new SpellAiProfile.Combat(MobAmmo.Mode.INFINITE_ARROWS, 1, strafe, 1))));
        SpellAi.setProfile(zombie, id);
    }
    private void clear() {
        if (zombie != null) {
            for (var projectile : zombie.level().getEntitiesOfClass(Projectile.class, zombie.getBoundingBox().inflate(32), value -> value.getOwner() == zombie)) projectile.discard();
            zombie.discard();
        }
        if (target != null) target.discard();
    }
    private int count(Item item) { return MobAmmo.contents(zombie).stream().filter(stack -> stack.is(item)).mapToInt(ItemStack::getCount).sum(); }
    private <T extends Projectile> Optional<T> projectile(Class<T> type) {
        return zombie.level().getEntitiesOfClass(type, zombie.getBoundingBox().inflate(32), value -> value.getOwner() == zombie).stream().findFirst();
    }
    private void check(String name, boolean passed) { smoke.check(name, passed, zombie == null ? "profiles" : SpellAi.controller(zombie).map(controller -> controller.reasons() + " " + controller.phase()).orElse("inactive")); }
}
