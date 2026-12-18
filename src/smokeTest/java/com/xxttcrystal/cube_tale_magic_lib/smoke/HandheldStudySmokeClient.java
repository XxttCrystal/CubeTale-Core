package com.xxttcrystal.cube_tale_magic_lib.smoke;

import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCaster;
import com.xxttcrystal.cube_tale_magic_lib.block.MagicMirrorBlock;
import com.xxttcrystal.cube_tale_magic_lib.client.learning.MirrorScreen;
import com.xxttcrystal.cube_tale_magic_lib.client.learning.ObservatoryScreen;
import com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells;
import com.xxttcrystal.cube_tale_magic_lib.item.ManaBraceletItem;
import com.xxttcrystal.cube_tale_magic_lib.mana.Mana;
import com.xxttcrystal.cube_tale_magic_lib.mixin.client.MinecraftUseAccessor;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModBlocks;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModItems;
import com.xxttcrystal.cube_tale_magic_lib.spell.SpellSlots;
import com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge;
import com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellStudy;
import com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.StudyAccess;
import com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.StudyNetwork;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.lwjgl.glfw.GLFW;
import top.theillusivec4.curios.api.CuriosApi;

/** Focused handheld study checks. All mutations travel through real item use, GUI input or C2S packets; no casts. */
public final class HandheldStudySmokeClient {
    private record Step(String name, BooleanSupplier body) {}
    private record Probe(String name, Consumer<Minecraft> body) {}
    private static final BlockPos MIRROR = new BlockPos(2, -60, 0), OBSERVATORY = new BlockPos(-2, -60, 0);
    private static final BlockPos FAR_MIRROR = new BlockPos(20, -60, 0), FAR_OBSERVATORY = new BlockPos(-20, -60, 0);
    private final List<Step> steps = new ArrayList<>();
    private final List<Map<String, Object>> checks = new ArrayList<>();
    private final Map<String, Object> evidence = new LinkedHashMap<>();
    private final String worldName = "handheld-study-smoke-" + UUID.randomUUID();
    private final long deadline = System.nanoTime() + 300_000_000_000L;
    private volatile boolean connected, serverDone, finished;
    private volatile Probe clientProbe;
    private boolean requested, languageSet;
    private int stepIndex, stepTicks, probeTicks;
    private ServerPlayer player;

    public HandheldStudySmokeClient() {
        NeoForge.EVENT_BUS.addListener(this::clientTick);
        NeoForge.EVENT_BUS.addListener(this::serverTick);
        buildSteps();
    }

    private void once(String name, Runnable body) { until(name, () -> { body.run(); return true; }); }
    private void until(String name, BooleanSupplier body) { steps.add(new Step(name, body)); }
    private void observed(String name, BooleanSupplier body) {
        until(name, () -> { if (!body.getAsBoolean()) return false; check(name, true, ""); return true; });
    }
    private void input(String name, Consumer<Minecraft> body) {
        until("client " + name, () -> {
            if (stepTicks == 0) clientProbe = new Probe(name, body);
            return clientProbe == null;
        });
    }
    private static ResourceLocation fire() { return DebugSpells.FIRE_BOLT.getId(); }
    private static ResourceLocation water() { return DebugSpells.WATER_STREAM.getId(); }
    private static Item handheld(boolean mirror) { return mirror ? ModItems.HANDHELD_MAGIC_MIRROR.get() : ModItems.HANDHELD_OBSERVATORY.get(); }
    private void hands(Item main, Item off) {
        player.setItemInHand(InteractionHand.MAIN_HAND, main == null ? ItemStack.EMPTY : new ItemStack(main));
        player.setItemInHand(InteractionHand.OFF_HAND, off == null ? ItemStack.EMPTY : new ItemStack(off));
    }

