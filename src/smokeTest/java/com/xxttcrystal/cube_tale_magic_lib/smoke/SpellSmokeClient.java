package com.xxttcrystal.cube_tale_magic_lib.smoke;

import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastFailure;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastResult;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastSource;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCaster;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellTarget;
import com.xxttcrystal.cube_tale_magic_lib.client.spell.ClientSpellState;
import com.xxttcrystal.cube_tale_magic_lib.debug.DebugChargeSpells;
import com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells;
import com.xxttcrystal.cube_tale_magic_lib.mana.Mana;
import com.xxttcrystal.cube_tale_magic_lib.spell.SpellAttachments;
import com.xxttcrystal.cube_tale_magic_lib.spell.SpellCasterData;
import com.xxttcrystal.cube_tale_magic_lib.spell.SpellPipeline;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Integrated-world spell pipeline smoke: four cast modes, failures, interruptions, chain list, sync and indicators. */
public final class SpellSmokeClient {
    private final List<Map<String, Object>> checks = new ArrayList<>();
    private final Map<String, Object> evidence = new LinkedHashMap<>();
    private final String worldName = "spell-smoke-" + UUID.randomUUID();
    private final long deadline = System.nanoTime() + 300_000_000_000L;
    private final List<Step> steps = new ArrayList<>();
    private boolean requested;
    private volatile boolean connected, finished, serverDone;
    private int stepIndex, stepTicks;
    private ServerPlayer player;
    private Pig pig;
    /** Client probe requests: the server waits until the client clears the name. */
    private volatile String clientProbe;
    private int chargeProbeTicks;
    private float fovBefore;
    /** Integrated clients overwrite server rotation every tick, so both sides apply the wanted view. */
    private volatile float wantYaw, wantPitch = 12;

    private double manaBefore;
    private long chargeRecoveryDeadline;
    private record Step(String name, BooleanSupplier body) {}

    public SpellSmokeClient() {
        NeoForge.EVENT_BUS.addListener(this::clientTick);
        NeoForge.EVENT_BUS.addListener(this::serverTick);
        buildSteps();
    }

    // ------------------------------------------------------------------ steps (server thread)

    private void step(String name, BooleanSupplier body) { steps.add(new Step(name, body)); }

    /** A step that runs once. */
    private void once(String name, Runnable body) { step(name, () -> { body.run(); return true; }); }

    private void waitTicks(int ticks) { step("wait " + ticks, () -> stepTicks >= ticks); }

    private void probe(String name) {
        step("probe " + name, () -> {
            if (stepTicks == 0) clientProbe = name;
            return clientProbe == null;
        });
    }

