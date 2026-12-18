package com.xxttcrystal.cube_tale_magic_lib.smoke;

import com.electronwill.nightconfig.core.file.CommentedFileConfig;
import com.google.gson.GsonBuilder;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastSource;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.Spell;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCaster;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellTarget;
import com.xxttcrystal.cube_tale_magic_lib.client.spell.ClientSpellState;
import com.xxttcrystal.cube_tale_magic_lib.client.spell.SpellClientConfig;
import com.xxttcrystal.cube_tale_magic_lib.client.spell.SpellKeys;
import com.xxttcrystal.cube_tale_magic_lib.client.spell.SpellPreviewClient;
import com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpellsMod;
import com.xxttcrystal.cube_tale_magic_lib.mana.Mana;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import com.xxttcrystal.cube_tale_magic_lib.spell.SpellNetwork;
import com.xxttcrystal.cube_tale_magic_lib.spell.SpellSlots;
import com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.lwjgl.glfw.GLFW;

import static com.xxttcrystal.cube_tale_magic_lib.debug.DebugIndicatorSpells.*;

/** Focused indicator checks only. Does not cast any damaging, projectile, or content spell. */
public final class IndicatorSmokeClient {
    private record Step(String name, BooleanSupplier body) {}

    private final List<Step> steps = new ArrayList<>();
    private final List<Map<String, Object>> checks = new ArrayList<>();
    private final Map<String, Object> evidence = new LinkedHashMap<>();
    private final String worldName = "indicator-smoke-" + UUID.randomUUID();
    private final long deadline = System.nanoTime() + 300_000_000_000L;
    private volatile boolean connected, finished, serverDone;
    private volatile String clientProbe;
    private volatile float wantYaw, wantPitch = 12;
    private boolean requested;
    private int stepIndex, stepTicks, probeTicks;
    private ServerPlayer player;
    private Pig pig;
    private int pigId;
    private InputConstants.Key originalKey;

    public IndicatorSmokeClient() {
        NeoForge.EVENT_BUS.addListener(this::clientTick);
        NeoForge.EVENT_BUS.addListener(this::serverTick);
        buildSteps();
    }

    private void once(String name, Runnable action) { steps.add(new Step(name, () -> { action.run(); return true; })); }
    private void until(String name, BooleanSupplier condition) { steps.add(new Step(name, condition)); }
    private void probe(String name) {
        until("client " + name, () -> {
            if (stepTicks == 0) clientProbe = name;
            return clientProbe == null;
        });
    }

    private void buildSteps() {
        once("harmless fixtures", () -> {
            player.teleportTo(0.5, -60, 0.5);
            player.serverLevel().setDayTime(6000);
            player.getAttribute(ModAttributes.get("mana_regen")).setBaseValue(0);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(DebugSpellsMod.FOCUS.get()));
            for (var spell : List.of(TARGET, RECT, SELF, GROUND, CHARGED, HEAD, EXCLUSIVE_HEAD))
                SpellKnowledge.learn(player, spell.getId(), SpellKnowledge.LearnSource.API);
            // Continuations must use the paid chain, even when its internal next-node spell is not learned.
            SpellKnowledge.forget(player, NEXT.getId());
            pig = EntityType.PIG.create(player.serverLevel());
            pig.setNoAi(true);
            pig.moveTo(0.5, -60, 6.5, 180, 0);
            player.serverLevel().addFreshEntity(pig);
            pigId = pig.getId();
            Mana.set(player, Mana.max(player));
            select(TARGET);
        });
        probe("defaults_press");
        probe("enabled_repeat");
        probe("held_once_release");
        probe("repress_off");
        probe("disabled_rebind");
        probe("rebound_on");
        probe("visibility_guards");

