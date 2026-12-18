package com.xxttcrystal.cube_tale_magic_lib.smoke;

import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import com.xxttcrystal.cube_tale_magic_lib.api.vitality.Vitality;
import com.xxttcrystal.cube_tale_magic_lib.compat.jade.JadeVitalsData;
import com.xxttcrystal.cube_tale_magic_lib.compat.jade.client.JadeVitalsProvider;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import java.lang.reflect.Proxy;
import java.math.BigDecimal;
import java.math.RoundingMode;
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
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import snownee.jade.addon.vanilla.EntityHealthAndArmorProvider;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.ITooltip;
import snownee.jade.api.JadeIds;
import snownee.jade.api.config.IPluginConfig;
import snownee.jade.api.ui.IElement;
import snownee.jade.api.ui.IElementHelper;

/** A focused real-crosshair Jade display check; it never casts spells or runs the damage suite. */
public final class JadeTooltipSmokeClient {
    static JadeTooltipSmokeClient instance;
    private record Step(String name, BooleanSupplier body) {}
    private record Probe(String name, JadeVitalsData expected, int armor, int guiScale, boolean synthetic) {}
    private record Observed(JadeVitalsData data, String healthMessage, String toughnessMessage,
                            int healthRow, int armorRow, int toughnessRow, int healthElements,
                            List<List<String>> rows, EntityAccessor accessor) {}

    private final List<Step> steps = new ArrayList<>();
    private final List<Map<String, Object>> checks = new ArrayList<>();
    private final Map<String, Object> evidence = new LinkedHashMap<>();
    private final String worldName = "jade-tooltip-" + UUID.randomUUID();
    private final long deadline = System.nanoTime() + 300_000_000_000L;
    private volatile boolean connected, finished, serverDone;
    private volatile Probe probe;
    private volatile Observed observed;
    private boolean requested, languageSet;
    private int stepIndex, stepTicks, probeTicks;
    private ServerPlayer player;
    private Pig pig;
    private volatile int pigId;

    public JadeTooltipSmokeClient() {
        instance = this;
        NeoForge.EVENT_BUS.addListener(this::clientTick);
        NeoForge.EVENT_BUS.addListener(this::serverTick);
        buildSteps();
    }

    private void once(String name, Runnable action) {
        steps.add(new Step(name, () -> { action.run(); return true; }));
    }

    private void display(String name, int guiScale, boolean synthetic) {
        steps.add(new Step("display " + name, () -> {
            if (stepTicks == 0) probe = new Probe(name, JadeVitalsData.capture(pig), pig.getArmorValue(), guiScale, synthetic);
            return probe == null;
        }));
    }

