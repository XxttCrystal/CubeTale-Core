package com.xxttcrystal.cube_tale_magic_lib.spell.ai;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.ai.MobAmmo;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.ai.SpellAiAction;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.ai.SpellAiActions;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellRelations;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.TargetSelector;
import com.xxttcrystal.cube_tale_magic_lib.mixin.combat.ProjectileWeaponAccess;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import javax.annotation.Nullable;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Unit;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.CrossbowAttackMob;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.Snowball;
import net.minecraft.world.entity.projectile.ThrownPotion;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.Vec3;

public final class MobRangedItems {
    public enum TridentMode { THROW, RETAIN }
    public static final String TRIDENT_HAND = "cube_tale_magic_lib.ai_trident_hand";
    private static final Map<ResourceLocation, Handler> HANDLERS = new LinkedHashMap<>();
    static {
        for (var kind : Kind.values()) register(SpellAiActions.id(kind.name().toLowerCase(java.util.Locale.ROOT)), new Vanilla(kind));
    }
    private MobRangedItems() {}

    public interface Handler {
        SpellAiAction.Check check(SpellAiAction.Context context, SpellAiActions.Item action);
        @Nullable SpellAiAction.Session start(SpellAiAction.Context context, SpellAiActions.Item action);
    }
    public static synchronized void register(ResourceLocation id, Handler handler) {
        if (HANDLERS.putIfAbsent(Objects.requireNonNull(id), Objects.requireNonNull(handler)) != null)
            throw new IllegalArgumentException("duplicate ranged item handler " + id);
    }
    public static boolean contains(ResourceLocation id) { return HANDLERS.containsKey(id); }
    public static SpellAiAction.Check check(SpellAiAction.Context context, SpellAiActions.Item action) {
        var handler = HANDLERS.get(action.handler());
        return handler == null ? SpellAiAction.Check.reject("unknown ranged item handler") : handler.check(context, action);
    }
    public static SpellAiAction.Session start(SpellAiAction.Context context, SpellAiActions.Item action) {
        var handler = HANDLERS.get(action.handler());
        return handler == null ? null : handler.start(context, action);
    }

    private enum Kind { BOW, CROSSBOW, TRIDENT, SPLASH_POTION, SNOWBALL }
    private record Weapon(InteractionHand hand, ItemStack stack) {}
    private record Ammo(@Nullable MobAmmo.Source source, ItemStack stack, boolean virtual) {
        String description() { return (virtual ? "infinite_arrow:" : "consume:") + (source == null ? "default" : source.description()); }
    }
    private record Vanilla(Kind kind) implements Handler {
        private boolean matches(ItemStack stack) {
            return switch (kind) {
                case BOW -> stack.getItem() instanceof BowItem;
                case CROSSBOW -> stack.getItem() instanceof CrossbowItem;
                case TRIDENT -> stack.getItem() instanceof TridentItem;
                case SPLASH_POTION -> stack.is(Items.SPLASH_POTION);
                case SNOWBALL -> stack.is(Items.SNOWBALL);
            };
        }
        private Optional<Weapon> held(Mob mob) {
            for (var hand : InteractionHand.values()) {
                var stack = mob.getItemInHand(hand);
                if (matches(stack)) return Optional.of(new Weapon(hand, stack));
            }
            return Optional.empty();
        }
        private boolean throwable() { return kind == Kind.SNOWBALL || kind == Kind.SPLASH_POTION; }
        public SpellAiAction.Check check(SpellAiAction.Context context, SpellAiActions.Item action) {
            if (!(context.caster() instanceof Mob mob) || !valid(mob, context.target())) return SpellAiAction.Check.reject("invalid mob/target");
            if (mob.isUsingItem()) return SpellAiAction.Check.reject("using another item");
            var weapon = held(mob).orElse(null);
            if (weapon == null && !throwable()) return SpellAiAction.Check.reject("missing held " + kind);
            if (kind == Kind.TRIDENT && (weapon.stack().getDamageValue() >= weapon.stack().getMaxDamage() - 1
                    || EnchantmentHelper.getTridentSpinAttackStrength(weapon.stack(), mob) > 0))
                return SpellAiAction.Check.reject("damaged or Riptide trident");
            if ((throwable() || kind == Kind.BOW || kind == Kind.CROSSBOW && !CrossbowItem.isCharged(weapon.stack()))
                    && ammunition(mob, weapon, context, action).isEmpty()) return SpellAiAction.Check.reject("no ammunition");
            return SpellAiActions.visible(mob, context);
        }
        private Optional<Ammo> ammunition(Mob mob, @Nullable Weapon weapon, SpellAiAction.Context context, SpellAiActions.Item action) {
            if (throwable()) {
                var source = weapon == null ? MobAmmo.find(mob, this::matches, this::matches, null)
                        : Optional.of(MobAmmo.inHand(mob, weapon.hand()));
                return source.map(value -> new Ammo(value, value.peek(), false));
            }
            var item = (ProjectileWeaponItem) weapon.stack().getItem();
            var source = MobAmmo.find(mob, item.getSupportedHeldProjectiles(weapon.stack()),
                    item.getAllSupportedProjectiles(weapon.stack()), weapon.hand());
            var mode = action.ammo().orElse(context.combat().ammo());
            if (source.isPresent()) {
                var stack = source.get().peek();
                return Optional.of(new Ammo(source.get(), stack, mode == MobAmmo.Mode.INFINITE_ARROWS && stack.is(ItemTags.ARROWS)));
            }
            return mode == MobAmmo.Mode.INFINITE_ARROWS ? Optional.of(new Ammo(null, new ItemStack(Items.ARROW), true)) : Optional.empty();
        }
        public SpellAiAction.Session start(SpellAiAction.Context context, SpellAiActions.Item action) {
            if (check(context, action).state() != SpellAiAction.Check.State.READY) return null;
            var mob = (Mob) context.caster();
            var weapon = held(mob).orElse(null);
            if (throwable()) {
                var ammo = ammunition(mob, weapon, context, action).orElse(null);
                if (ammo == null || !throwConsumable(mob, context.target(), ammo, kind)) return null;
                mob.swing(weapon == null ? InteractionHand.MAIN_HAND : weapon.hand());
                return new SpellAiAction.Session() {
                    public Step tick() { return Step.COMPLETE; }
                    public String phase() { return "thrown " + ammo.description(); }
                };
            }
            var session = new Charge(this, mob, weapon, context, action);
            return session.begin() ? session : null;
        }
    }

