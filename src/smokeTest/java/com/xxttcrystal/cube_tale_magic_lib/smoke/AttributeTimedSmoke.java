package com.xxttcrystal.cube_tale_magic_lib.smoke;

import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import com.xxttcrystal.cube_tale_magic_lib.utility.ExperienceDrops;
import com.xxttcrystal.cube_tale_magic_lib.utility.GroupedExperienceOrb;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;

/** Dev-only real-tick checks, shared by integrated and dedicated server controllers. */
public final class AttributeTimedSmoke {
    @FunctionalInterface
    public interface Recorder { void test(String name, Runnable check); }

    private final ServerLevel level;
    private final ServerPlayer player;
    private final Pig chargeActor;
    private final Recorder recorder;
    private final Map<String, Double> originalAttributes = new LinkedHashMap<>();
    private final Map<BlockPos, BlockState> waterFixture = new LinkedHashMap<>();
    private final Vec3 originalPosition;
    private final ItemStack originalMain;
    private final ItemStack originalChest;
    private final int originalFood;
    private final float originalSaturation;
    private final GameType originalGameMode;
    private final Consumer<LivingEntityUseItemEvent.Tick> tickListener = this::useTick;
    private final Consumer<LivingEntityUseItemEvent.Finish> finishListener = this::finishUse;
    private final Map<Integer, Integer> useCallbacks = new LinkedHashMap<>();
    private int phase;
    private int phaseTick;
    private int lastTick = Integer.MIN_VALUE;
    private int startRemaining;
    private int foodFinishes;
    private double dryDigSpeed;
    private boolean finished;

    public AttributeTimedSmoke(ServerLevel level, ServerPlayer player, Recorder recorder) {
        this.level = level;
        this.player = player;
        this.recorder = recorder;
        // The local client's released use key legitimately cancels server-forced player use.
        // A real ticking living fixture exercises the same base use pipeline without input races.
        chargeActor = new Pig(EntityType.PIG, level);
        chargeActor.setNoAi(true);
        chargeActor.setNoGravity(true);
        chargeActor.setSilent(true);
        chargeActor.moveTo(player.getX() + 2, player.getY() + 2, player.getZ());
        require(level.addFreshEntity(chargeActor), "Charge fixture spawn");
        originalPosition = player.position();
        originalMain = player.getMainHandItem().copy();
        originalChest = player.getItemBySlot(EquipmentSlot.CHEST).copy();
        originalFood = player.getFoodData().getFoodLevel();
        originalSaturation = player.getFoodData().getSaturationLevel();
        originalGameMode = player.gameMode.getGameModeForPlayer();
        for (String path : new String[] {"charge_speed", "elytra_flight", "creative_flight"}) {
            originalAttributes.put(path, player.getAttribute(ModAttributes.get(path)).getBaseValue());
        }
        NeoForge.EVENT_BUS.addListener(tickListener);
        NeoForge.EVENT_BUS.addListener(finishListener);
    }

