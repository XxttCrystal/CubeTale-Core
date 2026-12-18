package com.xxttcrystal.cube_tale_magic_lib.smoke;

import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import com.xxttcrystal.cube_tale_magic_lib.combat.display.DamageNumberStyle;
import com.xxttcrystal.cube_tale_magic_lib.client.damage.DamageNumberClientConfig;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Dedicated development run: all render entries originate from real living-entity damage packets. */
public final class DamageNumberSmokeClient {
    private final List<Map<String, Object>> checks = new ArrayList<>();
    private final List<String> failures = new ArrayList<>();
    private final Map<String, Object> evidence = new LinkedHashMap<>();
    private final String worldName = "damage-number-smoke-" + Instant.now().toEpochMilli() + "-" + UUID.randomUUID();
    private final long deadline = System.nanoTime() + 240_000_000_000L;
    private volatile DamageNumberSmokeSuite suite;
    private volatile boolean connected;
    private volatile int request;
    private volatile int rendererCap = 128;
    private long frames;
    private long phaseFrame;
    private long phaseTime;
    private int phase;
    private int maxLifetime = 80;
    private final Map<UUID, List<Entry>> trajectories = new LinkedHashMap<>();
    private boolean capturedDescent;
    private boolean requestedWorld;
    private volatile boolean finished;
    private volatile String serverFailure;
    private Snapshot visibilityBaseline;
    private long burstReceivedBaseline;
    private Method debugMethod;
    private int observedServerStage = -1;
    private long stageFrame;
    private long stageTime;