    private static final class Charge implements SpellAiAction.Session {
        private final Vanilla handler;
        private final Mob mob;
        private final Weapon weapon;
        private final SpellAiAction.Context context;
        private final SpellAiActions.Item action;
        private boolean using;
        private long readyAt;
        private int unseen;
        private String ammo = "none";
        private final long endAt;
        Charge(Vanilla handler, Mob mob, Weapon weapon, SpellAiAction.Context context, SpellAiActions.Item action) {
            this.handler = handler;
            this.mob = mob;
            this.weapon = weapon;
            this.context = context;
            this.action = action;
            this.endAt = mob.level().getGameTime() + 200;
        }
        boolean begin() {
            if (handler.kind() == Kind.CROSSBOW && CrossbowItem.isCharged(weapon.stack())) {
                readyAt = mob.level().getGameTime();
                ammo = "loaded";
                return true;
            }
            mob.startUsingItem(weapon.hand());
            using = ownsUse();
            if (using && handler.kind() == Kind.CROSSBOW && mob instanceof CrossbowAttackMob crossbow) crossbow.setChargingCrossbow(true);
            return using;
        }
        private boolean ownsUse() {
            return mob.isUsingItem() && mob.getUsedItemHand() == weapon.hand() && mob.getUseItem() == weapon.stack();
        }
        public Step tick() {
            LivingEntity target = context.target();
            if (!valid(mob, target) || mob.getItemInHand(weapon.hand()) != weapon.stack() || mob.level().getGameTime() >= endAt)
                return Step.FAILED;
            boolean visible = mob.getSensing().hasLineOfSight(target);
            unseen = visible ? 0 : unseen + 1;
            if (unseen >= 60) return Step.FAILED;
            double distance = mob.distanceTo(target);
            boolean canFire = visible && distance >= context.behavior().minDistance() && distance <= context.behavior().maxDistance();
            if (handler.kind() == Kind.CROSSBOW && !using) {
                if (mob.isUsingItem() || !CrossbowItem.isCharged(weapon.stack())) return Step.FAILED;
                if (!canFire || mob.level().getGameTime() < readyAt) return Step.RUNNING;
                var charged = weapon.stack().getOrDefault(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY);
                float speed = charged.contains(Items.FIREWORK_ROCKET) ? 1.6F : 3.15F;
                ((CrossbowItem) weapon.stack().getItem()).performShooting(mob.level(), mob, weapon.hand(), weapon.stack(), speed, inaccuracy(mob), target);
                if (mob instanceof CrossbowAttackMob crossbow) crossbow.onCrossbowAttackPerformed();
                return Step.COMPLETE;
            }
            if (!ownsUse()) return Step.FAILED;
            int ticks = mob.getTicksUsingItem();
            if (handler.kind() == Kind.CROSSBOW) {
                if (ticks < CrossbowItem.getChargeDuration(weapon.stack(), mob)) return Step.RUNNING;
                var selected = handler.ammunition(mob, weapon, context, action).orElse(null);
                if (selected == null || !loadCrossbow(selected)) return Step.FAILED;
                stop();
                readyAt = mob.level().getGameTime() + 20 + mob.getRandom().nextInt(20);
                return Step.RUNNING;
            }
            int duration = handler.kind() == Kind.BOW ? BowItem.MAX_DRAW_DURATION : TridentItem.THROW_THRESHOLD_TIME;
            if (ticks < duration || !canFire) return Step.RUNNING;
            if (handler.kind() == Kind.TRIDENT) {
                stop();
                return throwTrident(mob, target, weapon, action.tridentMode()) ? Step.COMPLETE : Step.FAILED;
            }
            var selected = handler.ammunition(mob, weapon, context, action).orElse(null);
            if (selected == null) return Step.FAILED;
            ammo = selected.description();
            stop();
            return shootBow(mob, target, weapon, selected, BowItem.getPowerForTime(ticks)) ? Step.COMPLETE : Step.FAILED;
        }
        private boolean loadCrossbow(Ammo selected) {
            var draw = draw(mob, weapon, selected);
            if (draw == null) return false;
            ammo = selected.description();
            weapon.stack().set(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.of(draw.projectiles()));
            mob.playSound(SoundEvents.CROSSBOW_LOADING_END.value(), 1, 1);
            return true;
        }
        public void stop() {
            if (!using) return;
            boolean own = ownsUse();
            if (own) mob.stopUsingItem();
            if (handler.kind() == Kind.CROSSBOW && (own || !mob.isUsingItem()) && mob instanceof CrossbowAttackMob crossbow)
                crossbow.setChargingCrossbow(false);
            using = false;
        }
        public String phase() {
            return (using ? handler.kind() == Kind.CROSSBOW ? "loading" : "charging" : "loaded") + " " + ammo;
        }
    }