    private void buildSteps() {
        once("fixtures and loaded recipes", () -> {
            player.teleportTo(0.5, -60, 0.5);
            player.serverLevel().setDayTime(6000);
            player.getAttribute(ModAttributes.get("mana_regen")).setBaseValue(0);
            SpellKnowledge.learn(player, fire(), 4, SpellKnowledge.LearnSource.API);
            SpellKnowledge.setLevel(player, fire(), 1);
            for (int i = 0; i < SpellSlots.count(player); i++) SpellSlots.set(player, i, Optional.empty());
            SpellSlots.select(player, 0);
            for (var pos : List.of(MIRROR, FAR_MIRROR)) {
                var state = ModBlocks.MAGIC_MIRROR.get().defaultBlockState();
                player.serverLevel().setBlockAndUpdate(pos, state);
                player.serverLevel().setBlockAndUpdate(pos.above(), state.setValue(MagicMirrorBlock.HALF, DoubleBlockHalf.UPPER));
            }
            for (var pos : List.of(OBSERVATORY, FAR_OBSERVATORY))
                player.serverLevel().setBlockAndUpdate(pos, ModBlocks.OBSERVATORY.get().defaultBlockState());
            check("debug study data loaded", SpellStudy.server().entries().size() == 5, SpellStudy.server().entries().keySet());
            recipe("handheld_magic_mirror", ModBlocks.MAGIC_MIRROR.get().asItem(), handheld(true));
            recipe("magic_mirror_from_handheld_magic_mirror", handheld(true), ModBlocks.MAGIC_MIRROR.get().asItem());
            recipe("handheld_observatory", ModBlocks.OBSERVATORY.get().asItem(), handheld(false));
            recipe("observatory_from_handheld_observatory", handheld(false), ModBlocks.OBSERVATORY.get().asItem());
        });

        for (boolean mirror : List.of(true, false)) for (var hand : InteractionHand.values()) {
            String name = (mirror ? "mirror " : "observatory ") + hand;
            once("hold " + name, () -> hands(hand == InteractionHand.MAIN_HAND ? handheld(mirror) : null,
                    hand == InteractionHand.OFF_HAND ? handheld(mirror) : null));
            input("use " + name, mc -> open(mc, mirror, hand));
            input("close " + name, mc -> mc.setScreen(null));
            once("not consumed " + name, () -> check(name + " use keeps one item", player.getItemInHand(hand).is(handheld(mirror))
                    && player.getItemInHand(hand).getCount() == 1 && !player.isUsingItem(), player.getItemInHand(hand)));
        }

        once("HAND bracelet with empty main and offhand mirror", () -> {
            var bracelet = new ItemStack(ModItems.MANA_BRACELET.get());
            ManaBraceletItem.setMode(bracelet, ManaBraceletItem.Mode.HAND);
            CuriosApi.getCuriosInventory(player).orElseThrow().getStacksHandler(ManaBraceletItem.SLOT).orElseThrow()
                    .getStacks().setStackInSlot(0, bracelet);
            hands(null, handheld(true));
        });
        input("physical right press reaches offhand", mc -> {
            mc.hitResult = BlockHitResult.miss(mc.player.getEyePosition(), Direction.UP, mc.player.blockPosition());
            var press = NeoForge.EVENT_BUS.post(new InputEvent.MouseButton.Pre(GLFW.GLFW_MOUSE_BUTTON_RIGHT, GLFW.GLFW_PRESS, 0));
            if (!press.isCanceled()) {
                mc.options.keyUse.setDown(true);
                NeoForge.EVENT_BUS.post(new InputEvent.MouseButton.Post(GLFW.GLFW_MOUSE_BUTTON_RIGHT, GLFW.GLFW_PRESS, 0));
                ((MinecraftUseAccessor) mc).cube_tale_magic_lib$startUseItem();
            }
            check("HAND bracelet right click opens offhand mirror", mc.screen instanceof MirrorScreen, mc.screen);
            NeoForge.EVENT_BUS.post(new InputEvent.MouseButton.Pre(GLFW.GLFW_MOUSE_BUTTON_RIGHT, GLFW.GLFW_RELEASE, 0));
            mc.options.keyUse.setDown(false);
            NeoForge.EVENT_BUS.post(new InputEvent.MouseButton.Post(GLFW.GLFW_MOUSE_BUTTON_RIGHT, GLFW.GLFW_RELEASE, 0));
            mc.setScreen(null);
        });
        once("remove bracelet", () -> CuriosApi.getCuriosInventory(player).orElseThrow().getStacksHandler(ManaBraceletItem.SLOT)
                .orElseThrow().getStacks().setStackInSlot(0, ItemStack.EMPTY));

        once("mirror request fixture", () -> hands(handheld(true), null));
        input("open interactive mirror", mc -> open(mc, true, InteractionHand.MAIN_HAND));
        input("select mirror slot one", mc -> mirrorSlot(mc, 1, 0));
        observed("held mirror SELECT reaches server", () -> SpellSlots.get(player).selected(SpellSlots.count(player)) == 1);
        input("equip learned spell in mirror", HandheldStudySmokeClient::mirrorEquip);
        observed("held mirror EQUIP reaches server", () -> SpellSlots.get(player).spell(1).equals(Optional.of(fire())));
        input("unequip in mirror", mc -> mirrorSlot(mc, 1, 1));
        observed("held mirror UNEQUIP reaches server", () -> SpellSlots.get(player).spell(1).isEmpty());
        input("equip for level edit", HandheldStudySmokeClient::mirrorEquip);
        until("equipped again", () -> SpellSlots.get(player).spell(1).equals(Optional.of(fire())));
        input("change mirror spell level with Enter", mc -> {
            var screen = (MirrorScreen) mc.screen;
            var editor = screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast).toList().get(1);
            check("held mirror exposes level editor", editor.visible, editor);
            editor.setFocused(true); editor.setValue("3"); screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
        });
        observed("held mirror level request reaches server", () -> SpellKnowledge.level(player, DebugSpells.FIRE_BOLT.get()) == 3);
        input("mirror screenshot and synchronized result", mc -> {
            check("held mirror GUI C2S changes synchronized", SpellKnowledge.level(mc.player, DebugSpells.FIRE_BOLT.get()) == 3
                    && SpellSlots.get(mc.player).spell(1).equals(Optional.of(fire())), SpellSlots.get(mc.player));
            shot(mc, "handheld-mirror-client.png"); mc.setScreen(null);
        });

