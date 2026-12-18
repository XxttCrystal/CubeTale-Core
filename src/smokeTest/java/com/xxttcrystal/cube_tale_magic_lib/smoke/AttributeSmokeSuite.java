package com.xxttcrystal.cube_tale_magic_lib.smoke;

import com.xxttcrystal.cube_tale_magic_lib.api.damage.DamageClassification;
import com.xxttcrystal.cube_tale_magic_lib.api.combat.CombatActions;
import com.xxttcrystal.cube_tale_magic_lib.api.combat.ProjectileCombat;
import com.xxttcrystal.cube_tale_magic_lib.api.damage.DamageHelper;
import com.xxttcrystal.cube_tale_magic_lib.api.vitality.Vitality;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModDamageTypes;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Common-side checks run against live entities in both integrated and dedicated servers. */
final class AttributeSmokeSuite {
    private final ServerLevel level;
    private final ServerPlayer player;
    private final Recorder recorder;
    private final List<Pig> fixtures = new ArrayList<>();

    AttributeSmokeSuite(ServerLevel level, ServerPlayer player, Recorder recorder) {
        this.level = level;
        this.player = player;
        this.recorder = recorder;
    }

    void run() {
        recorder.test("attributes_70_definitions_69_own_all_living", () -> {
            require(ModAttributes.all().size() == 72, "Attribute count");
            long own = ModAttributes.all().values().stream().filter(a -> a.unwrapKey().orElseThrow()
                    .location().getNamespace().equals("cube_tale_magic_lib")).count();
            require(own == 70, "Own registrations: " + own);
            Pig pig = pig();
            for (var holder : ModAttributes.all().values()) {
                require(pig.getAttribute(holder) != null, "Missing pig attribute " + holder);
                require(player.getAttribute(holder) != null, "Missing player attribute " + holder);
                require(holder.value().isClientSyncable(), "Unsynchronized attribute " + holder);
            }
            close(ModAttributes.value(pig, "fire_damage_multiplier"), 1, "Multiplier default");
            close(ModAttributes.value(pig, "life_steal"), 0, "Lifesteal default");
            set(pig, "life_steal", -1);
            close(ModAttributes.value(pig, "life_steal"), 0, "Lifesteal nonnegative");
            set(pig, "dodge_chance", 2);
            close(ModAttributes.value(pig, "dodge_chance"), 1, "Chance upper clamp");
        });
        recorder.test("attribute_ancestor_output_multipliers", () -> {
            Pig attacker = pig(), target = pig();
            set(attacker, "fire_damage_multiplier", 2);
            set(attacker, "element_damage_multiplier", 1.5);
            set(attacker, "magic_damage_multiplier", 2);
            set(attacker, "final_damage_multiplier", 1.25);
            hit(attacker, target, ModDamageTypes.FIRE, 1);
            close(100 - target.getHealth(), 7.5, "Three ancestors and final output");
        });
        recorder.test("attribute_resistance_layers_and_matching_penetration", () -> {
            Pig attacker = pig(), target = pig();
            set(target, "fire_damage_resistance", .5);
            set(target, "element_damage_resistance", .2);
            set(target, "magic_damage_resistance", .1);
            set(target, "final_damage_resistance", .3);
            set(attacker, "fire_damage_penetration", .25);
            hit(attacker, target, ModDamageTypes.FIRE, 10);
            close(100 - target.getHealth(), 10 * .75 * .8 * .9 * .7, "Independent reduction layers");
        });
        recorder.test("attribute_final_penetration_each_fire_layer", () -> {
            Pig attacker = pig(), target = pig();
            set(attacker, "final_damage_penetration", .1);
            hit(attacker, target, ModDamageTypes.FIRE, 10);
            close(100 - target.getHealth(), 14.641, "Fire final penetration 1.1^4");
        });
        recorder.test("attribute_final_penetration_each_physical_layer", () -> {
            Pig attacker = pig(), target = pig();
            set(attacker, "final_damage_penetration", .1);
            hit(attacker, target, ModDamageTypes.PHYSICAL, 10);
            close(100 - target.getHealth(), 12.1, "Physical final penetration 1.1^2");
        });
        recorder.test("attribute_negative_and_over_one_resistance", () -> {
            Pig attacker = pig(), vulnerable = pig(), immune = pig();
            set(vulnerable, "physical_damage_resistance", -.5);
            hit(attacker, vulnerable, ModDamageTypes.PHYSICAL, 4);
            close(100 - vulnerable.getHealth(), 6, "Negative resistance amplifies");
            set(immune, "physical_damage_resistance", 2);
            hit(attacker, immune, ModDamageTypes.PHYSICAL, 4);
            close(immune.getHealth(), 100, "Over-one resistance cannot heal");
        });
        recorder.test("attribute_true_ignores_final_resistance", () -> {
            Pig attacker = pig(), target = pig();
            set(target, "physical_damage_resistance", 1);
            set(target, "magic_damage_resistance", 1);
            set(target, "final_damage_resistance", .5);
            set(attacker, "final_damage_multiplier", 2);
            hit(attacker, target, ModDamageTypes.TRUE, 4);
            close(100 - target.getHealth(), 8, "True bypasses final resistance but retains offensive multiplier");
        });
        recorder.test("attribute_dodge_owned_but_not_self_or_environment", () -> {
            Pig attacker = pig(), target = pig();
            set(target, "dodge_chance", 1);
            hit(attacker, target, ModDamageTypes.TRUE, 4);
            close(target.getHealth(), 100, "Owned true hit dodged");
            hit(target, target, ModDamageTypes.PHYSICAL, 4);
            close(target.getHealth(), 96, "Self hit must not dodge");
            target.invulnerableTime = 0;
            DamageHelper.hurt(target, ModDamageTypes.PHYSICAL, 4);
            close(target.getHealth(), 92, "Environment must not dodge");
        });
        recorder.test("attribute_armor_penetration_does_not_mutate_target", () -> {
            Pig attacker = pig(), target = pig();
            target.getAttribute(Attributes.ARMOR).setBaseValue(20);
            target.getAttribute(Attributes.ARMOR_TOUGHNESS).setBaseValue(8);
            set(attacker, "armor_penetration", 20);
            set(attacker, "armor_toughness_penetration", 8);
            hit(attacker, target, ModDamageTypes.PHYSICAL, 10);
            close(target.getHealth(), 90, "Armor fully penetrated");
            close(target.getAttributeValue(Attributes.ARMOR), 20, "Original armor intact");
            close(target.getAttributeValue(Attributes.ARMOR_TOUGHNESS), 8, "Original toughness intact");
        });
        recorder.test("attribute_negative_armor_penetration_adds_effective_armor", () -> {
            Pig attacker = pig(), target = pig();
            set(attacker, "armor_penetration", -20);
            set(attacker, "armor_toughness_penetration", -8);
            hit(attacker, target, ModDamageTypes.PHYSICAL, 10);
            require(target.getHealth() > 90 && target.getHealth() < 100, "Negative penetration did not protect");
        });
        recorder.test("attribute_negative_extreme_armor_penetration_keeps_vanilla_cap", () -> {
            Pig attacker = pig(), target = pig();
            set(attacker, "armor_penetration", -200);
            var snowball = new net.minecraft.world.entity.projectile.Snowball(level, attacker);
            ProjectileCombat.capture(snowball);
            require(snowball.getWeaponItem() == null, "Fixture must exercise non-weapon projectile armor path");
            ProjectileCombat.hurt(target, snowball, DamageHelper.source(level, ModDamageTypes.PHYSICAL,
                    null, snowball, attacker, null), 400);
            close(target.getHealth(), 20, "Extreme added armor retains 80% reduction, cannot negate damage");
            close(target.getAttributeValue(Attributes.ARMOR), 0, "Target armor attribute remains unchanged");
        });
        recorder.test("attribute_healing_multiplier_then_overflow", () -> {
            Pig target = pig();
            target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(10);
            target.setHealth(6);
            set(target, "healing_efficiency", 2);
            set(target, "overheal", 10);
            target.heal(6);
            close(target.getHealth(), 10, "Heal normal pool first");
            close(target.getAbsorptionAmount(), 8, "Only remaining overflow");
        });
        recorder.test("attribute_healing_respects_cancel_and_modified_event", () -> {
            Pig canceled = pig(), modified = pig();
            canceled.setHealth(90);
            modified.setHealth(90);
            set(canceled, "overheal", 20);
            set(modified, "healing_efficiency", 2);
            java.util.function.Consumer<net.neoforged.neoforge.event.entity.living.LivingHealEvent> listener = event -> {
                if (event.getEntity() == canceled) event.setCanceled(true);
                if (event.getEntity() == modified) event.setAmount(3);
            };
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(listener);
            try {
                canceled.heal(100);
                modified.heal(100);
                close(canceled.getHealth(), 90, "Canceled healing");
                close(canceled.getAbsorptionAmount(), 0, "Canceled healing cannot overflow");
                close(modified.getHealth(), 96, "Modified event amount multiplied once");
            } finally { net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(listener); }
        });
        recorder.test("attribute_overheal_accumulates_and_cap_decrease_preserves", () -> {
            Pig target = pig();
            set(target, "overheal", 10);
            target.heal(3);
            target.heal(4);
            close(target.getAbsorptionAmount(), 7, "3+4 overflow below cap10");
            set(target, "overheal", 2);
            target.heal(8);
            close(target.getAbsorptionAmount(), 7, "Lower cap preserves existing pool");
        });
        recorder.test("attribute_overheal_potion_expiry_preserves_own_pool", () -> {
            Pig target = pig();
            target.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 200, 1));
            set(target, "overheal", 20);
            target.heal(5);
            close(target.getAbsorptionAmount(), 13, "Potion plus overflow");
            target.removeEffect(MobEffects.ABSORPTION);
            close(target.getAbsorptionAmount(), 5, "Potion removal keeps own contribution");
        });
        recorder.test("attribute_overheal_exceeds_vanilla_2048_local_cap", () -> {
            Pig target = pig();
            set(target, "overheal", 4000);
            target.heal(3000);
            close(target.getAbsorptionAmount(), 3000, "Own yellow hearts beyond vanilla max");
            require(Attributes.MAX_ABSORPTION.value() instanceof net.minecraft.world.entity.ai.attributes.RangedAttribute,
                    "Original vanilla ranged attribute replaced");
        });
        recorder.test("attribute_critical_damage_debt_alive_and_healable", () -> {
            Pig target = pig();
            target.setHealth(10);
            set(target, "critical_health", 10);
            DamageHelper.hurt(target, ModDamageTypes.PHYSICAL, 14);
            close(target.getHealth(), 0, "Public health is zero");
            close(Vitality.getLogicalHealth(target), -4, "Debt carries excess hit");
            require(target.isAlive() && !target.isDeadOrDying(), "Critical entity treated dead");
            target.heal(3);
            close(Vitality.getLogicalHealth(target), -1, "Heal repays debt");
            target.heal(4);
            close(target.getHealth(), 3, "Remaining heal restores ordinary life");
        });
        recorder.test("attribute_critical_sub_float_heal_keeps_zero_health_alive", () -> {
            Pig target = pig();
            set(target, "critical_health", 10);
            set(target, "healing_efficiency", 0.5);
            target.setHealth(0);
            target.heal(Float.MIN_VALUE);
            require(target.getHealth() == 0 && Vitality.isCritical(target) && target.isAlive(),
                    "Sub-float healing must retain critical protection at zero HP");
            target.heal(2);
            require(target.getHealth() == 1 && !Vitality.isCritical(target) && target.isAlive(),
                    "Representable healing must recover ordinary HP");
        });
        recorder.test("attribute_critical_boundary_and_totem_priority", () -> {
            Pig boundary = pig();
            boundary.setHealth(10);
            set(boundary, "critical_health", 10);
            DamageHelper.hurt(boundary, ModDamageTypes.PHYSICAL, 20);
            require(boundary.isDeadOrDying(), "Exact negative capacity must die");
            Pig totem = pig();
            totem.setHealth(10);
            set(totem, "critical_health", 10);
            totem.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
            DamageHelper.hurt(totem, ModDamageTypes.TRUE, 14);
            close(totem.getHealth(), 1, "Totem precedes critical entry");
            require(totem.getMainHandItem().isEmpty(), "Totem not consumed");
        });
        recorder.test("attribute_critical_direct_zero_and_persist", () -> {
            Pig target = pig();
            set(target, "critical_health", 10);
            target.setHealth(0);
            require(target.isAlive(), "Direct zero setter did not enter critical");
            DamageHelper.hurt(target, ModDamageTypes.PHYSICAL, 3);
            close(Vitality.getLogicalHealth(target), -3, "Can hurt after direct zero entry");
            CompoundTag saved = new CompoundTag();
            target.saveWithoutId(saved);
            Pig restored = new Pig(EntityType.PIG, level);
            restored.load(saved);
            close(Vitality.getLogicalHealth(restored), -3, "Saved critical debt");
            require(restored.isAlive(), "Reloaded critical entity dead");
            target.setHealth(2);
            close(Vitality.getLogicalHealth(target), 2, "Positive direct setter clears debt");
        });
        recorder.test("attribute_forced_marker_skips_resistance_and_critical", () -> {
            Pig target = pig();
            set(target, "critical_health", 100);
            set(target, "final_damage_resistance", 1);
            var forced = level.damageSources().genericKill();
            require(DamageClassification.usesForcedDamageRules(forced), "generic_kill forced tag");
            require(DamageClassification.usesForcedDamageRules(level.damageSources().fellOutOfWorld()), "void forced tag");
            target.hurt(forced, 110);
            require(target.isDeadOrDying(), "Forced lethal damage survived in critical");
        });
        recorder.test("attribute_explicit_critical_and_fixed_lifesteal", () -> {
            Pig attacker = pig(), target = pig();
            attacker.setHealth(50);
            set(attacker, "crit_chance", 1);
            set(attacker, "crit_damage_multiplier", 2);
            set(attacker, "life_steal", 4);
            CombatActions.hurt(target, DamageHelper.source(level, ModDamageTypes.PHYSICAL,
                    null, attacker, attacker, null), 5);
            close(target.getHealth(), 90, "Explicit critical damage");
            close(attacker.getHealth(), 54, "Fixed lifesteal");
        });
        recorder.test("attribute_absorption_only_cannot_lifesteal", () -> {
            Pig attacker = pig(), target = pig();
            attacker.setHealth(50);
            set(attacker, "life_steal", 4);
            target.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 200, 1));
            CombatActions.hurt(target, DamageHelper.source(level, ModDamageTypes.PHYSICAL,
                    null, attacker, attacker, null), 4);
            close(target.getHealth(), 100, "Absorption-only health");
            close(attacker.getHealth(), 50, "No lifesteal from absorption-only hit");
        });
        recorder.test("attribute_vanilla_player_attack_bridges_critical_and_lifesteal", () -> {
            Pig target = pig();
            double chance = ModAttributes.value(player, "crit_chance");
            double damage = ModAttributes.value(player, "crit_damage_multiplier");
            double steal = ModAttributes.value(player, "life_steal");
            float health = player.getHealth();
            ItemStack held = player.getMainHandItem();
            try {
                player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                player.setHealth(10);
                set(player, "crit_chance", 1);
                set(player, "crit_damage_multiplier", 2);
                set(player, "life_steal", 4);
                player.attack(target);
                require(target.getHealth() < 100, "Vanilla player attack rejected");
                close(player.getHealth(), 14, "Vanilla player attack lifesteal bridge");
            } finally {
                set(player, "crit_chance", chance);
                set(player, "crit_damage_multiplier", damage);
                set(player, "life_steal", steal);
                player.setHealth(health);
                player.setItemInHand(InteractionHand.MAIN_HAND, held);
            }
        });
        recorder.test("attribute_vanilla_mob_melee_bridges_critical_and_lifesteal", () -> {
            var zombie = new net.minecraft.world.entity.monster.Zombie(EntityType.ZOMBIE, level);
            zombie.setNoAi(true);
            zombie.setHealth(10);
            zombie.getAttribute(Attributes.ATTACK_DAMAGE).setBaseValue(3);
            set(zombie, "crit_chance", 1);
            set(zombie, "crit_damage_multiplier", 2);
            set(zombie, "life_steal", 2);
            Pig target = pig();
            require(zombie.doHurtTarget(target), "Vanilla mob melee rejected");
            close(target.getHealth(), 94, "Vanilla mob critical bridge");
            close(zombie.getHealth(), 12, "Vanilla mob lifesteal bridge");
        });
        recorder.test("attribute_lifesteal_on_exhausting_critical_reserve", () -> {
            Pig attacker = pig(), target = pig();
            attacker.setHealth(50);
            set(attacker, "life_steal", 4);
            set(target, "critical_health", 10);
            target.setHealth(-9);
            CombatActions.hurt(target, DamageHelper.source(level, ModDamageTypes.PHYSICAL,
                    null, attacker, attacker, null), 2);
            require(target.isDeadOrDying(), "Critical reserve not exhausted");
            close(attacker.getHealth(), 54, "Reserve-exhausting hit lifesteal");
        });
        recorder.test("attribute_projectile_launch_snapshot_owner_transfer_and_persistence", () -> {
            Pig first = pig(), second = pig();
            Arrow arrow = new Arrow(level, first, new ItemStack(Items.ARROW), null);
            set(first, "physical_damage_multiplier", 2);
            set(first, "projectile_velocity_multiplier", 2);
            set(first, "projectile_damage_bonus", 3);
            arrow.shoot(0, 0, 1, 1, 0);
            close(arrow.getDeltaMovement().length(), 2, "Initial speed multiplied once");
            set(first, "physical_damage_multiplier", 5);
            close(ProjectileCombat.snapshot(arrow).value("physical_damage_multiplier"), 2,
                    "Snapshot at launch ignores later attribute changes");
            Pig target = pig();
            var source = level.damageSources().arrow(arrow, first);
            target.hurt(source, 2);
            close(target.getHealth(), 90, "Snapshot projectile (2+3)*2");
            set(second, "physical_damage_multiplier", 3);
            set(second, "projectile_velocity_multiplier", 4);
            arrow.setOwner(second);
            close(ProjectileCombat.snapshot(arrow).value("physical_damage_multiplier"), 3, "New owner offense");
            ProjectileCombat.launch(arrow);
            close(arrow.getDeltaMovement().length(), 2, "Owner transfer cannot reapply speed");
            CompoundTag tag = new CompoundTag();
            arrow.saveWithoutId(tag);
            Arrow restored = new Arrow(EntityType.ARROW, level);
            restored.load(tag);
            close(ProjectileCombat.snapshot(restored).value("physical_damage_multiplier"), 3, "Persisted snapshot");
            ProjectileCombat.launch(restored);
            close(restored.getDeltaMovement().length(), 2, "Reload cannot reapply speed");
        });
        recorder.test("attribute_projectile_zero_base_stays_zero", () -> {
            Pig attacker = pig(), target = pig();
            set(attacker, "projectile_damage_bonus", 100);
            Arrow arrow = new Arrow(level, attacker, new ItemStack(Items.ARROW), null);
            arrow.shoot(0, 0, 1, 1, 0);
            target.hurt(level.damageSources().arrow(arrow, attacker), 0);
            close(target.getHealth(), 100, "Zero damage shot cannot gain damage");
        });
        recorder.test("attribute_projectile_full_velocity_pairing_and_update_packets", () -> {
            Pig owner = pig();
            Arrow arrow = new Arrow(level, owner, new ItemStack(Items.ARROW), null);
            arrow.setDeltaMovement(6, 0, 0);
            List<net.minecraft.network.protocol.Packet<?>> packets = new ArrayList<>();
            var tracker = new net.minecraft.server.level.ServerEntity(level, arrow, 1, true, packets::add);
            tracker.sendPairingData(player,
                    new net.neoforged.neoforge.network.bundle.PacketAndPayloadAcceptor<>(packets::add));
            var pairing = velocityPayloads(packets);
            require(pairing.size() == 1, "Pairing must append exactly one complete velocity payload");
            close(pairing.getFirst().velocity().x, 6, "Pairing velocity is not truncated to 3.9");
            require(pairing.getFirst().matches(arrow), "Pairing UUID/dimension identity");
            packets.clear();
            tracker.sendChanges();
            packets.clear();
            arrow.setDeltaMovement(8, 0, 0);
            tracker.sendChanges();
            var update = velocityPayloads(packets);
            require(update.size() == 1, "Motion update must append complete velocity");
            close(update.getFirst().velocity().x, 8, "Updated velocity is not truncated");
            packets.clear();
            arrow.hurtMarked = true;
            tracker.sendChanges();
            require(velocityPayloads(packets).size() == 1, "Unchanged hurtMarked motion still needs full correction");
        });
        recorder.test("attribute_projectile_fireball_motion_bundle_gets_complete_vector", () -> {
            var fireball = new net.minecraft.world.entity.projectile.SmallFireball(EntityType.SMALL_FIREBALL, level);
            fireball.setDeltaMovement(6, 0, 0);
            List<net.minecraft.network.protocol.Packet<?>> packets = new ArrayList<>();
            var tracker = new net.minecraft.server.level.ServerEntity(level, fireball, 1, true, packets::add);
            tracker.sendChanges();
            packets.clear();
            fireball.setDeltaMovement(9, 0, 0);
            tracker.sendChanges();
            require(packets.stream().anyMatch(packet -> packet instanceof net.minecraft.network.protocol.game.ClientboundBundlePacket),
                    "Fixture must exercise vanilla fireball motion+power bundle");
            var updates = velocityPayloads(packets);
            require(updates.size() == 1, "Fireball bundle full-vector correction");
            close(updates.getFirst().velocity().x, 9, "Fireball full velocity");
        });
        recorder.test("attribute_projectile_velocity_codec_identity_and_vector_limit", () -> {
            Arrow arrow = new Arrow(EntityType.ARROW, level);
            arrow.setDeltaMovement(8, -6, 0);
            var payload = com.xxttcrystal.cube_tale_magic_lib.combat.ProjectileVelocityPayload.of(arrow);
            var buffer = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), level.registryAccess());
            try {
                com.xxttcrystal.cube_tale_magic_lib.combat.ProjectileVelocityPayload.CODEC.encode(buffer, payload);
                var decoded = com.xxttcrystal.cube_tale_magic_lib.combat.ProjectileVelocityPayload.CODEC.decode(buffer);
                require(decoded.matches(arrow), "Full-vector codec preserves exact entity identity");
                close(decoded.velocity().length(), 10, "Complete unquantized vector codec");
                var stale = new com.xxttcrystal.cube_tale_magic_lib.combat.ProjectileVelocityPayload(
                        payload.dimension(), payload.entityId(), java.util.UUID.randomUUID(), payload.velocity());
                require(!stale.matches(arrow), "Reused entity ID with a different UUID must reject stale packet");
            } finally { buffer.release(); }
            var limited = ProjectileCombat.limitVelocity(new net.minecraft.world.phys.Vec3(3, 4, 0), 2);
            close(limited.length(), 2, "Vector length budget");
            close(limited.x / limited.y, .75, "Direction preserved by uniform limit");
            var enormous = ProjectileCombat.limitVelocity(new net.minecraft.world.phys.Vec3(Float.MAX_VALUE, Float.MAX_VALUE, 0), 128);
            close(enormous.length(), 128, "Huge finite vectors do not overflow normalization");
        });
        recorder.test("attribute_projectile_extreme_multiplier_respects_runtime_budget", () -> {
            Pig owner = pig();
            set(owner, "projectile_velocity_multiplier", Integer.MAX_VALUE);
            Arrow arrow = new Arrow(level, owner, new ItemStack(Items.ARROW), null);
            arrow.setDeltaMovement(3, 4, 0);
            ProjectileCombat.launch(arrow);
            close(arrow.getDeltaMovement().length(),
                    com.xxttcrystal.cube_tale_magic_lib.config.CombatConfig.maximumProjectileSpeed(), "Live launch speed budget");
            close(arrow.getDeltaMovement().x / arrow.getDeltaMovement().y, .75, "Launch direction preserved");
            arrow.setDeltaMovement(1e12, 0, 0);
            arrow.tick();
            require(arrow.getDeltaMovement().length() <=
                    com.xxttcrystal.cube_tale_magic_lib.config.CombatConfig.maximumProjectileSpeed(), "Tick before collision is bounded");
        });
        for (Pig fixture : fixtures) fixture.discard();
    }

    private static List<com.xxttcrystal.cube_tale_magic_lib.combat.ProjectileVelocityPayload> velocityPayloads(
            List<net.minecraft.network.protocol.Packet<?>> packets) {
        List<com.xxttcrystal.cube_tale_magic_lib.combat.ProjectileVelocityPayload> payloads = new ArrayList<>();
        for (var packet : packets) {
            if (packet instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket custom
                    && custom.payload() instanceof com.xxttcrystal.cube_tale_magic_lib.combat.ProjectileVelocityPayload velocity)
                payloads.add(velocity);
        }
        return payloads;
    }

    private Pig pig() {
        Pig pig = new Pig(EntityType.PIG, level);
        pig.setNoAi(true);
        pig.setNoGravity(true);
        pig.setSilent(true);
        pig.moveTo(player.getX() + 3, player.getY() + 1, player.getZ());
        pig.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        pig.setHealth(100);
        require(level.addFreshEntity(pig), "Fixture spawn");
        fixtures.add(pig);
        return pig;
    }

    private void hit(LivingEntity attacker, LivingEntity target,
            net.minecraft.resources.ResourceKey<net.minecraft.world.damagesource.DamageType> type, float amount) {
        target.hurt(DamageHelper.source(level, type, null, attacker, attacker, null), amount);
    }

    static void set(LivingEntity entity, String path, double value) {
        var instance = entity.getAttribute(ModAttributes.get(path));
        require(instance != null, "Attribute absent: " + path);
        instance.setBaseValue(value);
    }

    static void close(double actual, double expected, String message) {
        require(Math.abs(actual - expected) < .0002, message + ": expected " + expected + ", got " + actual);
    }

    static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    @FunctionalInterface
    interface Recorder { void test(String name, Runnable task); }
}