    public DamageNumberSmokeClient() {
        NeoForge.EVENT_BUS.addListener(this::clientTick);
        NeoForge.EVENT_BUS.addListener(this::serverTick);
        NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Post event) -> frames++);
    }

    private void serverTick(ServerTickEvent.Post event) {
        if (!connected || finished || event.getServer().isDedicatedServer()
                || event.getServer().getPlayerList().getPlayers().isEmpty()) return;
        ServerPlayer player = event.getServer().getPlayerList().getPlayers().getFirst();
        if (player.tickCount < 85) return;
        try {
            if (suite == null) suite = new DamageNumberSmokeSuite(player.serverLevel(), player, this::test);
            suite.tick(request, rendererCap);
        } catch (Throwable error) {
            synchronized (failures) { failures.add("server controller: " + error); }
            LogUtils.getLogger().error("Damage-number server smoke failed", error);
            serverFailure = error.toString();
            request = 4;
            if (suite != null) suite.close();
        }
    }

    private void clientTick(ClientTickEvent.Post event) {
        if (finished) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (System.nanoTime() > deadline) throw new AssertionError("Damage-number smoke timed out at phase " + phase);
            if (!requestedWorld && mc.getOverlay() == null && mc.screen != null
                    && (mc.screen instanceof TitleScreen
                    || mc.screen.getClass().getSimpleName().equals("AccessibilityOnboardingScreen"))) {
                requestedWorld = true;
                mc.options.pauseOnLostFocus = false;
                mc.options.onboardAccessibility = false;
                mc.options.hideGui = false;
                mc.options.renderDistance().set(3);
                mc.options.simulationDistance().set(5);
                mc.options.save();
                mc.createWorldOpenFlows().createFreshLevel(worldName,
                        new LevelSettings(worldName, GameType.SURVIVAL, false, Difficulty.NORMAL, true,
                                new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(71524931L, false, false),
                        access -> access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                                .value().createWorldDimensions(), new TitleScreen());
            }
            if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null) return;
            connected = true;
            if (serverFailure != null) throw new AssertionError("Server fixture failure: " + serverFailure);
            mc.player.setYRot(0);
            mc.player.setYHeadRot(0);
            mc.player.setXRot(0);
            if (suite == null || mc.screen != null || mc.getOverlay() != null) return;
            if (observedServerStage != suite.stage) {
                observedServerStage = suite.stage;
                stageFrame = frames;
                stageTime = mc.level.getGameTime();
            }
            Snapshot snapshot = snapshot();
            rendererCap = snapshot.cap();
            if ((phase == 1 && suite.stage == 2) || phase == 2) {
                for (Entry entry : snapshot.entries()) {
                    List<Entry> path = trajectories.computeIfAbsent(entry.target(), ignored -> new ArrayList<>());
                    if (path.isEmpty() || path.getLast().age() != entry.age()) path.add(entry);
                }
                if (!capturedDescent && phase == 2 && snapshot.entries().stream()
                        .anyMatch(e -> e.age() >= 21 && e.position().y < e.origin().y)) {
                    capture(mc, "damage-number-descent-client.png");
                    capturedDescent = true;
                }
            }
            if (phase == 0) {
                if (suite.initial.stream().allMatch(expected -> mc.level.getEntity(expected.id()) != null)) {
                    request = 1;
                    next(mc, 1);
                }
            } else if (phase == 1 && suite.stage == 2) {
                long expected = suite.initial.stream().filter(DamageNumberSmokeSuite.Expected::displayed).count();
                if (snapshot.entries().size() < expected && mc.level.getGameTime() - stageTime < 12) return;
                if (frames - stageFrame < 4 || mc.level.getGameTime() - stageTime < 2) return;
                initialChecks(mc, snapshot);
                capture(mc, "damage-number-styles-client.png");
                test("client_real_framebuffer_contains_live_number_frame", () -> {
                    require(!snapshot.entries().isEmpty(), "No live entries at screenshot");
                    require(snapshot.rendered() > 0, "Renderer never drew a number");
                    require(Files.isRegularFile(mc.gameDirectory.toPath().resolve("damage-number-styles-client.png")), "Screenshot absent");
                });
                maxLifetime = snapshot.entries().stream().mapToInt(Entry::lifetime).max().orElse(80);
                evidence.put("styleFrameEntries", entriesEvidence(snapshot));
                evidence.put("rendererCap", snapshot.cap());
                next(mc, 2);
            } else if (phase == 2 && elapsed(mc) >= maxLifetime + 6) {
                test("client_real_numbers_expire_after_lifetime", () -> require(snapshot.entries().isEmpty(), "Expired entries remain"));
                trajectoryChecks();
                visibilityBaseline = snapshot;
                request = 2;
                next(mc, 3);
            } else if (phase == 3 && suite.stage == 4) {
                if (mc.level.getGameTime() - stageTime < 3 || frames - stageFrame < 4) return;
                test("client_visible_target_still_renders", () -> require(snapshot.rendered() > visibilityBaseline.rendered(), "Visible mob number not rendered"));
                test("client_occluded_target_is_filtered", () -> require(snapshot.occluded() > visibilityBaseline.occluded(), "Wall-occluded number not filtered"));
                test("client_invisible_target_is_filtered", () -> {
                    var target = suite.visibility.stream().filter(e -> e.name().equals("invisible")).findFirst().orElseThrow();
                    require(mc.level.getEntity(target.id()) != null && mc.level.getEntity(target.id()).isInvisible(), "Invisible fixture was not synchronized");
                    require(snapshot.invisible() > visibilityBaseline.invisible(), "Invisible target number not filtered");
                    require(snapshot.entries().stream().noneMatch(e -> e.target().equals(target.uuid())), "Invisible target still has a number");
                });
                test("client_offscreen_target_is_filtered", () -> require(snapshot.offscreen() > visibilityBaseline.offscreen(), "Behind-camera target number not filtered"));
                evidence.put("visibilityCounterDelta", Map.of(
                        "rendered", snapshot.rendered() - visibilityBaseline.rendered(),
                        "occluded", snapshot.occluded() - visibilityBaseline.occluded(),
                        "invisible", snapshot.invisible() - visibilityBaseline.invisible(),
                        "offscreen", snapshot.offscreen() - visibilityBaseline.offscreen()));
                capture(mc, "damage-number-visibility-client.png");
                maxLifetime = snapshot.entries().stream().mapToInt(Entry::lifetime).max().orElse(80);
                next(mc, 4);
            } else if (phase == 4 && elapsed(mc) >= maxLifetime + 6) {
                test("client_filtered_numbers_also_expire", () -> require(snapshot.entries().isEmpty(), "Filtered entry lifetime leaked"));
                burstReceivedBaseline = snapshot.received();
                request = 3;
                next(mc, 5);
            } else if (phase == 5 && suite.stage == 6) {
                if (snapshot.received() - burstReceivedBaseline < suite.burstCount && elapsed(mc) < 30) return;
                test("client_burst_all_live_packets_received", () -> require(snapshot.received() - burstReceivedBaseline >= suite.burstCount, "Missing actual-damage burst packets"));
                test("client_bounded_number_cap_under_live_damage_burst", () -> {
                    require(snapshot.cap() > 0 && snapshot.cap() <= 2048, "Unbounded configured cap");
                    require(snapshot.entries().size() == snapshot.cap(), "Cap was not saturated by actual damage: " + snapshot.entries().size());
                    require(snapshot.entries().stream().allMatch(e -> e.target().equals(suite.burst.uuid())), "Unexpected old entries survived");
                });
                evidence.put("burstPackets", suite.burstCount);
                evidence.put("burstActiveEntries", snapshot.entries().size());
                maxLifetime = snapshot.entries().stream().mapToInt(Entry::lifetime).max().orElse(80);
                next(mc, 6);
            } else if (phase == 6 && elapsed(mc) >= maxLifetime + 6) {
                test("client_saturated_burst_fully_expires", () -> require(snapshot.entries().isEmpty(), "Burst entries leaked after expiry"));
                request = 4;
                next(mc, 7);
            } else if (phase == 7 && suite.stage == 7) {
                finish(mc);
            }
        } catch (Throwable error) {
            synchronized (failures) { failures.add("client controller: " + error); }
            LogUtils.getLogger().error("Damage-number client smoke failed", error);
            finish(mc);
        }
    }

    private void initialChecks(Minecraft mc, Snapshot snapshot) {
        for (DamageNumberSmokeSuite.Expected expected : suite.initial) {
            var matches = snapshot.entries().stream().filter(entry -> entry.target().equals(expected.uuid())).toList();
            test("client_live_" + expected.name(), () -> {
                if (!expected.displayed()) {
                    require(matches.isEmpty(), "Zero/canceled/excluded damage created a display entry");
                    return;
                }
                require(matches.size() == 1, "Expected one notification, got " + matches.size());
                Entry entry = matches.getFirst();
                require(entry.style() == expected.style(), "Wrong branch style: " + entry.style());
                close(entry.amount(), expected.amount(), "Final damage packet amount");
                require(entry.infinity() == expected.infinity(), "Wrong infinity decision");
                require((entry.color() & 0xFFFFFF) == expected.style().rgb(), "Wrong displayed color");
                if (expected.infinity()) require(entry.text().contains("\u221e"), "Forced number lacks infinity text");
                else {
                    require(!entry.text().contains("\u221e"), "Ordinary damage became infinity");
                    String rounded = new java.math.BigDecimal(Float.toString(expected.amount()))
                            .setScale(1, java.math.RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
                    require(entry.text().equals(rounded), "Displayed text does not match final damage: " + entry.text());
                }
            });
        }
        test("client_thirteen_live_styles_and_colors", () -> {
            var styles = new HashSet<DamageNumberStyle>();
            var colors = new HashSet<Integer>();
            snapshot.entries().forEach(entry -> { styles.add(entry.style()); colors.add(entry.color() & 0xFFFFFF); });
            require(styles.size() == 13 && colors.size() == 13, "Expected thirteen live style/color choices");
        });
        test("client_head_anchor_randomized_motion_and_finite_lifetime", () -> {
            var velocities = new HashSet<Vec3>();
            for (Entry entry : snapshot.entries()) {
                var expectation = suite.initial.stream().filter(e -> e.uuid().equals(entry.target())).findFirst().orElseThrow();
                var entity = mc.level.getEntity(expectation.id());
                require(entity != null, "Target vanished before anchor check");
                Vec3 head = new Vec3(entity.getX(), entity.getBoundingBox().maxY + .25, entity.getZ());
                require(entry.origin().distanceToSqr(head) < 1, "Number not anchored near target head: " + entry.origin());
                require(finite(entry.position()) && finite(entry.velocity()), "Non-finite motion");
                require(entry.velocity().lengthSqr() > .0000001, "Stationary number");
                require(entry.age() >= 0 && entry.age() < entry.lifetime() && entry.lifetime() <= 200, "Invalid bounded lifetime");
                velocities.add(entry.velocity());
            }
            require(velocities.size() > 10, "Number motion is not randomized");
            require(snapshot.entries().stream().anyMatch(e -> e.position().distanceToSqr(e.origin()) > .0001), "Numbers never advanced from their heads");
        });
    }

    private void trajectoryChecks() {
        test("client_live_numbers_rise_then_fall_under_gravity", () -> {
            require(trajectories.size() >= 13, "Missing live trajectories");
            for (List<Entry> path : trajectories.values()) {
                require(path.stream().anyMatch(e -> e.velocity().y > 0), "No upward launch");
                require(path.stream().anyMatch(e -> e.velocity().y < 0), "No downward motion");
                double rise = path.stream().mapToDouble(e -> e.position().y - e.origin().y).max().orElseThrow();
                require(rise > .1, "No measurable apex");
                for (int i = 1; i < path.size(); i++)
                    require(path.get(i).velocity().y < path.get(i - 1).velocity().y, "Vertical velocity did not decrease under gravity");
            }
        });
        test("client_live_numbers_expire_near_mirrored_apex_below_origin", () -> {
            for (List<Entry> path : trajectories.values()) {
                Entry last = path.getLast();
                require(last.age() >= last.lifetime() - 2, "Did not observe the final descent ticks");
                double rise = path.stream().mapToDouble(e -> e.position().y - e.origin().y).max().orElseThrow();
                double drop = last.origin().y - last.position().y;
                // Last visible sample precedes expiry by one tick; permit that tick's downward travel.
                require(drop > 0 && Math.abs(drop - rise) <= Math.abs(last.velocity().y) * 2.1,
                        "Expiry did not approach the mirrored apex: rise=" + rise + ", drop=" + drop);
            }
        });
        evidence.put("trajectorySamples", trajectories.values().stream().map(path -> {
            Entry first = path.getFirst(), last = path.getLast();
            return Map.of("target", first.target().toString(), "samples", path.size(),
                    "maximumRise", path.stream().mapToDouble(e -> e.position().y - e.origin().y).max().orElseThrow(),
                    "lastDrop", last.origin().y - last.position().y, "lastAge", last.age());
        }).toList());
    }

    /** Only reads immutable renderer diagnostics; no packet or render entry is ever injected by smoke code. */
    private Snapshot snapshot() throws ReflectiveOperationException {
        if (debugMethod == null) debugMethod = Class.forName(
                "com.xxttcrystal.cube_tale_magic_lib.client.damage.DamageNumberParticles").getMethod("debugCounters");
        Object source = debugMethod.invoke(null);
        var entries = new ArrayList<Entry>();
        List<?> live = (List<?>) debugMethod.getDeclaringClass().getMethod("snapshots").invoke(null);
        for (Object entry : live) entries.add(new Entry(
                (UUID) value(entry, "targetUuid"), (Vec3) value(entry, "origin"), (Vec3) value(entry, "position"),
                (Vec3) value(entry, "velocity"), ((Number) value(entry, "amount")).floatValue(),
                (DamageNumberStyle) value(entry, "style"), (Boolean) value(entry, "infinity"),
                ((Number) value(entry, "ageTicks")).intValue(), ((Number) value(entry, "lifetimeTicks")).intValue(),
                (String) value(entry, "text"), ((Number) value(entry, "rgb")).intValue()));
        return new Snapshot(List.copyOf(entries), number(source, "received"), number(source, "accepted"),
                number(source, "rendered"), number(source, "occluded"), number(source, "invisible"),
                number(source, "offscreen"), DamageNumberClientConfig.maximumActive());
    }

    private static Object value(Object object, String name) throws ReflectiveOperationException {
        return object.getClass().getMethod(name).invoke(object);
    }
    private static long number(Object object, String name) throws ReflectiveOperationException {
        return ((Number) value(object, name)).longValue();
    }
    private record Entry(UUID target, Vec3 origin, Vec3 position, Vec3 velocity, float amount,
                         DamageNumberStyle style, boolean infinity, int age, int lifetime, String text, int color) {}
    private record Snapshot(List<Entry> entries, long received, long accepted, long rendered,
                            long occluded, long invisible, long offscreen, int cap) {}

    private static boolean finite(Vec3 vector) {
        return Double.isFinite(vector.x) && Double.isFinite(vector.y) && Double.isFinite(vector.z);
    }
    private static List<Map<String, Object>> entriesEvidence(Snapshot snapshot) {
        return snapshot.entries().stream().map(entry -> {
            var result = new LinkedHashMap<String, Object>();
            result.put("target", entry.target().toString()); result.put("style", entry.style().name());
            result.put("amount", entry.amount()); result.put("text", entry.text());
            result.put("color", String.format("#%06X", entry.color() & 0xFFFFFF));
            result.put("age", entry.age()); result.put("lifetime", entry.lifetime());
            result.put("origin", List.of(entry.origin().x, entry.origin().y, entry.origin().z));
            result.put("velocity", List.of(entry.velocity().x, entry.velocity().y, entry.velocity().z));
            return (Map<String, Object>) result;
        }).toList();
    }
    private void next(Minecraft mc, int phase) { this.phase = phase; phaseTime = mc.level.getGameTime(); phaseFrame = frames; }
    private long elapsed(Minecraft mc) { return mc.level.getGameTime() - phaseTime; }

    private void capture(Minecraft mc, String filename) throws Exception {
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(mc.gameDirectory.toPath().resolve(filename));
        }
    }
    private synchronized void test(String name, Runnable task) {
        var result = new LinkedHashMap<String, Object>();
        result.put("name", name);
        try {
            task.run(); result.put("status", "passed");
            LogUtils.getLogger().info("Damage-number smoke PASS: {}", name);
        } catch (Throwable error) {
            result.put("status", "failed"); result.put("error", error.toString());
            synchronized (failures) { failures.add(name + ": " + error); }
            LogUtils.getLogger().error("Damage-number smoke FAIL: {}", name, error);
        }
        checks.add(result);
    }
    private void finish(Minecraft mc) {
        if (finished) return;
        finished = true;
        var report = new LinkedHashMap<String, Object>();
        report.put("status", failures.isEmpty() && phase == 7 ? "passed" : "failed");
        report.put("completedAt", Instant.now().toString()); report.put("worldName", worldName);
        report.put("checkCount", checks.size()); report.put("checks", checks); report.put("failures", failures);
        report.put("evidence", evidence);
        report.put("source", "Live integrated-world hostile-mob hurt -> actual Post event -> packet -> renderer");
        try (var writer = Files.newBufferedWriter(mc.gameDirectory.toPath().resolve("damage-number-smoke-report.json"), StandardCharsets.UTF_8)) {
            new GsonBuilder().setPrettyPrinting().create().toJson(report, writer);
        } catch (Exception error) { LogUtils.getLogger().error("Cannot write damage-number report", error); }
        if (mc.level != null) mc.level.disconnect();
        mc.disconnect();
        mc.stop();
    }
    private static void close(double actual, double expected, String message) {
        require(Math.abs(actual - expected) < .001, message + ": expected " + expected + ", got " + actual);
    }
    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