        once("observatory cost fixture", () -> {
            hands(handheld(false), null); Mana.set(player, 100); player.giveExperienceLevels(10 - player.experienceLevel);
            player.getInventory().setItem(20, new ItemStack(Items.ENDER_EYE, 2));
            player.getInventory().setItem(21, new ItemStack(Items.AMETHYST_SHARD, 4));
        });
        input("open observatory", mc -> open(mc, false, InteractionHand.MAIN_HAND));
        input("observe via actual GUI", mc -> {
            var screen = (ObservatoryScreen) mc.screen;
            var spell = DebugSpells.ARCANE_NOVA.getId();
            check("observatory can select reveal fixture", screen.jumpTo(spell), spell);
            screen.mouseClicked((screen.width - 320) / 2 + 210, (screen.height - 196) / 2 + 177, 0);
        });
        observed("held observatory reveal reaches server", () -> SpellKnowledge.revealed(player, DebugSpells.ARCANE_NOVA.getId()));
        once("all reveal costs paid exactly once", () -> check("held observatory pays item, XP and mana", player.experienceLevel == 5
                && Mana.get(player) == 20 && player.getInventory().countItem(Items.ENDER_EYE) == 1
                && player.getMainHandItem().is(handheld(false)), player.experienceLevel + "/" + Mana.get(player)));
        input("duplicate reveal and screenshot", mc -> {
            check("reveal synchronized to client", SpellKnowledge.revealed(mc.player, DebugSpells.ARCANE_NOVA.getId()), "");
            shot(mc, "handheld-observatory-client.png");
            StudyNetwork.send(new StudyNetwork.RevealPayload(new StudyAccess.Held(InteractionHand.MAIN_HAND), DebugSpells.ARCANE_NOVA.getId()));
            mc.setScreen(null);
        });
        until("duplicate processed", () -> stepTicks >= 5);
        once("duplicate is free", () -> check("repeated reveal does not charge again", player.experienceLevel == 5
                && Mana.get(player) == 20 && player.getInventory().countItem(Items.ENDER_EYE) == 1, ""));

        for (boolean mirror : List.of(true, false)) for (String reason : List.of("moved to other hand", "wrong item", "inventory only"))
            rejectedHeld(mirror, reason);

