package com.xxttcrystal.cube_tale_magic_lib.smoke;

import com.xxttcrystal.cube_tale_magic_lib.api.damage.DamageBranch;
import com.xxttcrystal.cube_tale_magic_lib.api.damage.DamageHelper;
import com.xxttcrystal.cube_tale_magic_lib.combat.display.DamageNumberStyle;
import com.xxttcrystal.cube_tale_magic_lib.registry.DamageBranches;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModDamageTypes;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

/** Server fixtures use actual hurt calls; immutable expectations are the only cross-thread test data. */
final class DamageNumberSmokeSuite implements AutoCloseable {
    @FunctionalInterface interface Recorder { void test(String name, Runnable check); }
    record Expected(int id, UUID uuid, DamageNumberStyle style, float amount, boolean infinity,
                    boolean displayed, String name) {}
    private record Hit(Zombie target, ResourceKey<DamageType> type, ResourceKey<DamageBranch> branch,
                       float input, float expected, DamageNumberStyle style, String name) {}

    private final ServerLevel level;
    private final ServerPlayer player;
    private final Recorder recorder;
    private final List<LivingEntity> fixtures = new ArrayList<>();
    private final List<Hit> hits = new ArrayList<>();
    private final Consumer<LivingIncomingDamageEvent> cancellation = this::cancel;
    private Zombie blocked;
    private Zombie canceled;
    private Zombie zero;
    private Zombie forced;
    private Zombie lethal;
    private Pig friendly;
    private net.minecraft.world.entity.decoration.ArmorStand stand;
    private int stageTick;
    private boolean closed;
    volatile int stage = 1;
    volatile int burstCount;
    volatile List<Expected> initial = List.of();
    volatile List<Expected> visibility = List.of();
    volatile Expected burst;

