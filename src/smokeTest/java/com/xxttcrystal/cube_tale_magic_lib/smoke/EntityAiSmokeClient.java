package com.xxttcrystal.cube_tale_magic_lib.smoke;

import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.util.*;
import java.util.function.BooleanSupplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Focused component tests, deliberately independent of the full spell/content suites. */
public final class EntityAiSmokeClient {
    private record Step(String name, BooleanSupplier body) {}
    private final List<Step> steps = new ArrayList<>();
    private final List<Map<String,Object>> checks = new ArrayList<>();
    private final String part = System.getProperty("ctml.entityAiSmokePart", "runtime");
    private final long deadline = System.nanoTime() + 300_000_000_000L;
    private volatile boolean connected, done;
    private boolean requested, finished;
    private int index, ticks;
    private ServerPlayer player;
    private volatile String screenshot;
    private volatile float cameraYaw;
    private volatile float cameraPitch = 10;
    private volatile Runnable clientProbe;
    private final List<Runnable> drivers = new ArrayList<>();
    public EntityAiSmokeClient() {
        NeoForge.EVENT_BUS.addListener(this::clientTick);
        NeoForge.EVENT_BUS.addListener(this::serverTick);
        once("setup", () -> { player.teleportTo(0.5,-60,-5); player.setYRot(0); player.setXRot(10); });
        switch (part) {
            case "pipeline" -> EntityPipelineSmoke.install(this);
            case "relations" -> EntityRelationsSmoke.install(this);
            case "runtime" -> EntityRuntimeSmoke.install(this);
            case "combat" -> EntityCombatSmoke.install(this);
            default -> throw new IllegalArgumentException(part);
        }
        once("finish", () -> done = true);
    }
    public ServerPlayer player() { return player; }
    public int ticks() { return ticks; }
    public void camera(float yaw, float pitch) { cameraYaw = yaw; cameraPitch = pitch; }
    public void tickWith(Runnable driver) { drivers.add(driver); }
    public void step(String name, BooleanSupplier body) { steps.add(new Step(name,body)); }
    public void once(String name, Runnable body) { step(name, () -> { body.run(); return true; }); }
    public void waitTicks(int count) { step("wait " + count, () -> ticks >= count); }
    public void shot(String name) { step("screenshot", () -> { if (ticks == 0) screenshot = name; return screenshot == null; }); }
    public void client(String name, Runnable probe) { step(name, () -> { if(ticks==0) clientProbe=probe; return clientProbe==null; }); }
    public synchronized void check(String name, boolean passed, Object detail) {
        checks.add(Map.of("name", name, "status", passed ? "passed" : "failed", "detail", String.valueOf(detail)));
        LogUtils.getLogger().info("Entity AI {} {}: {}",part,passed ? "PASS" : "FAIL",name + (passed ? "" : " " + detail));
    }
    public Pig pig(double x, double z, boolean ai) {
        Pig pig = EntityType.PIG.create(player.serverLevel());
        pig.setNoAi(!ai); pig.moveTo(x,-60,z,0,0); pig.setPersistenceRequired();
        player.serverLevel().addFreshEntity(pig); return pig;
    }
    private void serverTick(ServerTickEvent.Post event) {
        if (!connected || done || event.getServer().getPlayerList().getPlayers().isEmpty()) return;
        player = event.getServer().getPlayerList().getPlayers().getFirst();
        if (player.tickCount < 60) return;
        try {
            drivers.forEach(Runnable::run);
            if (steps.get(index).body().getAsBoolean()) { index++; ticks=0; }
            else if (++ticks > 300) throw new AssertionError("stuck " + steps.get(index).name());
        } catch (Throwable e) { check("exception at " + steps.get(index).name(), false, e); LogUtils.getLogger().error("entity smoke",e); done=true; }
    }
    private void clientTick(ClientTickEvent.Post event) {
        if (finished) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (System.nanoTime() > deadline) throw new AssertionError("timeout " + index);
            if (!requested && mc.getOverlay() == null && mc.screen != null && (mc.screen instanceof TitleScreen
                    || mc.screen.getClass().getSimpleName().equals("AccessibilityOnboardingScreen"))) {
                requested=true; mc.options.pauseOnLostFocus=false; mc.options.onboardAccessibility=false; mc.options.save();
                String name="entity-ai-"+part+"-"+UUID.randomUUID();
                mc.createWorldOpenFlows().createFreshLevel(name,new LevelSettings(name,GameType.CREATIVE,false,Difficulty.PEACEFUL,false,
                        new GameRules(),WorldDataConfiguration.DEFAULT),new WorldOptions(11,false,false),
                        a -> a.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),new TitleScreen());
            }
            if (mc.level == null || mc.player == null || mc.screen != null) return;
            connected=true; mc.player.setYRot(cameraYaw); mc.player.setXRot(cameraPitch);
            if (clientProbe != null) { clientProbe.run(); clientProbe=null; }
            if (screenshot != null) { try (var image=Screenshot.takeScreenshot(mc.getMainRenderTarget())) { image.writeToFile(mc.gameDirectory.toPath().resolve(screenshot)); } screenshot=null; }
            if (done) finish(mc);
        } catch (Throwable e) { check("client exception",false,e); finish(mc); }
    }
    private void finish(Minecraft mc) {
        if (finished) return; finished=true;
        boolean passed=!checks.isEmpty() && index==steps.size() && checks.stream().allMatch(c -> c.get("status").equals("passed"));
        var report=Map.of("status",passed?"passed":"failed","part",part,"completedAt",Instant.now().toString(),"steps",index+"/"+steps.size(),"checks",checks);
        try (var writer=Files.newBufferedWriter(mc.gameDirectory.toPath().resolve("entity-ai-"+part+"-report.json"),StandardCharsets.UTF_8)) {
            new GsonBuilder().setPrettyPrinting().create().toJson(report,writer);
        } catch (Exception e) { LogUtils.getLogger().error("entity report",e); }
        if (mc.level!=null) mc.level.disconnect(); mc.disconnect(); mc.stop();
    }
}