    private void buildSteps() {
        once("setup", () -> {
            ServerLevel level = player.serverLevel();
            player.teleportTo(0.5, -60, 0.5);
            look(0);
            pig = EntityType.PIG.create(level);
            pig.setNoAi(true);
            pig.moveTo(0.5, -60, 5.5, 180, 0);
            pig.getAttribute(Attributes.MAX_HEALTH).setBaseValue(200);
            pig.setHealth(200);
            level.addFreshEntity(pig);
            Mana.set(player, Mana.max(player));
            // Player casts need learned spells (2026-10-23); teach every registered spell for these tests.
            com.xxttcrystal.cube_tale_magic_lib.registry.Spells.REGISTRY.keySet().forEach(id ->
                    com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge.learn(player, id,
                            com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge.LearnSource.API));
        });
        waitTicks(5);

        // Targeted update checks: avoid the unrelated full spell-pipeline regression by default.
        if (Boolean.getBoolean("ctml.spellChargesOnly")) {
            buildChargeSteps();
            once("done", () -> serverDone = true);
            return;
        }

        // ---- instant + generic checks
        once("instant fire bolt", () -> {
            float health = pig.getHealth();
            CastResult result = SpellCaster.cast(player, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.FIRE_BOLT, CastSource.PLAYER);
            check("instant cast succeeds", result.succeeded(), result.failureReason());
            check("instant resolved once", com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.count("fire_bolt:resolve") == 1, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG);
            check("instant damaged locked pig", pig.getHealth() < health, pig.getHealth());
            close("instant spent mana at resolve", Mana.get(player), 90, 0.01);
            check("instant cooldown applied", SpellCaster.cooldown(player, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.FIRE_BOLT) == 40,
                    SpellCaster.cooldown(player, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.FIRE_BOLT));
            check("instant end COMPLETED", com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG.contains("fire_bolt:end:COMPLETED"), com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG);
            fail("cooldown blocks recast", SpellCaster.cast(player, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.FIRE_BOLT, CastSource.PLAYER), CastFailure.ON_COOLDOWN);
            check("command source ignores cooldown", SpellCaster.cast(player, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.FIRE_BOLT, CastSource.COMMAND).succeeded(), "");
            close("command source spends no mana", Mana.get(player), 90, 0.01);
        });
        probe("cooldown_synced");
        once("failures", () -> {
            SpellCaster.clearCooldowns(player);
            Mana.set(player, 5);
            fail("not enough mana", SpellCaster.cast(player, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.FIRE_BOLT, CastSource.PLAYER), CastFailure.NOT_ENOUGH_MANA);
            Mana.set(player, Mana.max(player));
            look(180);
            fail("looking away finds no target", SpellCaster.cast(player, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.FIRE_BOLT, CastSource.PLAYER), CastFailure.NO_TARGET);
            look(0);
            pig.teleportTo(0.5, -60, 30.5);
            fail("explicit far target out of range", SpellCaster.cast(player, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.FIRE_BOLT, CastSource.PLAYER,
                    SpellTarget.EntityTarget.of(pig)), CastFailure.TARGET_OUT_OF_RANGE);
            pig.teleportTo(0.5, -60, 5.5);
            check("failed casts leave no active cast", !SpellCaster.isCasting(player), "");
        });
        waitTicks(2);

        // ---- chant release
        once("thunder start", () -> {
            com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG.clear();
            CastResult result = SpellCaster.cast(player, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.THUNDER, CastSource.PLAYER);
            check("chant cast starts", result.succeeded(), result.failureReason());
            check("chant is active", SpellCaster.isCasting(player), "");
            check("chant applies -50% movement slow",
                    player.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(SpellPipeline.CHANT_SLOW_ID) != null, "");
            close("chant spends no mana before resolve", Mana.get(player), 100, 0.01);
            fail("second cast while chanting", SpellCaster.cast(player, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.FIRE_BOLT, CastSource.PLAYER), CastFailure.ALREADY_CASTING);
        });
        waitTicks(4);
        probe("chant_marker_indicator");
        step("thunder resolves", () -> com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG.contains("thunder_strike:end:COMPLETED") || stepTicks > 40);
        once("thunder checks", () -> {
            check("chant resolved after chant ticks", com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.count("thunder_strike:resolve") == 1, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG);
            close("chant spent mana", Mana.get(player), 85, 0.2);
            check("chant slow removed", player.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(SpellPipeline.CHANT_SLOW_ID) == null, "");
            SpellCaster.clearCooldowns(player);
            Mana.set(player, Mana.max(player));
            com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG.clear();
            SpellCaster.cast(player, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.THUNDER, CastSource.PLAYER);
        });
        waitTicks(3);
        once("damage interrupt", () -> {
            player.hurt(player.damageSources().generic(), 1);
            check("damage interrupts chant", com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG.contains("thunder_strike:end:INTERRUPTED_DAMAGE"), com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG);
            check("interrupt does not resolve", com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.count("thunder_strike:resolve") == 0, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG);
            close("interrupt refunds nothing because nothing was spent", Mana.get(player), 100, 0.3);
            check("interrupt applies no cooldown", SpellCaster.cooldown(player, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.THUNDER) == 0, "");
            player.setHealth(player.getMaxHealth());
            com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG.clear();
            SpellCaster.cast(player, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.THUNDER, CastSource.PLAYER);
        });
        waitTicks(25); // vanilla hurt cooldown must pass so the next hurt is not absorbed
        once("target lock lost", () -> {
            com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG.clear();
            SpellCaster.cancel(player);
            SpellCaster.clearCooldowns(player);
            SpellCaster.cast(player, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.THUNDER, CastSource.PLAYER);
            pig.teleportTo(0.5, -60, 40.5);
        });
        waitTicks(2);
        once("lock checks", () -> {
            check("lost lock interrupts", com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG.contains("thunder_strike:end:INTERRUPTED_TARGET"), com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG);
            pig.teleportTo(0.5, -60, 5.5);
            com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG.clear();
            Mana.set(player, Mana.max(player));
            SpellCaster.cast(player, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.EARTH_SPIKE, CastSource.PLAYER);
        });

        // ---- charge hold
        waitTicks(5);
        once("early release", () -> {
            SpellCaster.release(player);
            check("early release below min charge", com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG.contains("earth_spike:end:RELEASED_EARLY"), com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG);
            close("early release spends nothing", Mana.get(player), 100, 0.5);
            com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG.clear();
            SpellCaster.cast(player, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.EARTH_SPIKE, CastSource.PLAYER);
        });
        waitTicks(20);
        probe("charge_line_indicator");
        once("charged release", () -> {
            SpellCaster.release(player);
            String resolve = com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG.stream().filter(e -> e.startsWith("earth_spike:resolve")).findFirst().orElse("");
            evidence.put("chargeResolve", resolve);
            double charge = resolve.isEmpty() ? -1 : Double.parseDouble(resolve.substring(resolve.lastIndexOf(':') + 1));
            check("charge ratio proportional to hold", charge > 0.45 && charge < 0.75, charge);
            check("charged release completes", com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG.contains("earth_spike:end:COMPLETED"), com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG);
            com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG.clear();
            Mana.set(player, Mana.max(player));
            SpellCaster.cast(player, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.WATER_STREAM, CastSource.PLAYER);
        });

        // ---- continuous channel
        waitTicks(35);
        probe("channel_cone_indicator");
        once("channel checks", () -> {
            long resolves = com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.count("water_stream:resolve");
            evidence.put("channelResolvesAfter35", resolves);
            check("channel resolves every interval", resolves == 4 || resolves == 5, resolves);
            close("channel spends per resolve", Mana.get(player), 100 - 5 * resolves + 35 * 0.1, 1.5);
            player.teleportTo(player.getX() + 2, player.getY(), player.getZ());
        });
        waitTicks(1);
        once("move interrupt", () -> {
            check("moving interrupts channel", com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG.contains("water_stream:end:INTERRUPTED_MOVEMENT"), com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG);
            check("interrupted channel that resolved still cools down", SpellCaster.cooldown(player, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.WATER_STREAM) > 0, "");
            player.teleportTo(0.5, -60, 0.5);
            SpellCaster.clearCooldowns(player);
            com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG.clear();
            Mana.set(player, 7);
            SpellCaster.cast(player, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.WATER_STREAM, CastSource.PLAYER);
        });
        waitTicks(15);
        once("mana interrupt", () -> {
            check("empty mana interrupts channel", com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG.contains("water_stream:end:INTERRUPTED_MANA"), com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG);
            SpellCaster.clearCooldowns(player);
            Mana.set(player, Mana.max(player));
            com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG.clear();
        });

        // ---- chain list
        once("chain head", () -> {
            CastResult result = SpellCaster.castChain(player, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.COMBO, CastSource.PLAYER);
            check("chain head casts", result.succeeded(), result.failureReason());
            var status = SpellCaster.chainStatus(player);
            check("chain waits at manual node 1", status.isPresent() && status.get().node() == 1 && !status.get().casting(), status);
            check("chain head cooldown deferred", SpellCaster.cooldown(player, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LINK_A) == 0, "");
            check("segment spells skip own cooldown", SpellCaster.cooldown(player, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LINK_A) == 0, "");
        });
        probe("chain_window_synced");
        waitTicks(5);
        once("chain manual", () -> {
            CastResult result = SpellCaster.castChain(player, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.COMBO, CastSource.PLAYER);
            check("manual recast advances", result.succeeded() && com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.count("link_b:resolve") == 1, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG);
        });
        step("auto segment", () -> com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.count("link_c:resolve") >= 1 || stepTicks > 30);
        once("loop back", () -> {
            var status = SpellCaster.chainStatus(player);
            check("auto segment fired and loop returns to node 1", status.isPresent() && status.get().node() == 1, status);
            SpellCaster.castChain(player, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.COMBO, CastSource.PLAYER);
        });
        step("auto segment 2", () -> SpellCaster.chainStatus(player).isEmpty() || stepTicks > 30);
        once("chain end", () -> {
            check("segment limit closes chain", SpellCaster.chainStatus(player).isEmpty(), com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG);
            check("shared chain data accumulates", com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG.contains("link_c:resolve:5:4"), com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG);
            check("chain cooldown applied once at end", SpellCaster.chainCooldown(player, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.COMBO) > 90,
                    SpellCaster.chainCooldown(player, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.COMBO));
            check("chain head spell cooled with chain", SpellCaster.cooldown(player, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LINK_A) > 90, "");
            fail("chain on cooldown", SpellCaster.castChain(player, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.COMBO, CastSource.PLAYER), CastFailure.ON_COOLDOWN);
            SpellCaster.clearCooldowns(player);
            com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG.clear();
            SpellCaster.castChain(player, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.COMBO, CastSource.PLAYER);
        });
        waitTicks(45);
        once("chain timeout", () -> {
            check("manual window times out", SpellCaster.chainStatus(player).isEmpty(), "");
            check("timed-out chain still cools down", SpellCaster.chainCooldown(player, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.COMBO) > 0, "");
        });

        // ---- same-ID chain from the spell bar: minimum interval, upfront mana, instant indicator flash
        once("rush head", () -> {
            SpellCaster.clearCooldowns(player);
            com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG.clear();
            Mana.set(player, Mana.max(player));
            com.xxttcrystal.cube_tale_magic_lib.spell.SpellSlots.set(player, 0, java.util.Optional.of(com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.RUSH.getId()));
            com.xxttcrystal.cube_tale_magic_lib.spell.SpellSlots.select(player, 0);
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND,
                    new net.minecraft.world.item.ItemStack(com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpellsMod.FOCUS.get()));
            manaBefore = Mana.get(player);
            var result = com.xxttcrystal.cube_tale_magic_lib.spell.cast.CastInput.cast(player,
                    com.xxttcrystal.cube_tale_magic_lib.spell.cast.CastInput.Trigger.FOCUS);
            check("spell bar casts the same-ID chain", result != null && result.succeeded()
                    && SpellCaster.chainStatus(player).map(c -> c.chain().value() == com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.RUSH_CHAIN.get()).orElse(false),
                    result == null ? "null" : result.failureReason());
            close("chain head pays its cost", manaBefore - Mana.get(player), 4, 1e-6);
            var early = com.xxttcrystal.cube_tale_magic_lib.spell.cast.CastInput.cast(player,
                    com.xxttcrystal.cube_tale_magic_lib.spell.cast.CastInput.Trigger.FOCUS);
            check("recast inside the minimum interval refused", early != null
                    && early.failureReason().filter(CastFailure.CHAIN_TOO_EARLY::equals).isPresent(), early == null ? "null" : early.failureReason());
            check("refused early recast keeps the chain waiting", SpellCaster.chainStatus(player).map(c -> c.node() == 1).orElse(false),
                    SpellCaster.chainStatus(player));
        });
        probe("rush_flash");
        waitTicks(3);
        once("rush second", () -> {
            manaBefore = Mana.get(player);
            var result = com.xxttcrystal.cube_tale_magic_lib.spell.cast.CastInput.cast(player,
                    com.xxttcrystal.cube_tale_magic_lib.spell.cast.CastInput.Trigger.FOCUS);
            check("recast after the minimum interval advances", result != null && result.succeeded()
                    && com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.count("rush:resolve") == 2, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG);
            close("later segments of an upfront chain cost nothing", manaBefore - Mana.get(player), 0, 1e-6);
        });
        waitTicks(12);
        once("rush timeout", () -> {
            check("rush window closes after 10 ticks", SpellCaster.chainStatus(player).isEmpty(), SpellCaster.chainStatus(player));
            check("rush chain cooldown applied", SpellCaster.chainCooldown(player, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.RUSH_CHAIN) > 40, "");
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY);
            SpellCaster.clearCooldowns(player);
            var tag = SpellCasterData.SERIALIZER.write(player.getData(SpellAttachments.CASTER), player.registryAccess());
            check("caster data still writes", tag != null, "");
        });

        // ---- persistence and mob caster
        once("persistence", () -> {
            SpellCaster.setCooldown(player, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.THUNDER, 600);
            SpellCasterData data = player.getData(SpellAttachments.CASTER);
            var provider = player.registryAccess();
            CompoundTag written = SpellCasterData.SERIALIZER.write(data, provider);
            CompoundTag reread = SpellCasterData.SERIALIZER.write(SpellCasterData.SERIALIZER.read(player, written, provider), provider);
            check("caster data round-trips", written.equals(reread) && written.getCompound("spell_cooldowns").size() > 0, written);
        });
        once("mob caster", () -> {
            Pig caster = EntityType.PIG.create(player.serverLevel());
            caster.setNoAi(true);
            caster.moveTo(3.5, -60, 5.5, 0, 0);
            player.serverLevel().addFreshEntity(caster);
            com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG.clear();
            CastResult result = SpellCaster.cast(caster, com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.THUNDER, CastSource.MOB, SpellTarget.EntityTarget.of(pig));
            check("mob can cast with explicit target", result.succeeded(), result.failureReason());
            caster.kill();
            check("death ends cast", com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG.contains("thunder_strike:end:DEATH"), com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG);
        });
        once("debug environment", () -> {
            var commands = player.server.getCommands();
            var source = player.createCommandSourceStack().withPermission(4).withSuppressedOutput();
            commands.performPrefixedCommand(source, "ctml mana set 37.5");
            close("debug command sets mana", Mana.get(player), 37.5, 1e-6);
            commands.performPrefixedCommand(source, "ctml attr spell_power 2");
            close("debug command sets attribute", com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes.value(player, "spell_power"), 2, 1e-9);
            commands.performPrefixedCommand(source, "ctml reset");
            close("debug reset restores defaults", com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes.value(player, "spell_power"), 1, 1e-9);
            player.getInventory().clearContent();
            commands.performPrefixedCommand(source, "ctml wand");
            var wand = player.getInventory().getItem(player.getInventory().selected);
            check("debug wand given", wand.is(com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpellsMod.WAND.get()), wand);
            check("debug spells registered", com.xxttcrystal.cube_tale_magic_lib.registry.Spells.REGISTRY.containsKey(
                    com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.ARCANE_NOVA.getId()), "");
            check("arcane nova has no primary element", com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.ARCANE_NOVA.get()
                    .properties().primaryElementKey().isEmpty(), "");
            com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG.clear();
            // Entry 0 in registry order is the first debug spell (arcane_nova); the wand casts it like a player would.
            wand.use(player.level(), player, net.minecraft.world.InteractionHand.MAIN_HAND);
            check("debug wand casts selected spell", SpellCaster.isCasting(player)
                    || !com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG.isEmpty(), com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.LOG);
            SpellCaster.cancel(player);
        });
        buildChargeSteps();
        once("done", () -> serverDone = true);
    }

    private void buildChargeSteps() {
        once("stored charge immediate cases", () -> SpellChargeSmoke.runImmediate(player, this::check));
        once("stored charges first layer", () -> {
            Mana.set(player, Mana.max(player));
            SpellCaster.clearCooldowns(player);
            var ids = List.of(DebugChargeSpells.ORB.getId(), DebugChargeSpells.CHANT.getId(), DebugChargeSpells.HOLD.getId(),
                    DebugChargeSpells.CHANNEL.getId(), DebugChargeSpells.CHAIN_HEAD.getId());
            for (int i = 0; i < ids.size(); i++)
                com.xxttcrystal.cube_tale_magic_lib.spell.SpellSlots.set(player, i, java.util.Optional.of(ids.get(i)));
            com.xxttcrystal.cube_tale_magic_lib.spell.SpellSlots.select(player, 0);
            player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY);
            check("stocked charge spell casts", SpellCaster.cast(player, DebugChargeSpells.ORB, CastSource.PLAYER).succeeded(), "");
            var status = SpellCaster.charges(player, DebugChargeSpells.ORB);
            chargeRecoveryDeadline = player.level().getGameTime() + status.rechargeRemaining();
        });
        probe("stored_charges_stocked");
        step("stored charges interval finishes", () -> SpellCaster.cooldown(player, DebugChargeSpells.ORB) == 0);
        once("stored charges second layer", () -> {
            check("spare layer usable while recharge runs", SpellCaster.charges(player, DebugChargeSpells.ORB).rechargeRemaining() > 0
                    && SpellCaster.cast(player, DebugChargeSpells.ORB, CastSource.PLAYER).succeeded(), "");
            var status = SpellCaster.charges(player, DebugChargeSpells.ORB);
            check("second cast keeps first recovery deadline", status.current() == 1
                    && player.level().getGameTime() + status.rechargeRemaining() == chargeRecoveryDeadline, status);
        });
        step("stored charges second interval finishes", () -> SpellCaster.cooldown(player, DebugChargeSpells.ORB) == 0);
        once("stored charges exhausted", () -> {
            SpellCaster.cast(player, DebugChargeSpells.ORB, CastSource.PLAYER);
            var status = SpellCaster.charges(player, DebugChargeSpells.ORB);
            check("third cast exhausts layers without restarting recovery", status.current() == 0
                    && player.level().getGameTime() + status.rechargeRemaining() == chargeRecoveryDeadline, status);
            check("empty spell blocked until next layer recovers", SpellCaster.cooldown(player, DebugChargeSpells.ORB) == status.rechargeRemaining(), status);
            fail("empty charge spell cannot cast", SpellCaster.cast(player, DebugChargeSpells.ORB, CastSource.PLAYER), CastFailure.ON_COOLDOWN);
        });
        probe("stored_charges_empty");
        step("stored charges first recovery", () -> SpellCaster.charges(player, DebugChargeSpells.ORB).current() > 0);
        once("stored charges first recovery checks", () -> {
            var status = SpellCaster.charges(player, DebugChargeSpells.ORB);
            check("one recovery tick grants only one layer", status.current() == 1 && status.rechargeRemaining() > 50, status);
            check("recovered layer immediately usable", SpellCaster.cooldown(player, DebugChargeSpells.ORB) == 0, "");
        });
        step("stored charges refill completely", () -> SpellCaster.charges(player, DebugChargeSpells.ORB).current() == 3);
        once("stored charge full recovery checks", () -> {
            var status = SpellCaster.charges(player, DebugChargeSpells.ORB);
            check("sequential background recovery stops at maximum", status.current() == 3 && status.rechargeRemaining() == 0
                    && SpellCaster.cooldown(player, DebugChargeSpells.ORB) == 0, status);
            DebugSpells.LOG.clear();
            SpellCaster.cast(player, DebugChargeSpells.CHANT, CastSource.PLAYER);
        });
        step("stored charge chant resolves", () -> !SpellCaster.isCasting(player));
        once("stored charge chant checks", () -> {
            check("successful chant consumes one layer on resolve", DebugSpells.count("stored_chant:resolve") == 1
                    && SpellCaster.charges(player, DebugChargeSpells.CHANT).current() == 1, DebugSpells.LOG);
            check("chant uses interval instead of full cooldown", SpellCaster.cooldown(player, DebugChargeSpells.CHANT) <= 6, "");
            SpellCaster.cast(player, DebugChargeSpells.HOLD, CastSource.PLAYER);
        });
        waitTicks(7);
        once("stored charge held release", () -> {
            SpellCaster.release(player);
            check("held spell consumes one stored layer after valid release", SpellCaster.charges(player, DebugChargeSpells.HOLD).current() == 1
                    && SpellCaster.cooldown(player, DebugChargeSpells.HOLD) == 6, SpellCaster.charges(player, DebugChargeSpells.HOLD));
            DebugSpells.LOG.clear();
            SpellCaster.cast(player, DebugChargeSpells.CHANNEL, CastSource.PLAYER);
        });
        step("stored charge channel resolves repeatedly", () -> DebugSpells.count("stored_channel:resolve") >= 3);
        once("stored charge channel checks", () -> {
            check("channel spends one layer for all resolves", SpellCaster.charges(player, DebugChargeSpells.CHANNEL).current() == 2,
                    SpellCaster.charges(player, DebugChargeSpells.CHANNEL));
            SpellCaster.release(player);
            check("channel interval starts at first resolve and is not restarted at end", SpellCaster.cooldown(player, DebugChargeSpells.CHANNEL) == 0, "");
            SpellCaster.clearCooldowns(player);
            DebugSpells.LOG.clear();
            SpellCaster.castChain(player, DebugChargeSpells.COMBO, CastSource.PLAYER);
            var status = SpellCaster.charges(player, DebugChargeSpells.CHAIN_HEAD);
            check("charged chain spends one head layer at first resolve", status.current() == 1 && status.rechargeTotal() == 100
                    && SpellCaster.chainStatus(player).isPresent(), status);
            check("charged chain starts interval at first resolve", status.intervalRemaining() == 6
                    && SpellCaster.chainCooldown(player, DebugChargeSpells.COMBO) == 6, status);
            chargeRecoveryDeadline = player.level().getGameTime() + status.rechargeRemaining();
            // Reload a waiting chain: chargeConsumed must survive, or the second segment spends another head layer.
            var serialized = SpellCasterData.SERIALIZER.write(player.getData(SpellAttachments.CASTER), player.registryAccess());
            player.setData(SpellAttachments.CASTER, SpellCasterData.SERIALIZER.read(player, serialized, player.registryAccess()));
        });
        waitTicks(2);
        once("stored charge chain second segment", () -> {
            var result = SpellCaster.castChain(player, DebugChargeSpells.COMBO, CastSource.PLAYER);
            var status = SpellCaster.charges(player, DebugChargeSpells.CHAIN_HEAD);
            check("resumed charged chain advances without spending a second layer", result.succeeded() && status.current() == 1
                    && SpellCaster.chainStatus(player).isEmpty(), status);
            check("chain override recovery timer survives later segment and reload", player.level().getGameTime() + status.rechargeRemaining()
                    == chargeRecoveryDeadline && status.rechargeTotal() == 100, status);
            check("charged chain completion does not restart interval", status.intervalRemaining() < 6
                    && SpellCaster.cooldown(player, DebugChargeSpells.CHAIN_HEAD) == status.intervalRemaining()
                    && SpellCaster.chainCooldown(player, DebugChargeSpells.COMBO) == status.intervalRemaining(), status);
        });
        waitTicks(7);
        once("stored charge chain timeout setup", () -> {
            SpellCaster.castChain(player, DebugChargeSpells.COMBO, CastSource.PLAYER);
            check("remaining layer can start a second chain during recharge", SpellCaster.chainStatus(player).isPresent()
                    && SpellCaster.charges(player, DebugChargeSpells.CHAIN_HEAD).current() == 0, "");
        });
        waitTicks(10);
        once("stored charge chain timeout checks", () -> {
            var status = SpellCaster.charges(player, DebugChargeSpells.CHAIN_HEAD);
            check("charged chain timeout ends chain and keeps shared recharge deadline", SpellCaster.chainStatus(player).isEmpty()
                    && player.level().getGameTime() + status.rechargeRemaining() == chargeRecoveryDeadline, status);
            check("empty charged head blocks both direct and chain casts", SpellCaster.cast(player, DebugChargeSpells.CHAIN_HEAD, CastSource.API).failureReason()
                    .filter(CastFailure.ON_COOLDOWN::equals).isPresent() && SpellCaster.castChain(player, DebugChargeSpells.COMBO, CastSource.API).failureReason()
                    .filter(CastFailure.ON_COOLDOWN::equals).isPresent(), "");
            SpellCaster.clearCooldowns(player);
        });
    }

    private void look(float yaw) {
        wantYaw = yaw;
        player.setYRot(yaw);
        player.setYHeadRot(yaw);
        player.setXRot(wantPitch);
    }

    private void serverTick(ServerTickEvent.Post event) {
        if (!connected || serverDone || event.getServer().getPlayerList().getPlayers().isEmpty()) return;
        player = event.getServer().getPlayerList().getPlayers().getFirst();
        if (player.tickCount < 60) return;
        try {
            Step current = steps.get(stepIndex);
            if (current.body().getAsBoolean()) {
                stepIndex++;
                stepTicks = 0;
            } else {
                stepTicks++;
                if (stepTicks > 400) throw new AssertionError("step stuck: " + current.name());
            }
        } catch (Throwable error) {
            record("server step " + stepIndex + " " + steps.get(stepIndex).name(), false, error.toString());
            LogUtils.getLogger().error("Spell smoke server failure", error);
            serverDone = true;
        }
    }

    // ------------------------------------------------------------------ client thread

    private void clientTick(ClientTickEvent.Post event) {
        if (finished) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (System.nanoTime() > deadline) throw new AssertionError("timeout at step " + stepIndex);
            if (!requested && mc.getOverlay() == null && mc.screen != null && (mc.screen instanceof TitleScreen
                    || mc.screen.getClass().getSimpleName().equals("AccessibilityOnboardingScreen"))) {
                requested = true;
                mc.options.pauseOnLostFocus = false;
                mc.options.onboardAccessibility = false;
                mc.options.hideGui = false;
                mc.options.save();
                mc.createWorldOpenFlows().createFreshLevel(worldName,
                        new LevelSettings(worldName, GameType.SURVIVAL, false, Difficulty.PEACEFUL, false,
                                new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(11L, false, false),
                        a -> a.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                                .value().createWorldDimensions(), new TitleScreen());
            }
            if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null || mc.screen != null) return;
            connected = true;
            mc.player.setYRot(wantYaw);
            mc.player.setYHeadRot(wantYaw);
            mc.player.setXRot(wantPitch);
            if (stepIndex == 0) fovBefore = mc.player.getFieldOfViewModifier();
            String probe = clientProbe;
            if (probe != null) {
                // Let a few frames render after charge sync before capturing the actual HUD framebuffer.
                if (probe.startsWith("stored_charges_") && ++chargeProbeTicks < 6) return;
                runProbe(mc, probe);
                clientProbe = null;
                chargeProbeTicks = 0;
            }
            if (serverDone) finish(mc);
        } catch (Throwable error) {
            record("client fatal", false, error.toString());
            finish(mc);
        }
    }

    private void runProbe(Minecraft mc, String probe) throws Exception {
        long time = mc.level.getGameTime();
        switch (probe) {
            case "stored_charges_stocked" -> {
                var view = ClientSpellState.charges(DebugChargeSpells.ORB.getId());
                check("client receives stocked charges and running recovery", view.isPresent() && view.get().currentAt(time) == 2
                        && view.get().max() == 3 && view.get().remainingAt(time) > 0 && view.get().total() == 60, view);
                check("client defaults untouched charged spells to full", ClientSpellState.charges(DebugChargeSpells.CHANT.getId())
                        .map(v -> v.currentAt(time) == 2 && v.max() == 2).orElse(false), "");
                shot(mc, "spell-stored-charges-stocked-client.png");
            }
            case "stored_charges_empty" -> {
                var view = ClientSpellState.charges(DebugChargeSpells.ORB.getId());
                check("client receives exhausted charge count", view.isPresent() && view.get().currentAt(time) == 0
                        && view.get().remainingAt(time) > 0, view);
                check("empty client spell shows recovery as unavailable", ClientSpellState.cooldown(DebugChargeSpells.ORB.getId())
                        .map(v -> v.remainingAt(time) > 0).orElse(false), "");
                shot(mc, "spell-stored-charges-empty-client.png");
            }
            case "cooldown_synced" -> {
                var view = ClientSpellState.cooldown(com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.FIRE_BOLT.getId());
                check("client receives cooldown", view.isPresent() && view.get().total() == 40 && view.get().remainingAt(time) > 20, view);
            }
            case "chant_marker_indicator" -> {
                var marker = ClientSpellState.marker(mc.player);
                check("client chant marker present", marker.isPresent() && marker.get().spell() == com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.THUNDER.get(), marker);
                check("marker carries locked entity target", marker.isPresent()
                        && marker.get().target() instanceof SpellTarget.EntityTarget, marker);
                check("client sees chant slow modifier", mc.player.getAttribute(Attributes.MOVEMENT_SPEED)
                        .getModifier(SpellPipeline.CHANT_SLOW_ID) != null, "");
                float fov = mc.player.getFieldOfViewModifier();
                evidence.put("fovBefore", fovBefore);
                evidence.put("fovChanting", fov);
                check("chant slow leaves FOV unchanged", Math.abs(fov - fovBefore) < 1e-3, fov + " vs " + fovBefore);
                shot(mc, "spell-chant-circle-client.png");
            }
            case "charge_line_indicator" -> shot(mc, "spell-charge-line-client.png");
            case "channel_cone_indicator" -> shot(mc, "spell-channel-cone-client.png");
            case "chain_window_synced" -> {
                var chain = ClientSpellState.chain();
                check("client receives chain window", chain.isPresent() && chain.get().node() == 1 && chain.get().remaining() > 30, chain);
                shot(mc, "spell-chain-window-client.png");
            }
            case "rush_flash" -> {
                var flashes = ClientSpellState.flashes();
                check("instant spell indicator flashes on the client", flashes.stream()
                        .anyMatch(f -> f.spell() == com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.RUSH.get() && f.entityId() == mc.player.getId()), flashes);
                check("instant spell has no chant marker", ClientSpellState.marker(mc.player).isEmpty(), "");
                shot(mc, "spell-instant-flash-client.png");
            }
            default -> throw new IllegalStateException(probe);
        }
    }

    // ------------------------------------------------------------------ reporting

    private void fail(String name, CastResult result, CastFailure expected) {
        check(name, result.failureReason().filter(expected::equals).isPresent(), result.failureReason());
    }

    private void close(String name, double actual, double expected, double tolerance) {
        check(name, Math.abs(actual - expected) <= tolerance, actual + " expected " + expected);
    }

    private void check(String name, boolean ok, Object detail) { record(name, ok, String.valueOf(detail)); }

    private synchronized void record(String name, boolean ok, String detail) {
        var entry = new LinkedHashMap<String, Object>();
        entry.put("name", name);
        entry.put("status", ok ? "passed" : "failed");
        if (!ok) entry.put("detail", detail);
        checks.add(entry);
        LogUtils.getLogger().info("Spell smoke {}: {} {}", ok ? "PASS" : "FAIL", name, ok ? "" : detail);
    }

    private static void shot(Minecraft mc, String file) throws Exception {
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(mc.gameDirectory.toPath().resolve(file));
        }
    }

    private void finish(Minecraft mc) {
        if (finished) return;
        finished = true;
        var report = new LinkedHashMap<String, Object>();
        boolean passed;
        synchronized (this) {
            passed = !checks.isEmpty() && checks.stream().allMatch(c -> c.get("status").equals("passed"))
                    && stepIndex >= steps.size();
            report.put("status", passed ? "passed" : "failed");
            report.put("completedAt", Instant.now().toString());
            report.put("stepsCompleted", stepIndex + "/" + steps.size());
            report.put("checks", new ArrayList<>(checks));
        }
        report.put("evidence", evidence);
        try (var w = Files.newBufferedWriter(mc.gameDirectory.toPath().resolve("spell-smoke-report.json"), StandardCharsets.UTF_8)) {
            new GsonBuilder().setPrettyPrinting().create().toJson(report, w);
        } catch (Exception e) {
            LogUtils.getLogger().error("spell report", e);
        }
        if (mc.level != null) mc.level.disconnect();
        mc.disconnect();
        mc.stop();
    }
}