    /** Call once from ServerTickEvent.Post; returns true when all checks and cleanup finish. */
    public boolean tick() {
        if (finished) return true;
        if (lastTick == player.tickCount) return false;
        lastTick = player.tickCount;
        int elapsed = player.tickCount - phaseTick;
        switch (phase) {
            case 0 -> {
                staticChecks(level, player, recorder);
                player.setGameMode(GameType.SURVIVAL);
                player.removeAllEffects();
                player.stopUsingItem();
                begin(Items.SHIELD.getDefaultInstance(), 0);
                next(1);
            }
            case 1 -> {
                if (elapsed < 4) break;
                recorder.test("charge_zero_freezes_real_ticks", () -> {
                    require(chargeActor.isUsingItem(), "Zero-speed use stopped");
                    require(chargeActor.getUseItemRemainingTicks() == startRemaining, "Zero speed advanced");
                });
                begin(Items.SHIELD.getDefaultInstance(), .5);
                next(2);
            }
            case 2 -> {
                if (elapsed < 4) break;
                recorder.test("charge_half_speed_real_ticks", () ->
                        require(startRemaining - chargeActor.getUseItemRemainingTicks() == 2, "Four ticks must advance two"));
                begin(Items.SHIELD.getDefaultInstance(), .25);
                next(3);
            }
            case 3 -> {
                if (elapsed < 5) break;
                recorder.test("charge_fraction_carries_across_real_ticks", () ->
                        require(startRemaining - chargeActor.getUseItemRemainingTicks() == 1, "Five quarter ticks advance one"));
                set(chargeActor, "charge_speed", .75);
                next(4);
            }
            case 4 -> {
                if (elapsed < 1) break;
                recorder.test("charge_fraction_survives_mid_use_speed_change", () ->
                        require(startRemaining - chargeActor.getUseItemRemainingTicks() == 2, "Quarter carry plus .75 must add one"));
                begin(Items.SHIELD.getDefaultInstance(), .5);
                next(5);
            }
            case 5 -> {
                if (elapsed < 1) break;
                recorder.test("charge_new_use_resets_fraction", () ->
                        require(startRemaining == chargeActor.getUseItemRemainingTicks(), "New session inherited old fraction"));
                set(chargeActor, "charge_speed", 2.5);
                next(6);
            }
            case 6 -> {
                if (elapsed < 1) break;
                recorder.test("charge_speed_change_reads_current_attribute", () ->
                        require(startRemaining - chargeActor.getUseItemRemainingTicks() == 3, ".5 carry plus2.5 must add3"));
                begin(Items.BOW.getDefaultInstance(), Integer.MAX_VALUE);
                next(7);
            }
            case 7 -> {
                if (elapsed < 1) break;
                recorder.test("charge_huge_bow_reaches_full_without_finishing", () -> {
                    require(chargeActor.isUsingItem(), "Bow completed automatically");
                    require(chargeActor.getTicksUsingItem() == 20, "Bow did not reach full charge");
                });
                next(8);
            }
            case 8 -> {
                if (elapsed < 3) break;
                recorder.test("charge_huge_bow_holds_until_release", () ->
                        require(chargeActor.isUsingItem() && chargeActor.getTicksUsingItem() == 20, "Bow did not hold full charge"));
                begin(Items.TRIDENT.getDefaultInstance(), Integer.MAX_VALUE);
                next(9);
            }
            case 9 -> {
                if (elapsed < 1) break;
                recorder.test("charge_huge_trident_reaches_full_without_finishing", () ->
                        require(chargeActor.isUsingItem() && chargeActor.getTicksUsingItem() == 10, "Trident did not reach full charge"));
                next(10);
            }
            case 10 -> {
                if (elapsed < 3) break;
                recorder.test("charge_huge_trident_holds_until_release", () ->
                        require(chargeActor.isUsingItem() && chargeActor.getTicksUsingItem() == 10, "Trident did not hold full charge"));
                foodFinishes = 0;
                begin(new ItemStack(Items.APPLE, 64), Integer.MAX_VALUE);
                next(11);
            }
            case 11 -> {
                if (elapsed < 1) break;
                recorder.test("charge_huge_food_completes_once_in_real_tick", () -> {
                    require(!chargeActor.isUsingItem(), "Food still in use");
                    require(chargeActor.getMainHandItem().getCount() == 63, "A real tick consumed multiple food items");
                    require(foodFinishes == 1, "Expected one food finish event, got " + foodFinishes);
                });
                next(12);
            }
            case 12 -> {
                if (elapsed < 3) break;
                recorder.test("charge_completion_does_not_repeat_and_callbacks_once", () -> {
                    require(chargeActor.getMainHandItem().getCount() == 63 && foodFinishes == 1, "Completion repeated");
                    require(!useCallbacks.isEmpty(), "No actual use-tick callbacks observed");
                    require(useCallbacks.values().stream().allMatch(n -> n == 1), "Multiple callbacks in one real tick");
                });
                begin(Items.SPYGLASS.getDefaultInstance(), .5);
                next(13);
            }
            case 13 -> {
                if (elapsed < 4) break;
                recorder.test("charge_spyglass_sustained_use_uses_multiplier", () ->
                        require(startRemaining - chargeActor.getUseItemRemainingTicks() == 2, "Spyglass ignored charge multiplier"));
                chargeActor.stopUsingItem();
                set(chargeActor, "charge_speed", 1);
                set(player, "elytra_flight", 1);
                player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
                player.teleportTo(originalPosition.x, Math.max(180, originalPosition.y + 60), originalPosition.z);
                player.setDeltaMovement(0, -.01, 0);
                player.setOnGround(false);
                recorder.test("elytra_attribute_starts_without_equipment", () ->
                        require(player.tryToStartFallFlying() && player.isFallFlying(), "Equipment-free glide did not start"));
                next(14);
            }
            case 14 -> {
                if (elapsed < 3) break;
                recorder.test("elytra_attribute_sustains_without_equipment", () ->
                        require(player.isFallFlying(), "Equipment-free glide did not sustain"));
                player.setItemSlot(EquipmentSlot.CHEST, Items.IRON_CHESTPLATE.getDefaultInstance());
                next(15);
            }
            case 15 -> {
                if (elapsed < 25) break;
                recorder.test("elytra_attribute_never_damages_unrelated_chest_armor", () -> {
                    require(player.isFallFlying(), "Glide stopped after equipping normal armor");
                    require(player.getItemBySlot(EquipmentSlot.CHEST).getDamageValue() == 0, "Chest armor damaged by gliding");
                });
                set(player, "elytra_flight", 0);
                next(16);
            }
            case 16 -> {
                if (elapsed < 1) break;
                recorder.test("elytra_attribute_revocation_stops_equipment_free_glide", () ->
                        require(!player.isFallFlying(), "Removed eligibility still glides"));
                player.fallDistance = 0;
                player.teleportTo(originalPosition.x, 200, originalPosition.z);
                player.setDeltaMovement(Vec3.ZERO);
                player.setItemInHand(InteractionHand.MAIN_HAND, Items.DIAMOND_PICKAXE.getDefaultInstance());
                player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
                next(17);
            }
            case 17 -> {
                if (elapsed < 1) break;
                recorder.test("creative_flight_removes_only_airborne_mining_penalty", () -> {
                    set(player, "creative_flight", 0);
                    player.setOnGround(true);
                    dryDigSpeed = player.getDigSpeed(Blocks.STONE.defaultBlockState(), player.blockPosition());
                    player.setOnGround(false);
                    double ordinaryAir = player.getDigSpeed(Blocks.STONE.defaultBlockState(), player.blockPosition());
                    set(player, "creative_flight", 1);
                    double flightAir = player.getDigSpeed(Blocks.STONE.defaultBlockState(), player.blockPosition());
                    close(ordinaryAir, dryDigSpeed / 5, "Vanilla air penalty");
                    close(flightAir, dryDigSpeed, "Attribute air mining");
                    require(!player.getAbilities().invulnerable, "Flight granted creative invulnerability");
                });
                BlockPos center = BlockPos.containing(originalPosition.x, 200, originalPosition.z);
                for (int x = -2; x <= 2; x++) for (int y = -2; y <= 3; y++) for (int z = -2; z <= 2; z++) {
                    BlockPos pos = center.offset(x, y, z);
                    waterFixture.put(pos, level.getBlockState(pos));
                    level.setBlockAndUpdate(pos, Blocks.WATER.defaultBlockState());
                }
                player.teleportTo(originalPosition.x, 200, originalPosition.z);
                player.setDeltaMovement(Vec3.ZERO);
                next(18);
            }
            case 18 -> {
                if (elapsed < 2) break;
                recorder.test("creative_flight_preserves_submerged_mining_penalty", () -> {
                    require(player.isEyeInFluid(FluidTags.WATER), "Water fixture did not cover eyes");
                    player.setOnGround(false);
                    double submerged = player.getDigSpeed(Blocks.STONE.defaultBlockState(), player.blockPosition());
                    double multiplier = player.getAttributeValue(Attributes.SUBMERGED_MINING_SPEED);
                    close(submerged, dryDigSpeed * multiplier, "Submerged penalty retained");
                    require(submerged < dryDigSpeed, "Underwater mining penalty disappeared");
                });
                close();
                return true;
            }
            default -> throw new IllegalStateException("Unexpected timed smoke phase " + phase);
        }
        return false;
    }