        once("placed access fixtures", () -> { hands(null, null); resetChanges(); Mana.set(player, 100); });
        input("placed mirror upper half still accepted", mc -> mirrorRequests(new StudyAccess.AtBlock(MIRROR.above()), 2));
        observed("placed mirror requests arrive", () -> SpellSlots.get(player).spell(2).equals(Optional.of(fire()))
                && SpellKnowledge.level(player, DebugSpells.FIRE_BOLT.get()) == 2);
        input("placed observatory still accepted", mc -> StudyNetwork.send(new StudyNetwork.RevealPayload(OBSERVATORY, DebugSpells.THUNDER.getId())));
        observed("placed reveal arrives", () -> SpellKnowledge.revealed(player, DebugSpells.THUNDER.getId()));
        once("placed success recorded", () -> check("original placed mirror and observatory requests work", player.experienceLevel == 3, player.experienceLevel));
        for (var pos : List.of(FAR_MIRROR, OBSERVATORY)) {
            once("reset placed mirror", this::resetChanges);
            input("reject distant or wrong block mirror " + pos, mc -> mirrorRequests(new StudyAccess.AtBlock(pos), 2));
            until("placed mirror rejection processed", () -> stepTicks >= 5);
            once("check mirror block restriction", () -> check("placed mirror rejects " + pos, unchangedMirror(), SpellSlots.get(player)));
        }
        for (var pos : List.of(FAR_OBSERVATORY, MIRROR)) {
            input("reject distant or wrong block observatory " + pos, mc -> StudyNetwork.send(new StudyNetwork.RevealPayload(pos, water())));
            until("placed reveal rejection processed", () -> stepTicks >= 5);
            once("check observatory block restriction", () -> check("placed observatory rejects " + pos, !SpellKnowledge.revealed(player, water())
                    && player.experienceLevel == 3 && player.getInventory().countItem(Items.AMETHYST_SHARD) == 4, ""));
        }
        once("held appearance fixture", () -> hands(handheld(true), handheld(false)));
        input("held appearance screenshot", mc -> {
            mc.setScreen(null); mc.options.setCameraType(CameraType.FIRST_PERSON); mc.player.setXRot(-15); mc.getToasts().clear();
        });
        input("capture both handheld models", mc -> shot(mc, "handheld-items-client.png"));
        once("finish", () -> {
            check("study checks never cast a spell", !SpellCaster.isCasting(player) && SpellKnowledge.get(player).totalCasts() == 0, SpellKnowledge.get(player).totalCasts());
            serverDone = true;
        });
    }

    private void recipe(String name, Item from, Item to) {
        var input = CraftingInput.of(1, 1, List.of(new ItemStack(from)));
        var found = player.server.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, input, player.serverLevel());
        var expected = ResourceLocation.fromNamespaceAndPath("cube_tale_magic_lib", name);
        check("loaded recipe " + name, found.isPresent() && found.get().id().equals(expected), found);
        if (found.isEmpty()) return;
        var recipe = found.get().value();
        var output = recipe.assemble(input, player.registryAccess());
        var extra = CraftingInput.of(2, 1, List.of(new ItemStack(from), new ItemStack(Items.STICK)));
        check("one-to-one recipe " + name, recipe.getIngredients().size() == 1 && output.is(to) && output.getCount() == 1
                && recipe.getRemainingItems(input).stream().allMatch(ItemStack::isEmpty) && !recipe.matches(extra, player.serverLevel()), output);
    }

    private void rejectedHeld(boolean mirror, String reason) {
        String name = (mirror ? "mirror " : "observatory ") + reason;
        once("open fixture " + name, () -> { hands(handheld(mirror), null); player.getInventory().setItem(22, ItemStack.EMPTY); resetChanges(); });
        input("open " + name, mc -> open(mc, mirror, InteractionHand.MAIN_HAND));
        once("invalidate " + name, () -> {
            hands(reason.equals("wrong item") ? handheld(!mirror) : null, reason.equals("moved to other hand") ? handheld(mirror) : null);
            if (reason.equals("inventory only")) player.getInventory().setItem(22, new ItemStack(handheld(mirror)));
        });
        input("stale request " + name, mc -> {
            check("held screen closes after " + name, mc.screen == null, mc.screen);
            var access = new StudyAccess.Held(InteractionHand.MAIN_HAND);
            if (mirror) mirrorRequests(access, 2);
            else StudyNetwork.send(new StudyNetwork.RevealPayload(access, water()));
        });
        until("rejection processed " + name, () -> stepTicks >= 5);
        once("rejection result " + name, () -> check("held authorization rejects " + name, mirror ? unchangedMirror()
                : !SpellKnowledge.revealed(player, water()) && player.experienceLevel == 5
                && player.getInventory().countItem(Items.AMETHYST_SHARD) == 4, SpellSlots.get(player)));
    }
    private void resetChanges() { SpellSlots.set(player, 2, Optional.empty()); SpellKnowledge.setLevel(player, fire(), 3); }
    private boolean unchangedMirror() { return SpellSlots.get(player).spell(2).isEmpty() && SpellKnowledge.level(player, DebugSpells.FIRE_BOLT.get()) == 3; }
    private static void mirrorRequests(StudyAccess access, int level) {
        StudyNetwork.send(new StudyNetwork.LoadoutPayload(access, StudyNetwork.LoadoutAction.EQUIP, 2, Optional.of(fire())));
        StudyNetwork.send(new StudyNetwork.SetLevelPayload(access, fire(), level));
    }
    private void open(Minecraft mc, boolean mirror, InteractionHand hand) {
        int count = mc.player.getItemInHand(hand).getCount();
        mc.gameMode.useItem(mc.player, hand);
        String key = mirror ? "item.cube_tale_magic_lib.handheld_magic_mirror" : "item.cube_tale_magic_lib.handheld_observatory";
        check("use opens " + key + " " + hand, (mirror ? mc.screen instanceof MirrorScreen : mc.screen instanceof ObservatoryScreen)
                && mc.screen.getTitle().getString().equals(Component.translatable(key).getString())
                && mc.player.getItemInHand(hand).getCount() == count, mc.screen);
    }
    private static void mirrorSlot(Minecraft mc, int slot, int button) {
        var screen = (MirrorScreen) mc.screen;
        screen.mouseClicked(field(screen, "left") + 160 + slot * 18 + 8, field(screen, "top") + 30, button);
    }
    private static void mirrorEquip(Minecraft mc) {
        var screen = (MirrorScreen) mc.screen;
        int index = screen.shown().indexOf(fire());
        if (index < 0) throw new AssertionError("learned fire spell missing from mirror");
        screen.mouseClicked(field(screen, "left") + 18 + index % 7 * 17, field(screen, "top") + 60 + index / 7 * 18, 0);
    }
    private static int field(MirrorScreen screen, String name) {
        try { var field = MirrorScreen.class.getDeclaredField(name); field.setAccessible(true); return field.getInt(screen); }
        catch (ReflectiveOperationException error) { throw new AssertionError(error); }
    }
    private void shot(Minecraft mc, String name) {
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(mc.gameDirectory.toPath().resolve(name)); evidence.put(name, name);
        } catch (Exception error) { throw new AssertionError(error); }
    }

    private void serverTick(ServerTickEvent.Post event) {
        if (!connected || finished || serverDone || event.getServer().getPlayerList().getPlayers().isEmpty()) return;
        player = event.getServer().getPlayerList().getPlayers().getFirst();
        if (player.tickCount < 60) return;
        try {
            var step = steps.get(stepIndex);
            if (step.body().getAsBoolean()) { stepIndex++; stepTicks = 0; }
            else if (++stepTicks > 180) throw new AssertionError("step timeout " + step.name());
        } catch (Throwable error) {
            check("server controller step " + stepIndex, false, error); LogUtils.getLogger().error("handheld study server controller", error); serverDone = true;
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
                    mc.options.languageCode = "zh_cn"; mc.getLanguageManager().setSelected("zh_cn"); mc.reloadResourcePacks(); return;
                }
            }
            if (!requested && languageSet && mc.getOverlay() == null && mc.screen != null && (mc.screen instanceof TitleScreen
                    || mc.screen.getClass().getSimpleName().equals("AccessibilityOnboardingScreen"))) {
                requested = true; mc.options.pauseOnLostFocus = false; mc.options.onboardAccessibility = false;
                mc.getTutorial().setStep(TutorialSteps.NONE);
                mc.options.hideGui = false; mc.options.renderDistance().set(2); mc.options.simulationDistance().set(5); mc.options.save();
                mc.createWorldOpenFlows().createFreshLevel(worldName,
                        new LevelSettings(worldName, GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(11L, false, false),
                        a -> a.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new TitleScreen());
            }
            if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null || !connected && mc.screen != null) return;
            connected = true;
            mc.getToasts().clear();
            Probe probe = clientProbe;
            if (probe != null && ++probeTicks >= 5) { probe.body().accept(mc); probeTicks = 0; clientProbe = null; }
            if (serverDone) finish(mc);
        } catch (Throwable error) { check("client controller", false, error); LogUtils.getLogger().error("handheld study client controller", error); finish(mc); }
    }
    private synchronized void check(String name, boolean success, Object detail) {
        var entry = new LinkedHashMap<String, Object>(); entry.put("name", name); entry.put("status", success ? "passed" : "failed");
        if (!success) entry.put("detail", String.valueOf(detail)); checks.add(entry);
        LogUtils.getLogger().info("Handheld study smoke {}: {} {}", success ? "PASS" : "FAIL", name, success ? "" : detail);
    }
    private void finish(Minecraft mc) {
        if (finished) return;
        finished = true;
        var report = new LinkedHashMap<String, Object>();
        synchronized (this) {
            report.put("status", !checks.isEmpty() && checks.stream().allMatch(c -> "passed".equals(c.get("status"))) && stepIndex >= steps.size() ? "passed" : "failed");
            report.put("checks", new ArrayList<>(checks));
        }
        report.put("completedAt", Instant.now().toString()); report.put("stepsCompleted", stepIndex + "/" + steps.size()); report.put("evidence", evidence);
        try (var writer = Files.newBufferedWriter(mc.gameDirectory.toPath().resolve("handheld-study-smoke-report.json"), StandardCharsets.UTF_8)) {
            new GsonBuilder().setPrettyPrinting().create().toJson(report, writer);
        } catch (Exception error) { LogUtils.getLogger().error("handheld study report", error); }
        if (mc.level != null) mc.level.disconnect(); mc.disconnect(); mc.stop();
    }
}