        once("ordinary cooldown", () -> SpellCaster.setCooldown(player, TARGET, 80));
        probe("cooldown_hidden");
        once("insufficient mana", () -> { SpellCaster.clearCooldowns(player); Mana.set(player, 0); });
        probe("mana_hidden");
        once("unknown spell", () -> { Mana.set(player, 100); SpellKnowledge.forget(player, TARGET.getId()); });
        probe("unlearned_hidden");
        once("no carrier", () -> {
            SpellKnowledge.learn(player, TARGET.getId(), SpellKnowledge.LearnSource.API);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        });
        probe("carrier_hidden");
        once("no entity target", () -> {
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(DebugSpellsMod.FOCUS.get()));
            pig.teleportTo(0.5, -60, 30.5);
        });
        probe("target_hidden");
        once("target restored", () -> pig.teleportTo(0.5, -60, 6.5));
        probe("target_restored");
        once("none rectangle", () -> select(RECT));
        probe("none_rectangle");
        once("self target", () -> select(SELF));
        probe("self_target");
        once("ground ray misses", () -> { select(GROUND); wantPitch = -60; });
        probe("ground_hidden");
        once("ground ray hits", () -> wantPitch = 45);
        probe("ground_valid");

        once("stored charge interval", () -> {
            select(CHARGED);
            wantPitch = 28;
            check("harmless charged cast starts", SpellCaster.cast(player, CHARGED, CastSource.PLAYER).succeeded(), "");
        });
        probe("charge_interval_hidden");
        until("stored interval ends", () -> SpellCaster.cooldown(player, CHARGED) == 0);
        probe("charge_stock_ready");
        once("last charge spent", () -> check("last stored layer casts", SpellCaster.cast(player, CHARGED, CastSource.PLAYER).succeeded(), ""));
        probe("charge_empty_hidden");

        once("paid same-id chain", () -> {
            SpellCaster.clearCooldowns(player);
            select(HEAD);
            Mana.set(player, 20);
            check("same-id chain starts", SpellCaster.castChain(player, CHAIN, CastSource.PLAYER).succeeded(), "");
            check("head spent exactly one layer", SpellCaster.charges(player, HEAD).current() == 0, "");
            check("whole chain paid upfront", Mana.get(player) == 0, Mana.get(player));
        });
        probe("chain_too_early");
        until("manual interval reached", () -> SpellCaster.chainStatus(player).map(c -> c.remainingTicks() <= 76).orElse(false));
        probe("chain_paid_ready");
        probe("chain_boundary_projection");
        once("paid continuation", () -> {
            check("paid continuation ignores spent head charge and mana", SpellCaster.castChain(player, CHAIN, CastSource.PLAYER).succeeded(), "");
        });
        probe("chain_finished_hidden");

        once("exclusive chain", () -> {
            SpellCaster.clearCooldowns(player);
            Mana.set(player, 100);
            check("exclusive chain starts", SpellCaster.castChain(player, EXCLUSIVE, CastSource.PLAYER).succeeded(), "");
            select(RECT);
        });
        probe("exclusive_hidden");
        once("manual chain permits other spell", () -> {
            SpellCaster.cancel(player);
            SpellCaster.clearCooldowns(player);
            check("ordinary chain starts", SpellCaster.castChain(player, CHAIN, CastSource.PLAYER).succeeded(), "");
            select(RECT);
        });
        probe("manual_other_ready");
        once("different pending chain", () -> select(EXCLUSIVE_HEAD));
        probe("other_chain_hidden");

        once("low-progress personal chant", () -> {
            SpellCaster.cancel(player);
            SpellCaster.clearCooldowns(player);
            Mana.set(player, 100);
            select(TARGET);
            wantPitch = 12;
            var result = SpellCaster.cast(player, TARGET, CastSource.PLAYER, SpellTarget.EntityTarget.of(pig));
            check("indicator-only chant starts", result.succeeded(), result.failureReason());
        });
        probe("chant_full");
        probe("chant_progress_off");
        probe("chant_on_again");
        once("other caster keeps marker progress", () -> {
            SpellCaster.cancel(player);
            SpellCaster.clearCooldowns(player);
            check("other harmless caster starts", SpellCaster.cast(pig, TARGET, CastSource.COMMAND,
                    SpellTarget.EntityTarget.of(player)).succeeded(), "");
        });
        probe("other_caster_on");
        probe("other_caster_off");
        once("finish", () -> { SpellCaster.cancel(pig); serverDone = true; });
    }

    private void select(Holder<Spell> spell) {
        SpellSlots.set(player, 0, Optional.of(spell.value().id()));
        SpellSlots.select(player, 0);
    }

    private void serverTick(ServerTickEvent.Post event) {
        if (!connected || finished || serverDone || event.getServer().getPlayerList().getPlayers().isEmpty()) return;
        player = event.getServer().getPlayerList().getPlayers().getFirst();
        if (player.tickCount < 60) return;
        try {
            var step = steps.get(stepIndex);
            if (step.body().getAsBoolean()) { stepIndex++; stepTicks = 0; }
            else if (++stepTicks > 300) throw new AssertionError("step timeout " + step.name());
        } catch (Throwable error) {
            check("server controller " + stepIndex, false, error);
            LogUtils.getLogger().error("indicator server controller", error);
            serverDone = true;
        }
    }

    private void clientTick(ClientTickEvent.Post event) {
        if (finished) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (System.nanoTime() > deadline) throw new AssertionError("client timeout at step " + stepIndex);
            if (!requested && mc.getOverlay() == null && mc.screen != null && (mc.screen instanceof TitleScreen
                    || mc.screen.getClass().getSimpleName().equals("AccessibilityOnboardingScreen"))) {
                requested = true;
                mc.options.pauseOnLostFocus = false;
                mc.options.onboardAccessibility = false;
                mc.options.hideGui = false;
                mc.options.renderDistance().set(3);
                mc.options.simulationDistance().set(5);
                mc.options.save();
                mc.createWorldOpenFlows().createFreshLevel(worldName,
                        new LevelSettings(worldName, GameType.SURVIVAL, false, Difficulty.PEACEFUL, false,
                                new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(23841L, false, false),
                        a -> a.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                                .value().createWorldDimensions(), new TitleScreen());
            }
            if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null || mc.screen != null) return;
            connected = true;
            mc.player.setYRot(wantYaw);
            mc.player.setYHeadRot(wantYaw);
            mc.player.setXRot(wantPitch);
            String probe = clientProbe;
            if (probe != null && ++probeTicks >= 6 && runProbe(mc, probe)) {
                probeTicks = 0;
                clientProbe = null;
            }
            if (serverDone) finish(mc);
        } catch (Throwable error) {
            check("client controller", false, error);
            LogUtils.getLogger().error("indicator client controller", error);
            finish(mc);
        }
    }

    private boolean runProbe(Minecraft mc, String probe) throws Exception {
        long now = mc.level.getGameTime();
        switch (probe) {
            case "defaults_press" -> {
                originalKey = SpellKeys.TOGGLE_INDICATORS.getKey();
                check("first-run default disabled", !SpellClientConfig.showDefaultIndicators(), "");
                check("toggle registered in Controls", Arrays.asList(mc.options.keyMappings).contains(SpellKeys.TOGGLE_INDICATORS), "");
                check("default binding is backslash", SpellKeys.TOGGLE_INDICATORS.getDefaultKey().getValue() == GLFW.GLFW_KEY_BACKSLASH, originalKey);
                hidden("disabled default has no preview");
                KeyMapping.set(originalKey, true);
                KeyMapping.click(originalKey);
            }
            case "enabled_repeat" -> {
                check("one press enables preference", SpellClientConfig.showDefaultIndicators(), "");
                ready("enabled selected entity preview", TARGET.get());
                check("entity target is locked", SpellPreviewClient.current().map(p -> p.target() instanceof SpellTarget.EntityTarget).orElse(false), "");
                persisted(mc, true);
                shot(mc, "indicator-ready-sphere-ring.png");
                KeyMapping.click(originalKey); // GLFW_REPEAT while the same key stays held.
            }
            case "held_once_release" -> {
                check("held key repeat does not toggle again", SpellClientConfig.showDefaultIndicators(), "");
                KeyMapping.set(originalKey, false);
            }
            case "repress_off" -> {
                KeyMapping.set(originalKey, true);
                KeyMapping.click(originalKey);
            }
            case "disabled_rebind" -> {
                check("new press after release disables", !SpellClientConfig.showDefaultIndicators(), "");
                persisted(mc, false);
                hidden("disabled toggle hides preview");
                KeyMapping.set(originalKey, false);
                SpellKeys.TOGGLE_INDICATORS.setKey(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_J));
                KeyMapping.resetMapping();
                KeyMapping.click(SpellKeys.TOGGLE_INDICATORS.getKey());
            }
            case "rebound_on" -> {
                check("rebound key enables preview", SpellClientConfig.showDefaultIndicators(), SpellKeys.TOGGLE_INDICATORS.getKey());
                SpellKeys.TOGGLE_INDICATORS.setKey(originalKey);
                KeyMapping.resetMapping();
                mc.options.save();
                persisted(mc, true);
            }
            case "visibility_guards" -> {
                ready("restored key keeps ready preview", TARGET.get());
                mc.options.hideGui = true;
                hidden("F1 hides normal preview");
                mc.options.hideGui = false;
                mc.setCameraEntity(mc.level.getEntity(pigId));
                hidden("another camera hides normal preview");
                mc.setCameraEntity(mc.player);
                mc.setScreen(new Screen(Component.literal("Indicator smoke guard")) {});
                hidden("open screen hides normal preview");
                mc.setScreen(null);
                ready("visibility guards restore preview", TARGET.get());
            }
            case "cooldown_hidden" -> { hidden("cooldown hides preview"); check("live cooldown synced", ClientSpellState.cooldown(TARGET.getId()).isPresent(), ""); }
            case "mana_hidden" -> { hidden("insufficient mana hides preview"); check("live mana synced to zero", Mana.get(mc.player) == 0, Mana.get(mc.player)); }
            case "unlearned_hidden" -> { hidden("unlearned spell hides preview"); check("learning removal synced", !SpellKnowledge.knows(mc.player, TARGET.get()), ""); }
            case "carrier_hidden" -> hidden("missing casting carrier hides preview");
            case "target_hidden" -> hidden("invalid entity target hides preview");
            case "target_restored" -> ready("valid target restores preview", TARGET.get());
            case "none_rectangle" -> {
                ready("NONE target keeps caster rectangle", RECT.get());
                check("NONE preview carries NONE", SpellPreviewClient.current().map(p -> p.target() == SpellTarget.NONE).orElse(false), "");
                shot(mc, "indicator-none-full-rectangle.png");
            }
            case "self_target" -> {
                ready("SELF target has preview", SELF.get());
                check("SELF preview carries SELF", SpellPreviewClient.current().map(p -> p.target() == SpellTarget.SELF).orElse(false), "");
                shot(mc, "indicator-self-circle.png");
            }
            case "ground_hidden" -> hidden("invalid ground point hides preview");
            case "ground_valid" -> ready("valid ground point restores preview", GROUND.get());
            case "charge_interval_hidden" -> {
                hidden("cast interval hides stocked charge preview");
                check("stocked charge has interval", ClientSpellState.charges(CHARGED.getId()).map(c -> c.currentAt(now) == 1 && c.intervalRemainingAt(now) > 0).orElse(false), "");
            }
            case "charge_stock_ready" -> {
                ready("one stored layer previews during recovery", CHARGED.get());
                check("recovery still running", ClientSpellState.charges(CHARGED.getId()).map(c -> c.currentAt(now) == 1 && c.remainingAt(now) > 0).orElse(false), "");
            }
            case "charge_empty_hidden" -> {
                hidden("zero stored layers hide preview");
                check("zero live charge count synced", ClientSpellState.charges(CHARGED.getId()).map(c -> c.currentAt(now) == 0).orElse(false), "");
            }
            case "chain_too_early" -> hidden("manual chain minimum interval hides preview");
            case "chain_paid_ready" -> {
                ready("paid next node previews without head layer or mana", NEXT.get());
                check("continuation does not require node learning", !SpellKnowledge.knows(mc.player, NEXT.get()), "");
                check("continuation has zero mana and layers", Mana.get(mc.player) == 0
                        && ClientSpellState.charges(HEAD.getId()).map(c -> c.currentAt(now) == 0).orElse(false), "");
                shot(mc, "indicator-paid-next-node.png");
            }
            case "chain_boundary_projection" -> {
                // Exact inclusive boundaries use the real client mirror at a fixed received time; the live cast
                // above separately covers actual server sync and payment. No server state is changed here.
                var spent = List.of(new SpellNetwork.ChargeView(HEAD.getId(), 0, 1, 200, 200, 12, 12));
                if (probeTicks == 6) {
                    ClientSpellState.applyState(new SpellNetwork.StatePayload(List.of(), Optional.of(
                            new SpellNetwork.ChainView(CHAIN.getId(), 1, 1, 81, false)), spent));
                    hidden("one tick before minimum is hidden");
                    ClientSpellState.applyState(new SpellNetwork.StatePayload(List.of(), Optional.of(
                            new SpellNetwork.ChainView(CHAIN.getId(), 1, 1, 80, false)), spent));
                    ready("exact minimum tick is ready", NEXT.get());
                    ClientSpellState.applyState(new SpellNetwork.StatePayload(List.of(), Optional.of(
                            new SpellNetwork.ChainView(CHAIN.getId(), 1, 1, 0, false)), spent));
                    ready("exact deadline tick remains ready", NEXT.get());
                    evidence.put("boundaryProjectionReceivedAt", now);
                    return false;
                }
                hidden("tick after deadline is hidden");
            }
            case "chain_finished_hidden" -> hidden("finished chain cannot restart with exhausted head layer");
            case "exclusive_hidden" -> hidden("exclusive manual chain hides other spell preview");
            case "manual_other_ready" -> ready("ordinary manual wait allows another single preview", RECT.get());
            case "other_chain_hidden" -> hidden("pending chain hides another chain head");
            case "chant_full" -> {
                var marker = ClientSpellState.marker(mc.player).orElseThrow();
                check("personal chant marker carries locked target", marker.target() instanceof SpellTarget.EntityTarget, marker);
                check("personal marker remains low progress", marker.ratioAt(now, 0) < 0.25, marker.ratioAt(now, 0));
                hidden("personal chant suppresses duplicate normal preview");
                evidence.put("ownChantRatioAtFullScreenshot", marker.ratioAt(now, 0));
                shot(mc, "indicator-own-chant-full.png");
                SpellClientConfig.setShowDefaultIndicators(false);
            }
            case "chant_progress_off" -> {
                check("disabling does not remove active marker", ClientSpellState.marker(mc.player).isPresent(), "");
                evidence.put("ownChantRatioAtProgressScreenshot", ClientSpellState.marker(mc.player).orElseThrow().ratioAt(now, 0));
                shot(mc, "indicator-own-chant-progress.png");
                SpellClientConfig.setShowDefaultIndicators(true);
            }
            case "chant_on_again" -> {
                check("enabling again keeps same chant", ClientSpellState.marker(mc.player).isPresent(), "");
                shot(mc, "indicator-own-chant-full-again.png");
            }
            case "other_caster_on" -> {
                var entity = mc.level.getEntity(pigId);
                var marker = ClientSpellState.marker(entity).orElseThrow();
                check("other caster marker remains low progress", marker.ratioAt(now, 0) < 0.25, marker.ratioAt(now, 0));
                evidence.put("otherChantRatioWithToggle", marker.ratioAt(now, 0));
                shot(mc, "indicator-other-caster-on.png");
                SpellClientConfig.setShowDefaultIndicators(false);
            }
            case "other_caster_off" -> {
                check("other caster survives local toggle", ClientSpellState.marker(mc.level.getEntity(pigId)).isPresent(), "");
                shot(mc, "indicator-other-caster-off.png");
                SpellClientConfig.setShowDefaultIndicators(true);
                persisted(mc, true);
            }
            default -> throw new IllegalStateException(probe);
        }
        return true;
    }

    private void ready(String name, Spell spell) {
        var preview = SpellPreviewClient.current();
        check(name, preview.map(p -> p.spell() == spell).orElse(false), preview);
    }
    private void hidden(String name) { check(name, SpellPreviewClient.current().isEmpty(), SpellPreviewClient.current()); }

    private void persisted(Minecraft mc, boolean expected) throws Exception {
        var path = mc.gameDirectory.toPath().resolve("config/cube_tale_magic_lib-spell-client.toml");
        try (var reread = CommentedFileConfig.of(path)) {
            reread.load();
            check("independent file reload reads saved " + expected, Boolean.valueOf(expected).equals(reread.get("showDefaultIndicators")), path);
        }
        evidence.put("preferenceFile", path.toAbsolutePath().toString());
    }

    private static void shot(Minecraft mc, String file) throws Exception {
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(mc.gameDirectory.toPath().resolve(file));
        }
    }

    private synchronized void check(String name, boolean success, Object detail) {
        var entry = new LinkedHashMap<String, Object>();
        entry.put("name", name);
        entry.put("status", success ? "passed" : "failed");
        if (!success) entry.put("detail", String.valueOf(detail));
        checks.add(entry);
        LogUtils.getLogger().info("Indicator smoke {}: {} {}", success ? "PASS" : "FAIL", name, success ? "" : detail);
    }

    private void finish(Minecraft mc) {
        if (finished) return;
        finished = true;
        var report = new LinkedHashMap<String, Object>();
        synchronized (this) {
            report.put("status", !checks.isEmpty() && checks.stream().allMatch(c -> "passed".equals(c.get("status")))
                    && stepIndex >= steps.size() ? "passed" : "failed");
            report.put("checks", new ArrayList<>(checks));
        }
        report.put("completedAt", Instant.now().toString());
        report.put("stepsCompleted", stepIndex + "/" + steps.size());
        report.put("evidence", evidence);
        try (var writer = Files.newBufferedWriter(mc.gameDirectory.toPath().resolve("indicator-smoke-report.json"), StandardCharsets.UTF_8)) {
            new GsonBuilder().setPrettyPrinting().create().toJson(report, writer);
        } catch (Exception error) { LogUtils.getLogger().error("indicator report", error); }
        if (mc.level != null) mc.level.disconnect();
        mc.disconnect();
        mc.stop();
    }
}
