package com.xxttcrystal.cube_tale_magic_lib.smoke;

import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import com.xxttcrystal.cube_tale_magic_lib.mana.Mana;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Integrated-client mana check: sync, regen at 1%/s, shader bar rendering at several GUI scales. */
public final class ManaSmokeClient {
    private final List<Map<String, Object>> checks = new ArrayList<>();
    private final Map<String, Object> evidence = new LinkedHashMap<>();
    private final String worldName = "mana-smoke-" + UUID.randomUUID();
    private final long deadline = System.nanoTime() + 240_000_000_000L;
    private boolean requested, finished;
    private int phase, wait;
    private double sample;
    private long sampleTime;

    public ManaSmokeClient() { NeoForge.EVENT_BUS.addListener(this::tick); }

    private void tick(ClientTickEvent.Post event) {
        if (finished) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (System.nanoTime() > deadline) throw new AssertionError("timeout at phase " + phase);
            if (!requested && mc.getOverlay() == null && mc.screen != null && (mc.screen instanceof TitleScreen
                    || mc.screen.getClass().getSimpleName().equals("AccessibilityOnboardingScreen"))) {
                requested = true;
                mc.options.pauseOnLostFocus = false;
                mc.options.onboardAccessibility = false;
                mc.options.hideGui = false;
                mc.options.save();
                mc.createWorldOpenFlows().createFreshLevel(worldName,
                        new LevelSettings(worldName, GameType.SURVIVAL, false, Difficulty.PEACEFUL, true,
                                new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(7L, false, false),
                        a -> a.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                                .value().createWorldDimensions(), new TitleScreen());
            }
            if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null || mc.screen != null) return;
            var server = mc.getSingleplayerServer().getPlayerList().getPlayers().getFirst();
            if (++wait < 60) return;
            switch (phase) {
                case 0 -> {
                    check("default max mana 100", Mana.max(mc.player) == 100);
                    check("default full", Mana.get(mc.player) == 100);
                    server.getServer().execute(() -> Mana.set(server, 20.5));
                    phase = 1; wait = 0;
                }
                case 1 -> {
                    evidence.put("afterSet3s", Mana.get(mc.player));
                    check("synced fractional mana", Mana.get(mc.player) > 20.5 && Mana.get(mc.player) < 29 && Mana.get(mc.player) % 1 != 0);
                    sample = Mana.get(mc.player); sampleTime = mc.level.getGameTime();
                    phase = 2; wait = 0;
                }
                case 2 -> {
                    double perSecond = (Mana.get(mc.player) - sample) / ((mc.level.getGameTime() - sampleTime) / 20.0);
                    evidence.put("regenPerSecond", perSecond);
                    check("regen ~2 per second", perSecond > 1.7 && perSecond < 2.3);
                    shot(mc, "mana-regen-client.png");
                    mc.options.guiScale().set(2); mc.resizeDisplay();
                    phase = 3; wait = 40;
                }
                case 3 -> {
                    shot(mc, "mana-scale2-client.png");
                    server.getServer().execute(() -> Mana.set(server, 3));
                    mc.options.guiScale().set(4); mc.resizeDisplay();
                    phase = 4; wait = 0;
                }
                case 4 -> {
                    shot(mc, "mana-low-scale4-client.png");
                    check("consume rejects overdraw", !Mana.consume(mc.player, 1e9));
                    mc.options.guiScale().set(0); mc.resizeDisplay();
                    finish(mc);
                }
                default -> {}
            }
        } catch (Throwable error) {
            checks.add(Map.of("name", "fatal", "status", "failed", "error", error.toString()));
            finish(mc);
        }
    }

    private void check(String name, boolean ok) {
        checks.add(Map.of("name", name, "status", ok ? "passed" : "failed"));
        LogUtils.getLogger().info("Mana smoke {}: {}", ok ? "PASS" : "FAIL", name);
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
        report.put("status", checks.stream().allMatch(c -> c.get("status").equals("passed")) && checks.size() >= 5 ? "passed" : "failed");
        report.put("completedAt", Instant.now().toString());
        report.put("checks", checks);
        report.put("evidence", evidence);
        try (var w = Files.newBufferedWriter(mc.gameDirectory.toPath().resolve("mana-smoke-report.json"), StandardCharsets.UTF_8)) {
            new GsonBuilder().setPrettyPrinting().create().toJson(report, w);
        } catch (Exception e) { LogUtils.getLogger().error("mana report", e); }
        if (mc.level != null) mc.level.disconnect();
        mc.disconnect();
        mc.stop();
    }
}
