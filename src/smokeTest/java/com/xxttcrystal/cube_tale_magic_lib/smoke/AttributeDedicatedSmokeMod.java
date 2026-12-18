package com.xxttcrystal.cube_tale_magic_lib.smoke;

import com.google.gson.GsonBuilder;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.logging.LogUtils;
import com.xxttcrystal.cube_tale_magic_lib.api.damage.DamageHelper;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastSource;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCaster;
import com.xxttcrystal.cube_tale_magic_lib.api.vitality.Vitality;
import com.xxttcrystal.cube_tale_magic_lib.debug.DebugChargeSpells;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModDamageTypes;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Dedicated-side smoke driver. The actual player must log in over a TCP connection. */
@Mod(value = DamageSmokeMod.ID, dist = Dist.DEDICATED_SERVER)
public final class AttributeDedicatedSmokeMod {
    private final List<Map<String, Object>> checks = new ArrayList<>();
    private final List<String> failures = new ArrayList<>();
    private final Map<String, Object> evidence = new LinkedHashMap<>();
    private int phase;
    private boolean criticalAck;
    private boolean healedAck;
    private boolean chargeAck;
    private boolean normalHudAck;
    private boolean criticalHudAck;
    private boolean extremeHudAck;
    private int startTick;
    private int finishTick;
    private net.minecraft.world.entity.projectile.Arrow velocityArrow;
    private final long deadline = System.nanoTime() + 180_000_000_000L;

    private boolean spellAck;
    private boolean storedMissingAck;
    private boolean storedRecoveredAck;

    public AttributeDedicatedSmokeMod(net.neoforged.bus.api.IEventBus modBus) {
        NeoForge.EVENT_BUS.addListener(this::commands);
        NeoForge.EVENT_BUS.addListener(this::tick);
    }