    private void buildSteps() {
        once("harmless living fixture", () -> {
            player.teleportTo(0.5, -60, 0.5);
            player.serverLevel().setDayTime(6000);
            pig = EntityType.PIG.create(player.serverLevel());
            if (pig == null) throw new AssertionError("pig creation failed");
            pig.setNoAi(true);
            pig.setNoGravity(true);
            pig.setCustomName(Component.literal("Jade vitals"));
            pig.moveTo(0.5, -60, 3.5, 180, 0);
            pig.getAttribute(ModAttributes.get("critical_health")).setBaseValue(20);
            pig.getAttribute(ModAttributes.get("overheal")).setBaseValue(40);
            player.serverLevel().addFreshEntity(pig);
            pigId = pig.getId();
            values(200, 200, 0, 12, 12.5, 0.125);
            pig.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 6000));
            pig.heal(16);
            check("fixture combines potion and owned absorption", close(pig.getAbsorptionAmount(), 20)
                    && close(Vitality.state(pig).absorption(), 16), pig.getAbsorptionAmount() + "/" + Vitality.state(pig).absorption());
        });
        display("normal-mixed-absorption", 2, true);
        once("negative critical reserve", () -> {
            pig.setHealth(-4.5f);
            check("critical fixture retains negative logical HP", Vitality.isCritical(pig)
                    && close(Vitality.getLogicalHealth(pig), -4.5), Vitality.getLogicalHealth(pig));
        });
        display("critical-negative", 1, false);
        once("critical zero boundary", () -> pig.setHealth(0));
        display("critical-zero", 2, false);
        once("recovered low maximum", () -> values(20, 20, 0, 0, 0, 0));
        display("recovered-low-max", 1, false);
        once("toughness without armor", () -> values(40, 30, 0, 0, 12.5, 1));
        display("toughness-no-armor", 2, false);
        once("fractional values with numeric armor", () -> values(40, 12.25, 2.5, 30, 7.25, 0.12345));
        display("fractional-numeric-armor", 1, false);
        once("large values", () -> values(2000, 2000, 123.5, 40, 1000, 0.999));
        display("large-values", 2, false);
        once("finish", () -> serverDone = true);
    }

    private void values(double maximum, double health, double absorption, double armor, double toughness, double dodge) {
        pig.removeAllEffects();
        pig.setAbsorptionAmount(0);
        pig.getAttribute(Attributes.MAX_HEALTH).setBaseValue(maximum);
        pig.getAttribute(Attributes.MAX_ABSORPTION).setBaseValue(Math.max(200, absorption));
        pig.getAttribute(Attributes.ARMOR).setBaseValue(armor);
        pig.getAttribute(Attributes.ARMOR_TOUGHNESS).setBaseValue(toughness);
        pig.getAttribute(ModAttributes.get("dodge_chance")).setBaseValue(dodge);
        pig.setHealth((float) health);
        pig.setAbsorptionAmount((float) absorption);
    }

    void observe(ITooltip tooltip, EntityAccessor accessor) {
        if (accessor.getEntity().getId() != pigId || !(accessor.getEntity() instanceof LivingEntity living)) return;
        JadeVitalsData data = JadeVitalsData.read(accessor.getServerData(), living).orElse(null);
        if (data == null) return;
        int healthRow = -1, armorRow = -1, toughnessRow = -1;
        var rows = new ArrayList<List<String>>();
        for (int row = 0; row < tooltip.size(); row++) {
            var elements = new ArrayList<String>();
            for (var align : IElement.Align.VALUES) {
                for (var element : tooltip.get(row, align)) {
                    elements.add(element.getClass().getSimpleName() + ":" + element.getTag() + ":" + element.getCachedMessage());
                    if (JadeIds.MC_ENTITY_HEALTH.equals(element.getTag())) healthRow = row;
                    if (JadeIds.MC_ENTITY_ARMOR.equals(element.getTag())) armorRow = row;
                    if (JadeVitalsProvider.TOUGHNESS.equals(element.getTag())) toughnessRow = row;
                }
            }
            rows.add(elements);
        }
        observed = new Observed(data, tooltip.getMessage(JadeIds.MC_ENTITY_HEALTH),
                tooltip.getMessage(JadeVitalsProvider.TOUGHNESS), healthRow, armorRow, toughnessRow,
                tooltip.get(JadeIds.MC_ENTITY_HEALTH).size(), rows, accessor);
    }

    private void serverTick(ServerTickEvent.Post event) {
        if (!connected || finished || serverDone || event.getServer().getPlayerList().getPlayers().isEmpty()) return;
        player = event.getServer().getPlayerList().getPlayers().getFirst();
        if (player.tickCount < 60) return;
        try {
            var step = steps.get(stepIndex);
            if (step.body().getAsBoolean()) { stepIndex++; stepTicks = 0; }
            else if (++stepTicks > 400) throw new AssertionError("step timeout " + step.name());
        } catch (Throwable error) {
            check("server controller " + stepIndex, false, error);
            LogUtils.getLogger().error("Jade tooltip server controller", error);
            serverDone = true;
        }
    }

    private void clientTick(ClientTickEvent.Post event) {
        if (finished) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (System.nanoTime() > deadline) throw new AssertionError("timeout at step " + stepIndex);
            if (!languageSet && mc.getOverlay() == null && mc.screen != null) {
                languageSet = true;
                if (!mc.options.languageCode.equals("zh_cn")) {
                    mc.options.languageCode = "zh_cn";
                    mc.getLanguageManager().setSelected("zh_cn");
                    mc.reloadResourcePacks();
                    return;
                }
            }
            if (!requested && languageSet && mc.getOverlay() == null && mc.screen != null
                    && (mc.screen instanceof TitleScreen || mc.screen.getClass().getSimpleName().equals("AccessibilityOnboardingScreen"))) {
                requested = true;
                mc.options.pauseOnLostFocus = false;
                mc.options.onboardAccessibility = false;
                mc.getTutorial().setStep(TutorialSteps.NONE);
                mc.options.hideGui = false;
                mc.options.guiScale().set(2);
                mc.options.save();
                mc.createWorldOpenFlows().createFreshLevel(worldName,
                        new LevelSettings(worldName, GameType.SURVIVAL, false, Difficulty.PEACEFUL, false,
                                new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(31L, false, false),
                        a -> a.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                                .value().createWorldDimensions(), new TitleScreen());
            }
            if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null) return;
            if (!connected && mc.screen != null) return;
            connected = true;
            mc.player.setYRot(0);
            mc.player.setXRot(20);
            Probe active = probe;
            if (active != null) {
                if (probeTicks++ == 0) {
                    mc.options.guiScale().set(active.guiScale());
                    mc.resizeDisplay();
                }
                Observed current = observed;
                if (probeTicks >= 30 && current != null && same(current.data(), active.expected())) {
                    verifyDisplay(active, current);
                    if (active.synthetic()) syntheticCases(mc, current.accessor());
                    String imageFile = "jade-" + active.name() + "-gui" + active.guiScale() + ".png";
                    try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
                        image.writeToFile(mc.gameDirectory.toPath().resolve(imageFile));
                    }
                    evidence.put(active.name(), Map.of("snapshot", active.expected(), "rows", current.rows(), "screenshot", imageFile,
                            "guiScaleOption", active.guiScale(), "actualGuiScale", mc.getWindow().getGuiScale()));
                    probeTicks = 0;
                    probe = null;
                }
            }
            if (serverDone) finish(mc);
        } catch (Throwable error) {
            check("client fatal", false, error);
            LogUtils.getLogger().error("Jade tooltip smoke client", error);
            finish(mc);
        }
    }

    private void verifyDisplay(Probe probe, Observed observed) {
        JadeVitalsData data = probe.expected();
        String expectedMessage = Component.translatable("narration.cube_tale_magic_lib.jade.vitals",
                number(data.health()), number(data.maxHealth()), number(data.absorption()), number(data.dodge() * 100)).getString();
        check(probe.name() + " authoritative numeric HP/absorption/dodge", observed.healthMessage().equals(expectedMessage),
                observed.healthMessage() + " expected " + expectedMessage);
        check(probe.name() + " replaces native health exactly once", observed.healthElements() == 1 && observed.healthRow() >= 0, observed.rows());
        if (data.toughness() > 0) {
            String toughness = Component.translatable("narration.cube_tale_magic_lib.jade.toughness", number(data.toughness())).getString();
            check(probe.name() + " toughness second row", observed.toughnessRow() == observed.healthRow() + 1
                    && observed.toughnessMessage().equals(toughness), observed.rows());
        } else check(probe.name() + " zero toughness hidden", observed.toughnessRow() == -1, observed.rows());
        check(probe.name() + " preserves native armor on defense row", probe.armor() > 0
                ? observed.armorRow() == observed.healthRow() + 1 : observed.armorRow() == -1, observed.rows());
    }

    private void syntheticCases(Minecraft mc, EntityAccessor accessor) {
        check("observer received Jade public registration/config", JadeTooltipSmokePlugin.registration != null
                && JadeTooltipSmokePlugin.config != null, "");
        var registration = JadeTooltipSmokePlugin.registration;
        IPluginConfig enabled = config(true, true);
        EntityAccessor missing = registration.entityAccessor().from(accessor).serverData(new CompoundTag()).build();
        nativeFallback("missing server snapshot", missing, enabled);
        EntityAccessor disconnected = registration.entityAccessor().from(accessor).serverConnected(false).build();
        nativeFallback("disconnected Jade server", disconnected, enabled);
        CompoundTag stale = accessor.getServerData().copy();
        stale.getCompound(JadeVitalsData.KEY).putUUID("entity", UUID.randomUUID());
        nativeFallback("stale snapshot target", registration.entityAccessor().from(accessor).serverData(stale).build(), enabled);
        CompoundTag unknown = accessor.getServerData().copy();
        unknown.getCompound(JadeVitalsData.KEY).putInt("version", 999);
        nativeFallback("unknown snapshot version", registration.entityAccessor().from(accessor).serverData(unknown).build(), enabled);

        ITooltip noHealth = nativeTooltip(accessor, config(false, true));
        JadeVitalsProvider.INSTANCE.replaceVitals(noHealth, accessor, false, true);
        check("native health toggle respects independent armor toggle", noHealth.get(JadeIds.MC_ENTITY_HEALTH).isEmpty()
                && !noHealth.get(JadeIds.MC_ENTITY_ARMOR).isEmpty()
                && !noHealth.get(JadeVitalsProvider.TOUGHNESS).isEmpty(), describe(noHealth));
        ITooltip neither = nativeTooltip(accessor, config(false, false));
        JadeVitalsProvider.INSTANCE.replaceVitals(neither, accessor, false, false);
        check("both native toggles hide vitals", neither.isEmpty(), describe(neither));
        ITooltip noArmor = nativeTooltip(accessor, config(true, false));
        JadeVitalsProvider.INSTANCE.replaceVitals(noArmor, accessor, true, false);
        check("native armor toggle also hides toughness", noArmor.get(JadeIds.MC_ENTITY_ARMOR).isEmpty()
                && noArmor.get(JadeVitalsProvider.TOUGHNESS).isEmpty()
                && noArmor.get(JadeIds.MC_ENTITY_HEALTH).size() == 1, describe(noArmor));

        ArmorStand stand = new ArmorStand(mc.level, 0, -60, 0);
        CompoundTag standData = new CompoundTag();
        JadeVitalsData.capture(stand).write(standData, stand);
        EntityAccessor standAccessor = registration.entityAccessor().from(accessor).entity(stand)
                .hit(new EntityHitResult(stand)).serverData(standData).build();
        nativeFallback("armor stand remains native", standAccessor, enabled);
    }

    private void nativeFallback(String name, EntityAccessor accessor, IPluginConfig config) {
        ITooltip tooltip = nativeTooltip(accessor, config);
        String before = describe(tooltip);
        JadeVitalsProvider.INSTANCE.replaceVitals(tooltip, accessor, true, true);
        check(name + " keeps native tooltip", before.equals(describe(tooltip)), describe(tooltip));
    }

    private static ITooltip nativeTooltip(EntityAccessor accessor, IPluginConfig config) {
        ITooltip tooltip = IElementHelper.get().tooltip();
        EntityHealthAndArmorProvider.INSTANCE.appendTooltip(tooltip, accessor, config);
        return tooltip;
    }

    private static IPluginConfig config(boolean health, boolean armor) {
        return (IPluginConfig) Proxy.newProxyInstance(IPluginConfig.class.getClassLoader(), new Class<?>[] {IPluginConfig.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("get") && args.length == 1) {
                        if (JadeIds.MC_ENTITY_HEALTH.equals(args[0])) return health;
                        if (JadeIds.MC_ENTITY_ARMOR.equals(args[0])) return armor;
                    }
                    return method.invoke(JadeTooltipSmokePlugin.config, args);
                });
    }

    private static String describe(ITooltip tooltip) {
        var rows = new ArrayList<List<String>>();
        for (int row = 0; row < tooltip.size(); row++) {
            var items = new ArrayList<String>();
            for (var align : IElement.Align.VALUES)
                for (var element : tooltip.get(row, align))
                    items.add(element.getClass().getName() + ":" + element.getTag() + ":" + element.getCachedMessage());
            rows.add(items);
        }
        return rows.toString();
    }

    private static boolean same(JadeVitalsData a, JadeVitalsData b) {
        return a.critical() == b.critical() && close(a.health(), b.health()) && close(a.maxHealth(), b.maxHealth())
                && close(a.absorption(), b.absorption()) && close(a.toughness(), b.toughness()) && close(a.dodge(), b.dodge());
    }

    private static boolean close(double a, double b) { return Math.abs(a - b) < 0.0001; }
    private static String number(double value) {
        return BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    private synchronized void check(String name, boolean passed, Object detail) {
        var entry = new LinkedHashMap<String, Object>();
        entry.put("name", name);
        entry.put("status", passed ? "passed" : "failed");
        if (!passed) entry.put("detail", String.valueOf(detail));
        checks.add(entry);
        LogUtils.getLogger().info("Jade tooltip smoke {}: {} {}", passed ? "PASS" : "FAIL", name, passed ? "" : detail);
    }

    private void finish(Minecraft mc) {
        if (finished) return;
        finished = true;
        var report = new LinkedHashMap<String, Object>();
        synchronized (this) {
            report.put("status", !checks.isEmpty() && checks.stream().allMatch(c -> c.get("status").equals("passed"))
                    && stepIndex >= steps.size() ? "passed" : "failed");
            report.put("completedAt", Instant.now().toString());
            report.put("stepsCompleted", stepIndex + "/" + steps.size());
            report.put("checks", new ArrayList<>(checks));
        }
        report.put("evidence", evidence);
        try (var writer = Files.newBufferedWriter(mc.gameDirectory.toPath().resolve("jade-tooltip-smoke-report.json"), StandardCharsets.UTF_8)) {
            new GsonBuilder().setPrettyPrinting().create().toJson(report, writer);
        } catch (Exception error) {
            LogUtils.getLogger().error("Jade tooltip smoke report", error);
        }
        if (mc.level != null) mc.level.disconnect();
        mc.disconnect();
        mc.stop();
    }
}