    DamageNumberSmokeSuite(ServerLevel level, ServerPlayer player, Recorder recorder) {
        this.level = level;
        this.player = player;
        this.recorder = recorder;
        stageTick = level.getServer().getTickCount();
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, level.getServer());
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, level.getServer());
        level.getGameRules().getRule(GameRules.RULE_NATURAL_REGENERATION).set(false, level.getServer());
        level.setDayTime(18000);
        for (int x = -18; x <= 18; x++) for (int z = -18; z <= 24; z++) {
            level.setBlockAndUpdate(new BlockPos(x, 79, z),
                    (x % 4 == 0 && z % 4 == 0 ? Blocks.GLOWSTONE : Blocks.SMOOTH_STONE).defaultBlockState());
        }
        player.setGameMode(GameType.SURVIVAL);
        player.teleportTo(.5, 80, .5);
        player.setYRot(0);
        player.setYHeadRot(0);
        player.setXRot(0);
        for (var attribute : ModAttributes.all().values())
            player.getAttribute(attribute).setBaseValue(attribute.value().getDefaultValue());
        player.setHealth(player.getMaxHealth());
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, cancellation);
        prepareInitial();
    }

    void tick(int request, int cap) {
        int now = level.getServer().getTickCount();
        if (stage == 1 && request >= 1 && now - stageTick >= 20) {
            initialDamage();
            stage = 2;
            stageTick = now;
        } else if (stage == 2 && request >= 2) {
            prepareVisibility();
            stage = 3;
            stageTick = now;
        } else if (stage == 3 && request >= 2 && now - stageTick >= 15) {
            for (Expected expectation : visibility) {
                Zombie target = (Zombie) level.getEntity(expectation.uuid());
                damage(target, ModDamageTypes.PHYSICAL, null, expectation.amount());
            }
            stage = 4;
            stageTick = now;
        } else if (stage == 4 && request >= 3) {
            Zombie target = zombie(0, 7);
            burst = expected(target, DamageNumberStyle.PHYSICAL, .25F, false, true, "bounded_burst");
            burstCount = Math.min(4096, Math.max(32, cap + 32));
            stage = 5;
            stageTick = now;
        } else if (stage == 5 && request >= 3 && now - stageTick >= 15) {
            Zombie target = (Zombie) level.getEntity(burst.uuid());
            for (int i = 0; i < burstCount; i++) {
                target.invulnerableTime = 0;
                damage(target, ModDamageTypes.PHYSICAL, null, .25F);
            }
            recorder.test("server_actual_positive_burst_health_loss", () ->
                    close(target.getHealth(), 1000 - burstCount * .25, "Actual burst damage"));
            stage = 6;
            stageTick = now;
        } else if (stage == 6 && request >= 4) {
            close();
            stage = 7;
        }
    }

    private void prepareInitial() {
        int index = 0;
        for (DamageNumberStyle style : DamageNumberStyle.values()) {
            double x = (index % 7 - 3) * 1.7;
            double z = 8 + index / 7 * 3;
            Zombie target = zombie(x, z);
            var type = style == DamageNumberStyle.UNDEFINED ? ModDamageTypes.PHYSICAL
                    : ResourceKey.create(net.minecraft.core.registries.Registries.DAMAGE_TYPE,
                            net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("cube_tale_magic_lib", style.name().toLowerCase(java.util.Locale.ROOT)));
            var branch = style == DamageNumberStyle.UNDEFINED ? DamageBranches.UNDEFINED.getKey() : null;
            float amount = index + 1.25F;
            hits.add(new Hit(target, type, branch, amount, amount, style, "style_" + style.name()));
            index++;
        }
        Zombie cross = zombie(-4, 14);
        hits.add(new Hit(cross, ModDamageTypes.PHYSICAL, DamageBranches.FIRE.getKey(),
                6.5F, 6.5F, DamageNumberStyle.FIRE, "physical_type_explicit_fire_branch"));
        Zombie ancestor = zombie(-2, 14);
        hits.add(new Hit(ancestor, ModDamageTypes.PHYSICAL, DamageBranches.ELEMENT.getKey(),
                4.75F, 4.75F, DamageNumberStyle.MAGIC, "element_branch_inherits_magic_style"));
        Zombie reduced = zombie(0, 14);
        reduced.getAttribute(ModAttributes.get("final_damage_resistance")).setBaseValue(.25);
        reduced.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(3);
        reduced.setAbsorptionAmount(3);
        hits.add(new Hit(reduced, ModDamageTypes.PHYSICAL, null, 8, 6, DamageNumberStyle.PHYSICAL,
                "final_reduction_includes_absorption"));
        Zombie absorption = zombie(2, 14);
        absorption.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(5);
        absorption.setAbsorptionAmount(5);
        hits.add(new Hit(absorption, ModDamageTypes.PHYSICAL, null, 2, 2, DamageNumberStyle.PHYSICAL,
                "absorption_only_positive_damage"));
        blocked = zombie(4, 14);
        blocked.setYRot(180);
        blocked.setYHeadRot(180);
        blocked.setItemInHand(InteractionHand.MAIN_HAND, Items.SHIELD.getDefaultInstance());
        blocked.startUsingItem(InteractionHand.MAIN_HAND);
        canceled = zombie(-4, 17);
        zero = zombie(-2, 17);
        forced = zombie(0, 5);
        lethal = zombie(2, 17);
        lethal.setHealth(2);
        friendly = new Pig(EntityType.PIG, level);
        friendly.setNoAi(true);
        friendly.setNoGravity(true);
        friendly.moveTo(4, 80, 17);
        require(level.addFreshEntity(friendly), "Friendly fixture spawn");
        fixtures.add(friendly);
        stand = new net.minecraft.world.entity.decoration.ArmorStand(EntityType.ARMOR_STAND, level);
        stand.setNoGravity(true);
        stand.moveTo(5, 80, 17);
        require(level.addFreshEntity(stand), "Armor stand fixture spawn");
        fixtures.add(stand);
        var expectations = new ArrayList<Expected>();
        for (Hit hit : hits) expectations.add(expected(hit.target(), hit.style(), hit.expected(), false, true, hit.name()));
        expectations.add(expected(blocked, DamageNumberStyle.PHYSICAL, 0, false, false, "blocked_zero"));
        expectations.add(expected(canceled, DamageNumberStyle.PHYSICAL, 0, false, false, "canceled_zero"));
        expectations.add(expected(zero, DamageNumberStyle.PHYSICAL, 0, false, false, "original_zero"));
        expectations.add(expected(forced, DamageNumberStyle.TRUE, 1, true, true, "forced_infinity"));
        expectations.add(expected(lethal, DamageNumberStyle.PHYSICAL, 4, false, true, "ordinary_lethal_numeric"));
        expectations.add(expected(stand, DamageNumberStyle.PHYSICAL, 2, false, false, "armor_stand_excluded"));
        expectations.add(expected(friendly, DamageNumberStyle.PHYSICAL, 2, false, true, "passive_mob_displayed"));
        initial = List.copyOf(expectations);
    }

    private void initialDamage() {
        recorder.test("server_thirteen_styles_resolve_and_have_distinct_colors", () -> {
            require(DamageNumberStyle.values().length == 13, "Style count");
            require(java.util.Arrays.stream(DamageNumberStyle.values()).map(DamageNumberStyle::rgb).distinct().count() == 13,
                    "Duplicate style colors");
        });
        for (Hit hit : hits) {
            double hpBefore = hit.target().getHealth();
            double absBefore = hit.target().getAbsorptionAmount();
            damage(hit.target(), hit.type(), hit.branch(), hit.input());
            recorder.test("server_live_" + hit.name(), () -> {
                double actual = hpBefore - hit.target().getHealth() + absBefore - hit.target().getAbsorptionAmount();
                close(actual, hit.expected(), "Final applied damage including absorption");
            });
        }
        damage(blocked, ModDamageTypes.PHYSICAL, null, 8);
        damage(canceled, ModDamageTypes.PHYSICAL, null, 8);
        damage(zero, ModDamageTypes.PHYSICAL, null, 0);
        friendly.hurt(DamageHelper.source(level, ModDamageTypes.PHYSICAL), 2);
        stand.hurt(DamageHelper.source(level, ModDamageTypes.PHYSICAL), 2);
        forced.hurt(level.damageSources().genericKill(), 1);
        damage(lethal, ModDamageTypes.PHYSICAL, null, 4);
        recorder.test("server_blocked_canceled_zero_leave_health_unchanged", () -> {
            require(blocked.isBlocking(), "Shield fixture not blocking");
            close(blocked.getHealth(), 1000, "Blocked HP");
            close(canceled.getHealth(), 1000, "Canceled HP");
            close(zero.getHealth(), 1000, "Zero HP");
        });
        recorder.test("server_forced_positive_and_ordinary_lethal_damage", () -> {
            close(forced.getHealth(), 999, "Forced source actual damage");
            require(lethal.isDeadOrDying(), "Ordinary lethal fixture survived");
        });
    }

    private void prepareVisibility() {
        // Remove the color showcase so its mobs cannot stand in front of the visibility fixtures.
        fixtures.forEach(LivingEntity::discard);
        fixtures.clear();
        Zombie visible = zombie(0, 8);
        Zombie occluded = zombie(6, 10);
        Zombie invisible = zombie(-4, 9);
        invisible.addEffect(new MobEffectInstance(MobEffects.INVISIBILITY, 600, 0, false, false));
        Zombie offscreen = zombie(0, -8);
        for (int x = 3; x <= 8; x++) for (int y = 80; y <= 85; y++)
            level.setBlockAndUpdate(new BlockPos(x, y, 6), Blocks.STONE.defaultBlockState());
        visibility = List.of(expected(visible, DamageNumberStyle.PHYSICAL, 3, false, true, "visible"),
                expected(occluded, DamageNumberStyle.PHYSICAL, 3, false, false, "occluded"),
                expected(invisible, DamageNumberStyle.PHYSICAL, 3, false, false, "invisible"),
                expected(offscreen, DamageNumberStyle.PHYSICAL, 3, false, false, "offscreen"));
    }

    private Zombie zombie(double x, double z) {
        Zombie target = new Zombie(EntityType.ZOMBIE, level);
        target.setNoAi(true);
        target.setNoGravity(true);
        target.setSilent(true);
        target.setPersistenceRequired();
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000);
        target.getAttribute(Attributes.ARMOR).setBaseValue(0);
        target.getAttribute(Attributes.ARMOR_TOUGHNESS).setBaseValue(0);
        target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        target.setHealth(1000);
        target.moveTo(x, 80, z);
        require(level.addFreshEntity(target), "Zombie fixture spawn");
        fixtures.add(target);
        return target;
    }

    private void damage(Zombie target, ResourceKey<DamageType> type, ResourceKey<DamageBranch> branch, float amount) {
        target.invulnerableTime = 0;
        target.hurt(DamageHelper.source(level, type, branch, player, player, player.position()), amount);
    }

    private void cancel(LivingIncomingDamageEvent event) {
        if (event.getEntity() == canceled) event.setCanceled(true);
    }

    private static Expected expected(LivingEntity entity, DamageNumberStyle style, float amount,
                                     boolean infinity, boolean displayed, String name) {
        return new Expected(entity.getId(), entity.getUUID(), style, amount, infinity, displayed, name);
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        NeoForge.EVENT_BUS.unregister(cancellation);
        fixtures.forEach(LivingEntity::discard);
    }

    private static void close(double actual, double expected, String message) {
        require(Math.abs(actual - expected) < .001, message + ": expected " + expected + ", got " + actual);
    }
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
