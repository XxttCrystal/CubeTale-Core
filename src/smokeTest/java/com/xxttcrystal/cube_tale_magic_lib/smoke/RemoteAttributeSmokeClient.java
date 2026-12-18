package com.xxttcrystal.cube_tale_magic_lib.smoke;

import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import com.xxttcrystal.cube_tale_magic_lib.api.vitality.Vitality;
import com.xxttcrystal.cube_tale_magic_lib.client.spell.ClientSpellState;
import com.xxttcrystal.cube_tale_magic_lib.debug.DebugChargeSpells;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Real remote-client observer; never reads server entity instances or server-side attachment memory. */
final class RemoteAttributeSmokeClient {
    private final List<String> checks = new ArrayList<>();
    private final List<String> failures = new ArrayList<>();
    private final long deadline = System.nanoTime() + 240_000_000_000L;
    private boolean requested;
    private boolean finished;
    private int phase;
    private int observedTicks;
    private long renderedFrames;
    private long phaseStartFrames;
    private int originalGuiScale = -1;
    private boolean compactGuiApplied;
    private final LinkedHashMap<String, Object> evidence = new LinkedHashMap<>();

    RemoteAttributeSmokeClient() {
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Post event) -> renderedFrames++);
    }

    private void tick(ClientTickEvent.Post event) {
        if (finished) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (System.nanoTime() > deadline) throw new AssertionError("Remote smoke timeout: " + mc.screen);
            if (!requested && mc.getOverlay() == null && mc.screen != null
                    && (mc.screen instanceof TitleScreen
                    || mc.screen.getClass().getSimpleName().equals("AccessibilityOnboardingScreen"))) {
                requested = true;
                originalGuiScale = mc.options.guiScale().get();
                mc.options.guiScale().set(2);
                mc.resizeDisplay();
                mc.options.hideGui = false;
                mc.options.pauseOnLostFocus = false;
                mc.options.onboardAccessibility = false;
                mc.options.renderDistance().set(2);
                mc.options.save();
                String address = "127.0.0.1:25575";
                ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(address),
                        new ServerData("Attribute smoke", address, ServerData.Type.OTHER), false, null);
            }
            if (mc.player == null || mc.level == null) return;
            AttributeSmokeSuite.require(mc.getSingleplayerServer() == null, "Remote client unexpectedly integrated");
            double marker = ModAttributes.value(mc.player, "spell_power");
            if (phase >= 1 && mc.screen instanceof DeathScreen)
                throw new AssertionError("Spurious death screen during live critical recovery or subsequent HUD phase");
            if (mc.player.tickCount % 40 == 0)
                LogUtils.getLogger().info("Remote smoke phase={} marker={} ticks={} frames={} phaseFrames={} screen={}",
                        phase, marker, observedTicks, renderedFrames, phaseStartFrames, mc.screen);
            if (phase == 0 && marker == 101 && mc.screen instanceof DeathScreen)
                throw new AssertionError("Spurious remote death screen");
            if (phase == 0 && marker == 101 && mc.screen == null && mc.getOverlay() == null) {
                // Give independently delivered entity-data and attachment packets several real frames to settle.
                if (!settled()) return;
                AttributeSmokeSuite.close(mc.player.getHealth(), 0, "Remote public health");
                AttributeSmokeSuite.close(Vitality.getLogicalHealth(mc.player), -3, "Remote synced critical debt");
                AttributeSmokeSuite.require(mc.player.isAlive() && !mc.player.isDeadOrDying(), "Remote critical player dead");
                AttributeSmokeSuite.require(!(mc.screen instanceof DeathScreen), "Spurious remote death screen");
                AttributeSmokeSuite.close(ModAttributes.value(mc.player, "critical_health"), 20, "Synced critical capacity");
                AttributeSmokeSuite.close(ModAttributes.value(mc.player, "elytra_flight"), 1, "Synced elytra flight");
                AttributeSmokeSuite.require(mc.player.mayFly(), "Creative flight eligibility absent");
                try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                    image.writeToFile(mc.gameDirectory.toPath().resolve("attribute-critical-client.png"));
                }
                checks.add("remote_synced_attributes_and_critical_debt_alive_without_death_screen");
                checks.add("remote_creative_flight_ability_without_creative_mode");
                mc.player.connection.sendCommand("ctml_smoke_ack critical");
                observedTicks = 0;
                phase = 1;
            } else if (phase == 1 && marker == 102 && mc.player.getHealth() > 0) {
                AttributeSmokeSuite.close(mc.player.getHealth(), 2, "Remote healed HP");
                AttributeSmokeSuite.close(Vitality.getLogicalHealth(mc.player), 2, "Remote cleared debt");
                checks.add("remote_healing_clears_critical_state_and_restores_ordinary_health");
                mc.player.connection.sendCommand("ctml_smoke_ack healed");
                observedTicks = 0;
                phase = 2;
            } else if (phase == 2 && marker == 103 && mc.player.getMainHandItem().is(net.minecraft.world.item.Items.SHIELD)) {
                // A predicted use canceled before a server start must not permanently break correction.
                mc.player.startUsingItem(net.minecraft.world.InteractionHand.MAIN_HAND);
                mc.player.stopUsingItem();
                // Deliberately drift prediction; only authoritative replies can keep the assertion below in range.
                AttributeSmokeSuite.set(mc.player, "charge_speed", 1);
                mc.options.keyUse.setDown(true);
                mc.gameMode.useItem(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND);
                observedTicks = 0;
                phase = 3;
            } else if (phase == 3 && ++observedTicks >= 25) {
                AttributeSmokeSuite.require(mc.player.isUsingItem(), "Predicted remote shield use stopped");
                int ticks = mc.player.getTicksUsingItem();
                AttributeSmokeSuite.require(ticks >= 6 && ticks <= 22, "Client half-speed charge progress: " + ticks);
                checks.add("remote_half_speed_authoritative_correction_after_divergent_prediction_session");
                // Keep holding until server acknowledges the charge validation via its next marker.
                mc.player.connection.sendCommand("ctml_smoke_ack charge");
                observedTicks = 0;
                phase = 4;
            } else if (phase == 4 && marker == 104 && mc.screen == null) {
                mc.options.keyUse.setDown(false);
                if (!settled()) return;
                AttributeSmokeSuite.close(mc.player.getMaxHealth(), 48, "Remote normal max HP");
                AttributeSmokeSuite.require(com.xxttcrystal.cube_tale_magic_lib.client.VitalityHud
                        .formatHealthOverflow(21.5, 24).equals("+0.8♥/12♥"), "Confirmed rounded heart-unit format");
                AttributeSmokeSuite.close(mc.player.getHealth(), 43.5, "Remote normal current HP");
                AttributeSmokeSuite.close(Vitality.getLogicalHealth(mc.player), 43.5, "Remote ordinary logical HP");
                AttributeSmokeSuite.require(!Vitality.isCritical(mc.player), "Normal HUD state is critical");
                assertSharedHudValues(mc, 45.5);
                boolean observedFastArrow = false;
                for (var entity : mc.level.entitiesForRendering()) {
                    if (entity instanceof net.minecraft.world.entity.projectile.Arrow
                            && entity.getCustomName() != null && entity.getCustomName().getString().equals("CTMLVelocitySmoke")) {
                        double speed = entity.getDeltaMovement().length();
                        AttributeSmokeSuite.require(speed > 3.9 && speed <= 6.01,
                                "Actual remote arrow vector was truncated or multiplied twice: " + speed + " at " + entity.position()
                                        + " player " + mc.player.position() + " age " + entity.tickCount);
                        observedFastArrow = true;
                        evidence.put("remoteFastArrowSpeed", speed);
                    }
                }
                AttributeSmokeSuite.require(observedFastArrow, "No actual networked fast-arrow entity");
                checks.add("remote_full_projectile_vector_exceeds_vanilla_packet_limit");
                checks.add("remote_hud_normal_synced_red_yellow_armor_and_fractional_toughness");
                capture(mc, "attribute-hud-normal-client.png");
                checks.add("remote_hud_normal_real_frame_capture");
                evidence.put("normalHud", hudValues(mc));
                mc.player.connection.sendCommand("ctml_smoke_ack hud_normal");
                observedTicks = 0;
                phase = 5;
            } else if (phase == 5 && marker == 105) {
                if (mc.screen instanceof DeathScreen) throw new AssertionError("HUD critical state opened death screen");
                if (mc.screen != null || !settled()) return;
                AttributeSmokeSuite.close(mc.player.getHealth(), 0, "HUD critical public HP");
                AttributeSmokeSuite.close(Vitality.getLogicalHealth(mc.player), -4.5, "HUD critical synced debt");
                AttributeSmokeSuite.close(Vitality.getCriticalCapacity(mc.player), 48, "HUD critical cap");
                AttributeSmokeSuite.close(Vitality.getRemainingCriticalHealth(mc.player), 43.5, "HUD critical remaining");
                AttributeSmokeSuite.close(com.xxttcrystal.cube_tale_magic_lib.client.VitalityHud.displayedHealth(mc.player), 4.5,
                        "Critical hearts show the debt magnitude");
                AttributeSmokeSuite.require(mc.player.isAlive() && !mc.player.isDeadOrDying(), "HUD critical player dead");
                assertSharedHudValues(mc, 45.5);
                checks.add("remote_hud_critical_synced_purple_remaining_and_yellow_preserved");
                capture(mc, "attribute-hud-critical-client.png");
                checks.add("remote_hud_critical_real_frame_capture");
                evidence.put("criticalHud", hudValues(mc));
                mc.player.connection.sendCommand("ctml_smoke_ack hud_critical");
                observedTicks = 0;
                phase = 6;
            } else if (phase == 6 && marker == 106) {
                if (mc.screen instanceof DeathScreen) throw new AssertionError("Extreme HUD state opened death screen");
                if (!compactGuiApplied) {
                    compactGuiApplied = true;
                    mc.options.guiScale().set(1);
                    mc.resizeDisplay();
                    observedTicks = 0;
                }
                if (mc.screen != null || !settled()) return;
                AttributeSmokeSuite.close(Vitality.getCriticalCapacity(mc.player), Integer.MAX_VALUE, "Remote extreme cap");
                AttributeSmokeSuite.close(Vitality.getLogicalHealth(mc.player), -4.5, "Remote extreme debt");
                AttributeSmokeSuite.close(Vitality.getRemainingCriticalHealth(mc.player), Integer.MAX_VALUE - 4.5, "Remote extreme remaining");
                assertSharedHudValues(mc, 1_000_000_064F);
                AttributeSmokeSuite.require(mc.player.isAlive(), "Remote extreme player dead");
                checks.add("remote_hud_extreme_synced_pools_remain_finite_and_alive");
                capture(mc, "attribute-hud-critical-extreme-compact-client.png");
                checks.add("remote_hud_extreme_compact_gui_real_frame_capture");
                evidence.put("extremeHud", hudValues(mc));
                mc.player.connection.sendCommand("ctml_smoke_ack hud_extreme");
                observedTicks = 0;
                phase = 7;
            } else if (phase == 7 && marker == 108) {
                if (mc.screen != null || !settled()) return;
                AttributeSmokeSuite.require(com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge.maxLearnedLevel(mc.player,
                        com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.FIRE_BOLT.get()) == 5
                        && com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge.level(mc.player,
                        com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.FIRE_BOLT.get()) == 2, "Remote learned/selected level mismatch");
                AttributeSmokeSuite.require(com.xxttcrystal.cube_tale_magic_lib.registry.ModItems.spellLevel(mc.player.getMainHandItem()) == 3,
                        "Remote core level mismatch");
                checks.add("remote_mastery_selected_and_item_levels_synced");
                var spellMarker = com.xxttcrystal.cube_tale_magic_lib.client.spell.ClientSpellState.marker(mc.player);
                AttributeSmokeSuite.require(spellMarker.isPresent() && spellMarker.get().spell() == com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.EARTH_SPIKE.get(),
                        "Remote chant marker missing: " + spellMarker);
                AttributeSmokeSuite.require(spellMarker.get().target()
                        instanceof com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellTarget.PositionTarget, "Remote marker target");
                AttributeSmokeSuite.require(spellMarker.get().ratioAt(mc.level.getGameTime(), 0) > 0, "Remote chant progress");
                var cooldown = com.xxttcrystal.cube_tale_magic_lib.client.spell.ClientSpellState.cooldown(com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells.FIRE_BOLT.getId());
                AttributeSmokeSuite.require(cooldown.isPresent() && cooldown.get().total() == 400, "Remote cooldown: " + cooldown);
                AttributeSmokeSuite.require(mc.player.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MOVEMENT_SPEED)
                        .getModifier(com.xxttcrystal.cube_tale_magic_lib.spell.SpellPipeline.CHANT_SLOW_ID) != null, "Remote chant slow");
                checks.add("remote_spell_marker_cooldown_and_chant_slow_synced");
                mc.player.connection.sendCommand("ctml_smoke_ack spell");
                observedTicks = 0;
                phase = 8;
            } else if (phase == 8 && marker == 109) {
                if (mc.options.guiScale().get() != 2) {
                    mc.options.guiScale().set(2);
                    mc.resizeDisplay();
                    observedTicks = 0;
                }
                if (mc.screen != null || !settled()) return;
                if (com.xxttcrystal.cube_tale_magic_lib.client.spell.ClientSpellState.marker(mc.player).isPresent())
                    throw new AssertionError("Remote chant marker not cleared after release");
                checks.add("remote_spell_marker_cleared_after_release");
                var charge = ClientSpellState.charges(DebugChargeSpells.ORB.getId()).orElseThrow();
                long now = mc.level.getGameTime();
                AttributeSmokeSuite.require(charge.currentAt(now) == 2 && charge.max() == 3
                                && charge.total() == 60 && charge.remainingAt(now) > 0 && charge.remainingAt(now) <= 60,
                        "Remote stored layer/recovery mismatch: " + charge + " at " + now);
                AttributeSmokeSuite.require(charge.intervalRemainingAt(now) == 0
                                && ClientSpellState.cooldown(DebugChargeSpells.ORB.getId()).isEmpty(),
                        "Remote stored spell blocked after its short interval");
                AttributeSmokeSuite.require(com.xxttcrystal.cube_tale_magic_lib.spell.SpellSlots.get(mc.player)
                                .spell(0).filter(DebugChargeSpells.ORB.getId()::equals).isPresent(),
                        "Remote stored spell missing from HUD slot");
                checks.add("remote_stored_spell_missing_layer_and_background_recovery_synced");
                capture(mc, "spell-charges-missing-remote-client.png");
                checks.add("remote_stored_spell_missing_layer_hud_real_frame_capture");
                evidence.put("storedSpellMissing", charge.toString());
                mc.player.connection.sendCommand("ctml_smoke_ack stored_missing");
                observedTicks = 0;
                phase = 9;
            } else if (phase == 9 && marker == 110) {
                if (mc.screen != null || !settled()) return;
                var charge = ClientSpellState.charges(DebugChargeSpells.ORB.getId()).orElseThrow();
                long now = mc.level.getGameTime();
                AttributeSmokeSuite.require(charge.currentAt(now) == 3 && charge.max() == 3
                                && charge.remainingAt(now) == 0 && charge.intervalRemainingAt(now) == 0,
                        "Remote stored layers did not recover: " + charge + " at " + now);
                AttributeSmokeSuite.require(ClientSpellState.cooldown(DebugChargeSpells.ORB.getId()).isEmpty(),
                        "Remote recovered stored spell still blocked");
                checks.add("remote_stored_spell_full_recovery_synced_over_tcp");
                capture(mc, "spell-charges-full-remote-client.png");
                checks.add("remote_stored_spell_recovered_hud_real_frame_capture");
                evidence.put("storedSpellRecovered", charge.toString());
                mc.player.connection.sendCommand("ctml_smoke_ack stored_recovered");
                phase = 10;
            } else if (phase == 10 && marker == 107) {
                finish(mc);
            }
        } catch (Throwable error) {
            failures.add(error.toString());
            LogUtils.getLogger().error("Remote attribute smoke failed", error);
            finish(mc);
        }
    }

    private boolean settled() {
        if (observedTicks == 0) phaseStartFrames = renderedFrames;
        return ++observedTicks >= 12 && renderedFrames - phaseStartFrames >= 8;
    }

    private void assertSharedHudValues(Minecraft mc, double absorption) {
        AttributeSmokeSuite.close(mc.player.getAbsorptionAmount(), absorption, "Remote HUD yellow HP");
        AttributeSmokeSuite.close(mc.player.getArmorValue(), 30, "Remote HUD armor points");
        AttributeSmokeSuite.close(mc.player.getAttributeValue(Attributes.ARMOR_TOUGHNESS), 12.5, "Remote HUD toughness points");
    }

    private static LinkedHashMap<String, Object> hudValues(Minecraft mc) {
        var values = new LinkedHashMap<String, Object>();
        values.put("maxHealthHp", mc.player.getMaxHealth());
        values.put("ordinaryHealthHp", mc.player.getHealth());
        values.put("logicalHealthHp", Vitality.getLogicalHealth(mc.player));
        values.put("criticalCapacityHp", Vitality.getCriticalCapacity(mc.player));
        values.put("criticalRemainingHp", Vitality.getRemainingCriticalHealth(mc.player));
        values.put("yellowHealthHp", mc.player.getAbsorptionAmount());
        values.put("armorPoints", mc.player.getArmorValue());
        values.put("toughnessPoints", mc.player.getAttributeValue(Attributes.ARMOR_TOUGHNESS));
        values.put("guiWidth", mc.getWindow().getGuiScaledWidth());
        values.put("guiHeight", mc.getWindow().getGuiScaledHeight());
        values.put("guiScaleOption", mc.options.guiScale().get());
        return values;
    }

    private static void capture(Minecraft mc, String filename) throws Exception {
        var path = mc.gameDirectory.toPath().resolve(filename);
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) { image.writeToFile(path); }
        AttributeSmokeSuite.require(Files.size(path) > 0, "Empty actual-frame screenshot: " + filename);
    }

    private void finish(Minecraft mc) {
        finished = true;
        mc.options.keyUse.setDown(false);
        if (originalGuiScale >= 0) {
            mc.options.guiScale().set(originalGuiScale);
            mc.resizeDisplay();
        }
        var report = new LinkedHashMap<String, Object>();
        report.put("status", failures.isEmpty() && phase == 10 ? "passed" : "failed");
        report.put("completedAt", Instant.now().toString());
        report.put("checks", checks);
        report.put("checkCount", checks.size());
        report.put("evidence", evidence);
        report.put("failures", failures);
        report.put("connection", "TCP 127.0.0.1:25575 to a separate dedicated server JVM");
        try (var writer = Files.newBufferedWriter(mc.gameDirectory.toPath().resolve("attribute-remote-report.json"),
                StandardCharsets.UTF_8)) {
            new GsonBuilder().setPrettyPrinting().create().toJson(report, writer);
        } catch (Exception error) {
            LogUtils.getLogger().error("Could not write remote smoke report", error);
        }
        if (mc.level != null) mc.level.disconnect();
        mc.disconnect();
        mc.stop();
    }
}