    public void close() {
        if (finished) return;
        finished = true;
        NeoForge.EVENT_BUS.unregister(tickListener);
        NeoForge.EVENT_BUS.unregister(finishListener);
        chargeActor.stopUsingItem();
        chargeActor.discard();
        player.stopUsingItem();
        player.stopFallFlying();
        originalAttributes.forEach((name, value) -> set(player, name, value));
        player.setItemInHand(InteractionHand.MAIN_HAND, originalMain);
        player.setItemSlot(EquipmentSlot.CHEST, originalChest);
        player.getFoodData().setFoodLevel(originalFood);
        player.getFoodData().setSaturation(originalSaturation);
        player.setGameMode(originalGameMode);
        waterFixture.forEach(level::setBlockAndUpdate);
        player.teleportTo(originalPosition.x, originalPosition.y, originalPosition.z);
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;
    }

    public static void staticChecks(ServerLevel level, ServerPlayer player, Recorder recorder) {
        recorder.test("experience_floor_total_before_orb_split", () -> {
            require(ExperienceDrops.scaledTotal(5, 1.5) == 7, "Round total once");
            Vec3 point = player.position().add(50, 30, 0);
            AABB bounds = new AABB(point, point).inflate(4);
            double old = player.getAttribute(ModAttributes.get("experience_multiplier")).getBaseValue();
            boolean mobLoot = level.getGameRules().getBoolean(GameRules.RULE_DOMOBLOOT);
            Zombie zombie = new Zombie(EntityType.ZOMBIE, level);
            try {
                level.getGameRules().getRule(GameRules.RULE_DOMOBLOOT).set(true, level.getServer());
                set(player, "experience_multiplier", 1.5);
                zombie.setNoAi(true);
                zombie.setNoGravity(true);
                zombie.moveTo(point.x, point.y, point.z);
                require(level.addFreshEntity(zombie), "XP fixture spawn");
                require(zombie.hurt(level.damageSources().playerAttack(player), 10000), "XP fixture did not take hit");
                long total = level.getEntitiesOfClass(ExperienceOrb.class, bounds).stream().mapToLong(orb ->
                        (long) orb.getValue() * ((GroupedExperienceOrb) orb).cubeMagic$getExperienceCount()).sum();
                require(total == 7, "Killed zombie XP expected7, got " + total);
            } finally {
                zombie.discard();
                level.getEntitiesOfClass(ExperienceOrb.class, bounds).forEach(ExperienceOrb::discard);
                set(player, "experience_multiplier", old);
                level.getGameRules().getRule(GameRules.RULE_DOMOBLOOT).set(mobLoot, level.getServer());
            }
        });
        recorder.test("experience_int_max_saturates_bounded_groups_and_persists", () -> {
            require(ExperienceDrops.scaledTotal(500, Integer.MAX_VALUE) == Integer.MAX_VALUE, "XP overflow");
            Vec3 point = player.position().add(55, 30, 0);
            AABB bounds = new AABB(point, point).inflate(4);
            try {
                ExperienceDrops.award(level, point, Integer.MAX_VALUE);
                var orbs = level.getEntitiesOfClass(ExperienceOrb.class, bounds);
                require(!orbs.isEmpty() && orbs.size() <= 11, "Unbounded XP entity count: " + orbs.size());
                long total = 0;
                for (ExperienceOrb orb : orbs) {
                    total += (long) orb.getValue() * ((GroupedExperienceOrb) orb).cubeMagic$getExperienceCount();
                    CompoundTag save = new CompoundTag();
                    orb.addAdditionalSaveData(save);
                    ExperienceOrb reloaded = new ExperienceOrb(EntityType.EXPERIENCE_ORB, level);
                    reloaded.readAdditionalSaveData(save);
                    require(reloaded.getValue() == orb.getValue(), "XP denomination lost on save");
                    require(((GroupedExperienceOrb) reloaded).cubeMagic$getExperienceCount()
                            == ((GroupedExperienceOrb) orb).cubeMagic$getExperienceCount(), "XP group count lost on save");
                }
                require(total == Integer.MAX_VALUE, "Grouped XP total changed: " + total);
            } finally {
                level.getEntitiesOfClass(ExperienceOrb.class, bounds).forEach(ExperienceOrb::discard);
            }
        });
    }

    private void begin(ItemStack item, double speed) {
        chargeActor.stopUsingItem();
        set(chargeActor, "charge_speed", speed);
        chargeActor.setItemInHand(InteractionHand.MAIN_HAND, item);
        chargeActor.startUsingItem(InteractionHand.MAIN_HAND);
        startRemaining = chargeActor.getUseItemRemainingTicks();
    }

    private void next(int phase) { this.phase = phase; phaseTick = player.tickCount; }

    private void useTick(LivingEntityUseItemEvent.Tick event) {
        if (event.getEntity() == chargeActor) useCallbacks.merge(chargeActor.tickCount, 1, Integer::sum);
    }

    private void finishUse(LivingEntityUseItemEvent.Finish event) {
        if (event.getEntity() == chargeActor && event.getItem().is(Items.APPLE)) foodFinishes++;
    }

    private static void set(LivingEntity player, String path, double value) {
        player.getAttribute(ModAttributes.get(path)).setBaseValue(value);
    }

    private static void close(double actual, double expected, String message) {
        require(Math.abs(actual - expected) < .0002, message + ": expected " + expected + ", got " + actual);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