    private record Draw(List<ItemStack> projectiles, ItemStack spent) {}
    private static @Nullable Draw draw(Mob mob, Weapon weapon, Ammo selected) {
        ItemStack copy = selected.stack().copy();
        int original = copy.getCount();
        var projectiles = ProjectileWeaponAccess.cubeMagic$draw(weapon.stack(), copy, mob);
        if (projectiles.isEmpty()) return null;
        int count = original - copy.getCount();
        ItemStack spent = ItemStack.EMPTY;
        if (selected.virtual()) for (var projectile : projectiles) projectile.set(DataComponents.INTANGIBLE_PROJECTILE, Unit.INSTANCE);
        else if (count > 0) {
            spent = selected.source().extract(selected.stack(), count);
            if (spent.isEmpty()) return null;
        }
        return new Draw(projectiles, spent);
    }
    private static boolean shootBow(Mob mob, LivingEntity target, Weapon weapon, Ammo selected, float power) {
        var draw = draw(mob, weapon, selected);
        if (draw == null) return false;
        var level = (ServerLevel) mob.level();
        var access = (ProjectileWeaponAccess) weapon.stack().getItem();
        int size = draw.projectiles().size();
        float spread = EnchantmentHelper.processProjectileSpread(level, weapon.stack(), mob, 0);
        float step = size == 1 ? 0 : 2 * spread / (size - 1);
        boolean fired = false;
        for (int index = 0; index < size; index++) {
            var ammo = draw.projectiles().get(index);
            boolean intangible = ammo.has(DataComponents.INTANGIBLE_PROJECTILE);
            var arrow = access.cubeMagic$createProjectile(level, mob, weapon.stack(), ammo, power >= 1);
            if (intangible && arrow instanceof AbstractArrow projectile) projectile.pickup = AbstractArrow.Pickup.DISALLOWED;
            float angle = ((size - 1) % 2) * step / 2 + (index % 2 == 0 ? 1 : -1) * ((index + 1) / 2) * step;
            aim(arrow, target, power * 3, inaccuracy(mob), 0.20, angle);
            if (level.addFreshEntity(arrow)) {
                fired = true;
                weapon.stack().hurtAndBreak(1, mob, LivingEntity.getSlotForHand(weapon.hand()));
                if (weapon.stack().isEmpty()) break;
            }
        }
        if (!fired) restore(mob, selected.source(), draw.spent());
        else mob.playSound(SoundEvents.ARROW_SHOOT, 1, 1);
        return fired;
    }
    private static boolean throwConsumable(Mob mob, LivingEntity target, Ammo ammo, Kind kind) {
        var used = ammo.source().extract(ammo.stack(), 1);
        if (used.isEmpty()) return false;
        Projectile projectile;
        if (kind == Kind.SPLASH_POTION) {
            var potion = new ThrownPotion(mob.level(), mob);
            potion.setItem(used);
            projectile = potion;
        } else {
            var snowball = new Snowball(mob.level(), mob);
            snowball.setItem(used);
            projectile = snowball;
        }
        boolean potion = kind == Kind.SPLASH_POTION;
        aim(projectile, target, potion ? 0.75F : 1.5F, 1, potion ? 0.20 : 0.12, 0);
        if (!mob.level().addFreshEntity(projectile)) {
            restore(mob, ammo.source(), used);
            return false;
        }
        mob.playSound(potion ? SoundEvents.SPLASH_POTION_THROW : SoundEvents.SNOWBALL_THROW, 0.5F, 1);
        return true;
    }
    private static boolean throwTrident(Mob mob, LivingEntity target, Weapon weapon, TridentMode mode) {
        var source = MobAmmo.inHand(mob, weapon.hand());
        var original = mode == TridentMode.THROW ? source.extract(weapon.stack(), 1) : weapon.stack();
        if (original.isEmpty()) return false;
        var thrown = original.copyWithCount(1);
        if (mode == TridentMode.THROW) {
            int damage = EnchantmentHelper.processDurabilityChange((ServerLevel) mob.level(), thrown, 1);
            thrown.setDamageValue(Math.min(thrown.getMaxDamage() - 1, thrown.getDamageValue() + damage));
        } else {
            EnchantmentHelper.updateEnchantments(thrown, mutable -> mutable.removeIf(holder -> holder.is(net.minecraft.world.item.enchantment.Enchantments.LOYALTY)));
        }
        var projectile = new ThrownTrident(mob.level(), mob, thrown);
        projectile.pickup = mode == TridentMode.THROW ? AbstractArrow.Pickup.ALLOWED : AbstractArrow.Pickup.DISALLOWED;
        if (mode == TridentMode.THROW) projectile.getPersistentData().putInt(TRIDENT_HAND, weapon.hand().ordinal());
        aim(projectile, target, TridentItem.SHOOT_POWER, inaccuracy(mob), 0.15, 0);
        if (!mob.level().addFreshEntity(projectile)) {
            if (mode == TridentMode.THROW) restore(mob, source, original);
            return false;
        }
        if (mode == TridentMode.RETAIN) weapon.stack().hurtAndBreak(1, mob, LivingEntity.getSlotForHand(weapon.hand()));
        var sound = EnchantmentHelper.pickHighestLevel(thrown, net.minecraft.world.item.enchantment.EnchantmentEffectComponents.TRIDENT_SOUND).orElse(SoundEvents.TRIDENT_THROW);
        mob.playSound(sound.value(), 1, 1);
        return true;
    }
    private static void restore(Mob mob, @Nullable MobAmmo.Source source, ItemStack stack) {
        if (source == null || stack.isEmpty()) return;
        var left = source.restore(stack);
        if (!left.isEmpty()) mob.spawnAtLocation(left);
    }
    public static boolean valid(Mob mob, @Nullable LivingEntity target) {
        return target != null && target != mob && target.isAlive() && target.level() == mob.level() && mob.canAttack(target)
                && TargetSelector.canLock(mob, target) && !SpellRelations.isAlly(mob, target)
                && mob.isWithinRestriction(target.blockPosition());
    }
    private static float inaccuracy(Mob mob) { return 14 - mob.level().getDifficulty().getId() * 4; }
    private static void aim(Projectile projectile, LivingEntity target, float speed, float spread, double lift, float angle) {
        Vec3 offset = target.getPosition(1).add(0, target.getBbHeight() / 3, 0).subtract(projectile.position());
        Vec3 direction = offset.add(0, offset.horizontalDistance() * lift, 0).yRot((float) Math.toRadians(angle));
        projectile.shoot(direction.x, direction.y, direction.z, speed, spread);
    }
}