    private void commands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("ctml_smoke_ack")
                .then(Commands.argument("phase", StringArgumentType.word()).executes(context -> {
                    String value = StringArgumentType.getString(context, "phase");
                    if (value.equals("critical")) criticalAck = true;
                    if (value.equals("healed")) healedAck = true;
                    if (value.equals("charge")) chargeAck = true;
                    if (value.equals("hud_normal")) normalHudAck = true;
                    if (value.equals("hud_critical")) criticalHudAck = true;
                    if (value.equals("hud_extreme")) extremeHudAck = true;
                    if (value.equals("spell")) spellAck = true;
                    if (value.equals("stored_missing")) storedMissingAck = true;
                    if (value.equals("stored_recovered")) storedRecoveredAck = true;
                    return 1;
                })));
    }

    private void tick(ServerTickEvent.Post event) {
        var server = event.getServer();
        if (!server.isDedicatedServer() || phase == 4) return;
        if (System.nanoTime() > deadline) {
            failures.add("Dedicated smoke controller timed out");
            writeReport();
            phase = 4;
            server.halt(false);
            return;
        }
        if (phase == 3 && server.getTickCount() >= finishTick + 20) {
            phase = 4;
            server.halt(false);
            return;
        }
        if (phase != 0 && phase != 3 && server.getTickCount() > startTick + 1800) {
            failures.add("Remote client acknowledgement timed out");
            writeReport();
            phase = 4;
            server.halt(false);
            return;
        }
        if (server.getPlayerList().getPlayers().isEmpty()) return;
        ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
        if (player.tickCount < 85) {
            // Saved marker101 must not be mistaken for this run's prepared fixture on login.
            AttributeSmokeSuite.set(player, "spell_power", 0);
            return;
        }
        try {
            if (phase == 0) {
                phase = 1;
                startTick = server.getTickCount();
                evidence.put("serverClass", server.getClass().getName());
                evidence.put("connectionClass", player.connection.getClass().getName());
                evidence.put("playerClass", player.getClass().getName());
                evidence.put("serverThread", Thread.currentThread().getName());
                // Repeated runs reuse this ignored world; clear every vanilla HUD/mitigation fixture too.
                player.stopUsingItem();
                player.removeAllEffects();
                player.getAttribute(Attributes.MAX_HEALTH).setBaseValue(20);
                player.setHealth(20);
                player.setAbsorptionAmount(0);
                player.getAttribute(Attributes.ARMOR).setBaseValue(0);
                player.getAttribute(Attributes.ARMOR_TOUGHNESS).setBaseValue(0);
                for (var holder : com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes.all().values())
                    player.getAttribute(holder).setBaseValue(holder.value().getDefaultValue());
                player.serverLevel().getGameRules().getRule(GameRules.RULE_NATURAL_REGENERATION).set(false, server);
                // The reused world spawns monsters at night; wild attackers would change the expected health values.
                player.serverLevel().getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
                player.serverLevel().getEntitiesOfClass(net.minecraft.world.entity.Mob.class, player.getBoundingBox().inflate(128),
                        mob -> mob instanceof net.minecraft.world.entity.monster.Enemy).forEach(net.minecraft.world.entity.Entity::discard);
                // Aborted earlier runs may leave named fixture arrows stuck in this reused world.
                var leftovers = new java.util.ArrayList<net.minecraft.world.entity.Entity>();
                player.serverLevel().getAllEntities().forEach(entity -> {
                    if (entity.getCustomName() != null && entity.getCustomName().getString().equals("CTMLVelocitySmoke"))
                        leftovers.add(entity);
                });
                leftovers.forEach(net.minecraft.world.entity.Entity::discard);
                player.setGameMode(GameType.SURVIVAL);
                new AttributeSmokeSuite(player.serverLevel(), player, this::test).run();
                player.removeAllEffects();
                player.setAbsorptionAmount(0);
                player.setHealth(10);
                AttributeSmokeSuite.set(player, "critical_health", 20);
                AttributeSmokeSuite.set(player, "overheal", 10);
                AttributeSmokeSuite.set(player, "elytra_flight", 1);
                AttributeSmokeSuite.set(player, "creative_flight", 1);
                player.invulnerableTime = 0;
                DamageHelper.hurt(player, ModDamageTypes.PHYSICAL, 13);
                AttributeSmokeSuite.set(player, "spell_power", 101);
                test("remote_server_player_critical_entry", () -> {
                    AttributeSmokeSuite.close(Vitality.getLogicalHealth(player), -3, "Remote player debt");
                    AttributeSmokeSuite.require(player.isAlive(), "Server critical player dead");
                });
            } else if (phase == 1 && criticalAck) {
                phase = 2;
                player.heal(5);
                AttributeSmokeSuite.set(player, "spell_power", 102);
                test("remote_server_heal_recovers_ordinary_life", () ->
                        AttributeSmokeSuite.close(player.getHealth(), 2, "Remote server healed health"));
            } else if (phase == 2 && healedAck) {
                phase = 20;
                player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,
                        net.minecraft.world.item.Items.SHIELD.getDefaultInstance());
                AttributeSmokeSuite.set(player, "charge_speed", .5);
                AttributeSmokeSuite.set(player, "spell_power", 103);
            } else if (phase == 20 && chargeAck) {
                phase = 21;
                test("remote_server_charge_half_speed_real_use", () -> {
                    AttributeSmokeSuite.require(player.isUsingItem(), "Remote use packet not processed");
                    AttributeSmokeSuite.require(player.getTicksUsingItem() >= 6 && player.getTicksUsingItem() <= 22,
                            "Server half-speed progress: " + player.getTicksUsingItem());
                });
                player.stopUsingItem();
                player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,
                        net.minecraft.world.item.ItemStack.EMPTY);
                player.getAttribute(Attributes.MAX_HEALTH).setBaseValue(48);
                player.getAttribute(Attributes.ARMOR).setBaseValue(30);
                player.getAttribute(Attributes.ARMOR_TOUGHNESS).setBaseValue(12.5);
                AttributeSmokeSuite.set(player, "critical_health", 48);
                AttributeSmokeSuite.set(player, "overheal", 45.5);
                player.setHealth(48);
                player.heal(45.5F);
                player.setHealth(43.5F);
                velocityArrow = new net.minecraft.world.entity.projectile.Arrow(
                        net.minecraft.world.entity.EntityType.ARROW, player.serverLevel());
                velocityArrow.setOwner(player);
                velocityArrow.setPos(player.getX(), player.getY() + 10, player.getZ());
                velocityArrow.setNoGravity(true);
                velocityArrow.setCustomName(net.minecraft.network.chat.Component.literal("CTMLVelocitySmoke"));
                velocityArrow.setDeltaMovement(0, 6, 0);
                player.serverLevel().addFreshEntity(velocityArrow);
                AttributeSmokeSuite.set(player, "spell_power", 104);
                test("remote_server_hud_normal_multirow_values", () -> {
                    AttributeSmokeSuite.close(player.getMaxHealth(), 48, "HUD normal max HP");
                    AttributeSmokeSuite.close(player.getHealth(), 43.5, "HUD normal current HP");
                    AttributeSmokeSuite.close(player.getAbsorptionAmount(), 45.5, "HUD yellow HP");
                    AttributeSmokeSuite.close(player.getArmorValue(), 30, "HUD armor uses original limit30");
                    AttributeSmokeSuite.close(player.getAttributeValue(Attributes.ARMOR_TOUGHNESS), 12.5, "HUD toughness");
                });
            } else if (phase == 21 && normalHudAck) {
                velocityArrow.discard();
                phase = 22;
                player.setHealth(-4.5F);
                AttributeSmokeSuite.set(player, "spell_power", 105);
                test("remote_server_hud_critical_retains_yellow_and_remaining", () -> {
                    AttributeSmokeSuite.require(player.isAlive(), "HUD critical player dead");
                    AttributeSmokeSuite.close(Vitality.getLogicalHealth(player), -4.5, "HUD critical debt");
                    AttributeSmokeSuite.close(Vitality.getRemainingCriticalHealth(player), 43.5, "HUD critical remaining");
                    AttributeSmokeSuite.close(player.getAbsorptionAmount(), 45.5, "HUD critical yellow pool");
                });
            } else if (phase == 22 && criticalHudAck) {
                phase = 23;
                AttributeSmokeSuite.set(player, "critical_health", Integer.MAX_VALUE);
                AttributeSmokeSuite.set(player, "overheal", Integer.MAX_VALUE);
                player.setHealth(48);
                player.heal(1_000_000_000F);
                player.setHealth(-4.5F);
                AttributeSmokeSuite.set(player, "spell_power", 106);
                test("remote_server_hud_extreme_pools_are_finite", () -> {
                    AttributeSmokeSuite.close(Vitality.getCriticalCapacity(player), Integer.MAX_VALUE, "Extreme reserve");
                    AttributeSmokeSuite.close(player.getAbsorptionAmount(), 1_000_000_064F, "Extreme yellow float pool");
                    AttributeSmokeSuite.require(player.isAlive(), "Extreme HUD state killed player");
                });
            } else if (phase == 23 && extremeHudAck) {
                phase = 24;
                com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge.learn(player,
                        com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.FIRE_BOLT.getId(), 5,
                        com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge.LearnSource.API);
                com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge.setLevel(player,
                        com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.FIRE_BOLT.getId(), 2);
                player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,
                        com.xxttcrystal.cube_tale_magic_lib.registry.ModItems.core(
                                com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.THUNDER, false, 3));
                AttributeSmokeSuite.set(player, "critical_health", 0);
                AttributeSmokeSuite.set(player, "overheal", 0);
                player.setHealth(20);
                AttributeSmokeSuite.set(player, "charge_speed", 1);
                com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCaster.setCooldown(player, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.FIRE_BOLT, 400);
                var result = com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCaster.cast(player, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.EARTH_SPIKE,
                        com.xxttcrystal.cube_tale_magic_lib.api.spell.CastSource.COMMAND,
                        new com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellTarget.PositionTarget(player.position().add(0, 0, 4)));
                test("remote_server_spell_charge_started", () ->
                        AttributeSmokeSuite.require(result.succeeded(), "Dedicated cast failed: " + result.failureReason()));
                AttributeSmokeSuite.set(player, "spell_power", 108);
            } else if (phase == 24 && spellAck && com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCaster.activeCast(player)
                    .map(cast -> cast.charge() >= 0.5).orElse(true)) {
                test("remote_server_spell_release_resolves", () -> {
                    AttributeSmokeSuite.require(com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCaster.release(player), "Release failed");
                    AttributeSmokeSuite.require(com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG.contains("earth_spike:end:COMPLETED"), "Log: " + com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG);
                    AttributeSmokeSuite.require(player.getAttribute(Attributes.MOVEMENT_SPEED)
                            .getModifier(com.xxttcrystal.cube_tale_magic_lib.spell.SpellPipeline.CHANT_SLOW_ID) == null, "Slow left");
                });
                phase = 25;
                SpellCaster.clearCooldowns(player);
                AttributeSmokeSuite.set(player, "cooldown_multiplier", 1);
                AttributeSmokeSuite.set(player, "mana_cost_multiplier", 1);
                AttributeSmokeSuite.set(player, "max_mana", 20);
                AttributeSmokeSuite.set(player, "mana_regen", 0);
                com.xxttcrystal.cube_tale_magic_lib.mana.Mana.set(player, 20);
                SpellChargeSmoke.runImmediate(player, (name, passed, detail) -> test("remote_server_stored_" + name,
                        () -> AttributeSmokeSuite.require(passed, String.valueOf(detail))));
                com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge.learn(player,
                        DebugChargeSpells.ORB.getId(),
                        com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge.LearnSource.API);
                com.xxttcrystal.cube_tale_magic_lib.spell.SpellSlots.set(player, 0,
                        java.util.Optional.of(DebugChargeSpells.ORB.getId()));
                com.xxttcrystal.cube_tale_magic_lib.spell.SpellSlots.select(player, 0);
                test("remote_server_stored_spell_consumes_one_layer_with_interval", () -> {
                    var result = SpellCaster.cast(player, DebugChargeSpells.ORB, CastSource.API);
                    AttributeSmokeSuite.require(result.succeeded(), "Stored spell failed: " + result.failureReason());
                    var charges = SpellCaster.charges(player, DebugChargeSpells.ORB);
                    AttributeSmokeSuite.require(charges.current() == 2 && charges.max() == 3,
                            "Stored layers after resolve: " + charges);
                    AttributeSmokeSuite.require(charges.rechargeRemaining() == 60 && charges.rechargeTotal() == 60
                                    && charges.intervalRemaining() == 6 && charges.intervalTotal() == 6,
                            "Stored spell recovery/interval: " + charges);
                    AttributeSmokeSuite.require(SpellCaster.cooldown(player, DebugChargeSpells.ORB) == 6,
                            "Stored spell incorrectly entered a full cooldown");
                });
                AttributeSmokeSuite.set(player, "spell_power", 109);
            } else if (phase == 25 && storedMissingAck
                    && SpellCaster.charges(player, DebugChargeSpells.ORB).current() == 3) {
                phase = 26;
                test("remote_server_stored_spell_recovers_in_background", () -> {
                    var charges = SpellCaster.charges(player, DebugChargeSpells.ORB);
                    AttributeSmokeSuite.require(charges.current() == 3 && charges.max() == 3
                                    && charges.rechargeRemaining() == 0 && charges.intervalRemaining() == 0,
                            "Recovered stored layers: " + charges);
                    AttributeSmokeSuite.require(SpellCaster.cooldown(player, DebugChargeSpells.ORB) == 0,
                            "Recovered stored spell still blocked");
                });
                AttributeSmokeSuite.set(player, "spell_power", 110);
            } else if (phase == 26 && storedRecoveredAck) {
                phase = 3;
                finishTick = server.getTickCount();
                AttributeSmokeSuite.set(player, "spell_power", 107);
                evidence.put("hudNormal", "43.5/48 HP; yellow45.5 HP; armor30; toughness12.5");
                evidence.put("hudCritical", "capacity48 HP; debt4.5 HP; remaining43.5 HP; yellow45.5 HP");
                evidence.put("hudExtreme", "capacity INT_MAX HP; debt4.5 HP; yellow about1e9 HP; compact GUI scale1");
                evidence.put("storedSpell", "stored_orb consumed 3->2 layers; 6 tick interval; 60 tick background recovery; remote missing/full HUD acknowledgements");
                writeReport();
            }
        } catch (Throwable error) {
            failures.add("dedicated controller: " + error);
            LogUtils.getLogger().error("Dedicated attribute smoke failed", error);
            writeReport();
            phase = 4;
            server.halt(false);
        }
    }

    private void test(String name, Runnable task) {
        var result = new LinkedHashMap<String, Object>();
        result.put("name", name);
        try {
            task.run();
            result.put("status", "passed");
            LogUtils.getLogger().info("Dedicated attribute PASS: {}", name);
        } catch (Throwable error) {
            result.put("status", "failed");
            result.put("error", error.toString());
            failures.add(name + ": " + error);
            LogUtils.getLogger().error("Dedicated attribute FAIL: {}", name, error);
        }
        checks.add(result);
    }

    private void writeReport() {
        var report = new LinkedHashMap<String, Object>();
        report.put("status", failures.isEmpty() && criticalAck && healedAck && chargeAck && normalHudAck
                && criticalHudAck && extremeHudAck && spellAck && storedMissingAck && storedRecoveredAck ? "passed" : "failed");
        report.put("completedAt", Instant.now().toString());
        report.put("checks", checks);
        report.put("failures", failures);
        report.put("evidence", evidence);
        try (var writer = Files.newBufferedWriter(Path.of("attribute-server-report.json"), StandardCharsets.UTF_8)) {
            new GsonBuilder().setPrettyPrinting().create().toJson(report, writer);
        } catch (Exception error) {
            LogUtils.getLogger().error("Could not write dedicated smoke report", error);
        }
    }
}
