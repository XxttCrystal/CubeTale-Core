package com.xxttcrystal.cube_tale_magic_lib.smoke;

import com.google.gson.GsonBuilder;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.logging.LogUtils;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastSource;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.Spell;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCaster;
import com.xxttcrystal.cube_tale_magic_lib.client.spell.CastInputClient;
import com.xxttcrystal.cube_tale_magic_lib.client.spell.ClientSpellState;
import com.xxttcrystal.cube_tale_magic_lib.debug.DebugChantSpells;
import com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpellsMod;
import com.xxttcrystal.cube_tale_magic_lib.item.ManaBraceletItem;
import com.xxttcrystal.cube_tale_magic_lib.mana.Mana;
import com.xxttcrystal.cube_tale_magic_lib.mixin.client.MinecraftUseAccessor;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModItems;
import com.xxttcrystal.cube_tale_magic_lib.spell.SpellNetwork;
import com.xxttcrystal.cube_tale_magic_lib.spell.SpellPipeline;
import com.xxttcrystal.cube_tale_magic_lib.spell.SpellSlots;
import com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge;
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
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import top.theillusivec4.curios.api.CuriosApi;

import static com.xxttcrystal.cube_tale_magic_lib.debug.DebugChantSpells.*;

/** Only chant cancellation and settlement. Uses NeoForge input events and real C2S/S2C packets in a fresh world. */
public final class ChantCancelSmokeClient {
    private record Step(String name, BooleanSupplier body) {}
    private record Probe(String name, Consumer<Minecraft> body) {}
    private final List<Step> steps = new ArrayList<>();
    private final List<Map<String, Object>> checks = new ArrayList<>();
    private final Map<String, Object> evidence = new LinkedHashMap<>();
    private final String worldName = "chant-cancel-smoke-" + UUID.randomUUID();
    private final long deadline = System.nanoTime() + 300_000_000_000L;
    private volatile boolean connected, serverDone, finished;
    private volatile Probe clientProbe;
    private boolean requested;
    private int stepIndex, stepTicks, probeTicks, castId, staleCastId;
    private ServerPlayer player;
    private InputConstants.Key originalCastKey;

    public ChantCancelSmokeClient() {
        NeoForge.EVENT_BUS.addListener(this::clientTick);
        NeoForge.EVENT_BUS.addListener(this::serverTick);
        buildSteps();
    }

    private void once(String name, Runnable action) { steps.add(new Step(name, () -> { action.run(); return true; })); }
    private void until(String name, BooleanSupplier condition) { steps.add(new Step(name, condition)); }
    private void input(String name, Consumer<Minecraft> body) {
        until("client " + name, () -> {
            if (stepTicks == 0) clientProbe = new Probe(name, body);
            return clientProbe == null;
        });
    }
    private void releaseInputs() { input("release inputs", ChantCancelSmokeClient::releaseAll); }

    private void buildSteps() {
        once("harmless fixtures", () -> {
            player.teleportTo(0.5, -60, 0.5);
            player.serverLevel().setDayTime(6000);
            player.getAttribute(ModAttributes.get("mana_regen")).setBaseValue(0);
            for (var spell : List.of(CHANT, STORED, HEAD, PLAIN_HEAD)) SpellKnowledge.learn(player, spell.getId(), SpellKnowledge.LearnSource.API);
            var bracelet = new ItemStack(ModItems.MANA_BRACELET.get());
            CuriosApi.getCuriosInventory(player).orElseThrow().getStacksHandler(ManaBraceletItem.SLOT).orElseThrow()
                    .getStacks().setStackInSlot(0, bracelet);
            select(CHANT);
            reset();
            var core = ModItems.core(CHANT, false); core.setCount(2);
            player.setItemInHand(InteractionHand.MAIN_HAND, core);
        });
        input("ordinary core first right press", mc -> {
            originalCastKey = CastInputClient.CAST.getKey();
            releaseAll(mc);
            check("ordinary core synchronized before input", mc.player.getMainHandItem().is(ModItems.SPELL_CORE.get()), mc.player.getMainHandItem());
            rightPress(mc);
        });
        until("core chant starts", () -> SpellCaster.isCasting(player));
        once("core begins without payment", () -> {
            castId = activeId();
            check("vanilla core use starts CORE chant", SpellCaster.activeCast(player).orElseThrow().source() == CastSource.CORE, "");
            check("core start preserves mana and stack", Mana.get(player) == 100 && player.getMainHandItem().getCount() == 2, Mana.get(player));
        });
        input("held core right retries", mc -> { use(mc); use(mc); use(mc); });
        once("core hold is not a second press", () -> {
            check("initial core hold does not cancel or restart", SpellCaster.isCasting(player) && activeId() == castId, SpellCaster.activeCast(player));
            check("core has not spent mana mid chant", Mana.get(player) == 100, Mana.get(player));
        });
        input("core right release", ChantCancelSmokeClient::rightRelease);
        once("core release continues", () -> check("releasing ordinary core keeps chant running", SpellCaster.isCasting(player), ""));
        input("core fresh right cancels", ChantCancelSmokeClient::rightPress);
        until("core cancellation arrives", () -> !SpellCaster.isCasting(player));
        once("core cancel settlement", () -> {
            cancelled("ordinary core", CHANT, 100);
            check("cancelled ordinary core is retained", player.getMainHandItem().getCount() == 2, player.getMainHandItem());
        });
        input("cancelled core held retries", mc -> { use(mc); use(mc); });
        once("cancel does not reuse held core", () -> check("cancelled press retries do not recast core", !SpellCaster.isCasting(player), ""));
        releaseInputs();

        once("prepare cast key", () -> {
            reset(); player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(DebugSpellsMod.FOCUS.get())); select(CHANT);
        });
        input("cast key first press", mc -> key(mc, GLFW.GLFW_PRESS));
        until("key chant starts", () -> SpellCaster.isCasting(player));
        once("capture key cast", () -> { castId = activeId(); check("key starts PLAYER chant", SpellCaster.activeCast(player).orElseThrow().source() == CastSource.PLAYER, ""); });
        input("cast key repeat", mc -> { key(mc, GLFW.GLFW_REPEAT); key(mc, GLFW.GLFW_REPEAT); });
        once("key hold continues", () -> check("holding V and keyboard repeat keep original chant", SpellCaster.isCasting(player) && activeId() == castId, SpellCaster.activeCast(player)));
        input("right press while V held", ChantCancelSmokeClient::rightPress);
        until("right cancels held V", () -> !SpellCaster.isCasting(player));
        once("key cast cancel settlement", () -> cancelled("right while V held", CHANT, 100));
        input("both held after cancel", mc -> { use(mc); key(mc, GLFW.GLFW_REPEAT); use(mc); });
        once("held inputs cannot restart", () -> check("both held inputs after cancel do not restart focus", !SpellCaster.isCasting(player), ""));
        releaseInputs();

        once("prepare focus", () -> reset());
        input("focus first right", ChantCancelSmokeClient::rightPress);
        until("focus chant starts", () -> SpellCaster.isCasting(player));
        once("capture focus cast", () -> castId = activeId());
        input("V while right held", mc -> key(mc, GLFW.GLFW_PRESS));
        until("V cancels held right", () -> !SpellCaster.isCasting(player));
        once("focus cancel settlement", () -> cancelled("V while right held", CHANT, 100));
        releaseInputs();

        // Cancellation is a control for every ordinary chant, independent of the source or current carrier.
        for (var source : CastSource.values()) {
            if (source == CastSource.FORM) continue;
            once("start " + source, () -> {
                reset(); player.getFoodData().setFoodLevel(10);
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.BREAD)); begin(STORED, source);
            });
            input(source + " right cancellation", ChantCancelSmokeClient::rightPress);
            until(source + " cancellation arrives", () -> !SpellCaster.isCasting(player));
            once(source + " free cancellation", () -> {
                cancelled(source.toString(), STORED, 100);
                check(source + " no item-use fallthrough", !player.isUsingItem(), "");
            });
            releaseInputs();
        }

        once("prepare rebound cast cancellation", () -> { reset(); begin(CHANT, CastSource.API); });
        input("rebind cast to B and cancel", mc -> {
            CastInputClient.CAST.setKey(InputConstants.Type.KEYSYM.getOrCreate(GLFW.GLFW_KEY_B)); KeyMapping.resetMapping();
            key(mc, GLFW.GLFW_PRESS);
        });
        until("rebound cancellation arrives", () -> !SpellCaster.isCasting(player));
        once("rebound key settles free", () -> cancelled("rebound cast key", CHANT, 100));
        releaseInputs();
        input("restore cast binding", mc -> { CastInputClient.CAST.setKey(originalCastKey); KeyMapping.resetMapping(); });

        once("priority over interactable", () -> {
            reset();
            var worn = ManaBraceletItem.worn(player).orElseThrow().stack(); ManaBraceletItem.setMode(worn, ManaBraceletItem.Mode.HAND);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            player.serverLevel().setBlock(new BlockPos(0, -60, 2), Blocks.CHEST.defaultBlockState(), 3);
            begin(CHANT, CastSource.API);
        });
        input("cast key cancels before chest interaction", mc -> {
            mc.hitResult = new BlockHitResult(new Vec3(0.5, -59.5, 2), Direction.NORTH, new BlockPos(0, -60, 2), false);
            check("interactable HAND mode fixture active", CastInputClient.castKeyInteracts(), mc.hitResult);
            key(mc, GLFW.GLFW_PRESS);
            check("cancelling V opens no screen", mc.screen == null, mc.screen);
        });
        until("interactable cancellation arrives", () -> !SpellCaster.isCasting(player));
        once("interactable priority result", () -> {
            cancelled("V before interaction", CHANT, 100);
            check("cancel press did not open server container", player.containerMenu == player.inventoryMenu, player.containerMenu);
        });
        releaseInputs();

        once("no marker fallback fixture", () -> {
            reset();
            CuriosApi.getCuriosInventory(player).orElseThrow().getStacksHandler(ManaBraceletItem.SLOT).orElseThrow()
                    .getStacks().setStackInSlot(0, ItemStack.EMPTY);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            begin(CHANT, CastSource.COMMAND);
        });
        input("cast key before marker", mc -> {
            ClientSpellState.marker(mc.player).ifPresent(m -> ClientSpellState.applyMarkerEnd(new SpellNetwork.MarkerEndPayload(mc.player.getId(), m.castId())));
            mc.hitResult = BlockHitResult.miss(mc.player.getEyePosition(), Direction.UP, mc.player.blockPosition());
            key(mc, GLFW.GLFW_PRESS);
        });
        until("server fallback cancellation arrives", () -> !SpellCaster.isCasting(player));
        once("fallback before equipment checks", () -> cancelled("server fallback without bracelet", CHANT, 100));
        releaseInputs();

        once("stale packet fixture", () -> {
            reset(); begin(CHANT, CastSource.API); staleCastId = castId;
            SpellCaster.cancel(player, staleCastId); DebugChantSpells.LOG.clear();
            begin(CHANT, CastSource.API);
        });
        input("old cast id cannot cancel replacement", mc -> PacketDistributor.sendToServer(new SpellNetwork.ControlPayload(staleCastId, false)));
        until("stale packet processed", () -> stepTicks >= 3);
        once("stale cancel ignored", () -> check("stale packet preserves newer chant", SpellCaster.isCasting(player) && activeId() == castId && Mana.get(player) == 100, SpellCaster.activeCast(player)));
        input("matching cancel and duplicate", mc -> {
            PacketDistributor.sendToServer(new SpellNetwork.ControlPayload(castId, false));
            PacketDistributor.sendToServer(new SpellNetwork.ControlPayload(castId, false));
        });
        until("matching cancellation arrives", () -> !SpellCaster.isCasting(player));
        once("duplicate end runs once", () -> cancelled("matching and duplicate controls", CHANT, 100));

        once("normal completion", () -> {
            reset(); begin(CHANT, CastSource.API);
            check("ordinary release has no stop effect", !SpellCaster.release(player, castId) && SpellCaster.isCasting(player), "");
        });
        until("near end before payment", () -> SpellCaster.activeCast(player).map(c -> c.progress() >= 70).orElse(false));
        once("near end mana unchanged", () -> check("mana is intact during chant including near end", Mana.get(player) == 100 && count(":resolve") == 0, Mana.get(player)));
        until("normal completion arrives", () -> !SpellCaster.isCasting(player));
        once("normal completion payment", () -> {
            check("completion spends exactly registered mana once", Mana.get(player) == 87 && count(":resolve") == 1, Mana.get(player));
            check("completed chant starts cooldown", SpellCaster.cooldown(player, CHANT) > 0, SpellCaster.cooldown(player, CHANT));
            check("completion hook runs once", count(":end:COMPLETED") == 1, DebugChantSpells.LOG);
            check("completion removes slow", player.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(SpellPipeline.CHANT_SLOW_ID) == null, "");
        });
        once("stored completion fixture", () -> { reset(); begin(STORED, CastSource.API); });
        until("stored completion arrives", () -> !SpellCaster.isCasting(player));
        once("stored completion charge", () -> {
            var status = SpellCaster.charges(player, STORED);
            check("completion spends one stored layer and starts interval and recovery", status.current() == 1 && status.intervalRemaining() > 0 && status.rechargeRemaining() > 0, status);
            check("stored completion pays once", Mana.get(player) == 87 && count(":resolve") == 1, Mana.get(player));
        });

        once("mana loss fixture", () -> { reset(); begin(STORED, CastSource.API); Mana.set(player, 0); });
        until("mana loss fails at end", () -> !SpellCaster.isCasting(player));
        once("mana loss settlement", () -> {
            check("end-time insufficient mana gives no effect or payment", Mana.get(player) == 0 && count(":resolve") == 0 && count(":end:INTERRUPTED_MANA") == 1, DebugChantSpells.LOG);
            check("end-time mana failure retains layer and interval", SpellCaster.charges(player, STORED).current() == 2 && SpellCaster.cooldown(player, STORED) == 0, SpellCaster.charges(player, STORED));
        });

        once("chant chain head fixture", () -> { reset(); check("chant chain starts", SpellCaster.castChain(player, CHANT_HEAD, CastSource.API).succeeded(), ""); castId = activeId(); });
        input("cancel chain first chant", ChantCancelSmokeClient::rightPress);
        until("chain head cancellation arrives", () -> !SpellCaster.isCasting(player));
        once("chain head cancellation settlement", () -> {
            cancelled("chain head", STORED, 100);
            check("chain head cancellation has no chain cooldown", SpellCaster.chainStatus(player).isEmpty() && SpellCaster.chainCooldown(player, CHANT_HEAD) == 0, "");
        });
        releaseInputs();
        for (var chain : List.of(UPFRONT, PER_SEGMENT, PLAIN_CHAIN)) {
            once("later segment " + chain.getId(), () -> {
                reset(); check("chain head resolves " + chain.getId(), SpellCaster.castChain(player, chain, CastSource.API).succeeded(), "");
                check("only head paid before continuation " + chain.getId(), Mana.get(player) == 93, Mana.get(player));
                check("second segment starts " + chain.getId(), SpellCaster.castChain(player, chain, CastSource.API).succeeded(), ""); castId = activeId();
            });
            input("cancel later chain segment " + chain.getId(), ChantCancelSmokeClient::rightPress);
            until("later chain cancellation arrives " + chain.getId(), () -> !SpellCaster.isCasting(player));
            once("later chain settlement " + chain.getId(), () -> {
                check("later cancellation preserves earlier mana spend " + chain.getId(), Mana.get(player) == 93 && count(":resolve") == 1, Mana.get(player));
                check("later cancellation spends no continuation charge " + chain.getId(), SpellCaster.charges(player, STORED).current() == 2, "");
                check("later cancellation ends chain " + chain.getId(), SpellCaster.chainStatus(player).isEmpty(), SpellCaster.chainStatus(player));
                if (chain.get().head().spell().value().properties().hasCharges()) {
                    var head = SpellCaster.charges(player, HEAD);
                    check("later cancellation preserves earlier head charge and chain recovery " + chain.getId(), head.current() == 1 && head.rechargeRemaining() > 0 && head.rechargeTotal() == 120, head);
                } else {
                    check("later cancellation applies normal chain cooldown", SpellCaster.chainCooldown(player, chain) > 0 && SpellCaster.cooldown(player, PLAIN_HEAD) > 0, SpellCaster.chainCooldown(player, chain));
                }
            });
            releaseInputs();
        }
        once("independent chant beside waiting chain", () -> {
            reset(); SpellCaster.castChain(player, UPFRONT, CastSource.API);
        });
        until("waiting head cast interval expires", () -> SpellCaster.cooldown(player, HEAD) == 0);
        once("start independent chant", () -> begin(CHANT, CastSource.API));
        input("cancel independent chant", ChantCancelSmokeClient::rightPress);
        until("independent cancellation arrives", () -> !SpellCaster.isCasting(player));
        once("waiting chain preserved", () -> {
            check("cancel independent chant preserves waiting chain", SpellCaster.chainStatus(player).map(c -> c.chain().value() == UPFRONT.get() && !c.casting()).orElse(false), SpellCaster.chainStatus(player));
            check("independent cancellation adds no spend or chain cooldown", Mana.get(player) == 93 && SpellCaster.chainCooldown(player, UPFRONT) == 0, Mana.get(player));
        });
        releaseInputs();
        input("client marker cleanup", mc -> check("cancelled chant marker removed from client", ClientSpellState.marker(mc.player).isEmpty(), ClientSpellState.marker(mc.player)));
        once("finish", () -> { SpellCaster.cancel(player); evidence.put("fixtureLog", List.copyOf(DebugChantSpells.LOG)); serverDone = true; });
    }

    private void select(Holder<Spell> spell) { SpellSlots.set(player, 0, Optional.of(spell.value().id())); SpellSlots.select(player, 0); }
    private void reset() { SpellCaster.cancel(player); SpellCaster.clearCooldowns(player); Mana.set(player, 100); DebugChantSpells.LOG.clear(); }
    private int activeId() { return SpellCaster.activeCast(player).orElseThrow().castId(); }
    private long count(String suffix) { return DebugChantSpells.LOG.stream().filter(s -> s.endsWith(suffix)).count(); }
    private void begin(Holder<Spell> spell, CastSource source) {
        var result = SpellCaster.cast(player, spell, source);
        if (!result.succeeded()) throw new AssertionError("fixture could not cast " + spell + ": " + result.failureReason());
        castId = activeId();
    }
    private void cancelled(String name, Holder<Spell> spell, double mana) {
        check(name + " no effect, mana or cooldown", !SpellCaster.isCasting(player) && Mana.get(player) == mana
                && count(":resolve") == 0 && SpellCaster.cooldown(player, spell) == 0, DebugChantSpells.LOG + " mana=" + Mana.get(player));
        check(name + " end callback once", count(":end:CANCELLED") == 1, DebugChantSpells.LOG);
        check(name + " movement slow removed", player.getAttribute(Attributes.MOVEMENT_SPEED).getModifier(SpellPipeline.CHANT_SLOW_ID) == null, "");
        if (spell.value().properties().hasCharges()) {
            var charges = SpellCaster.charges(player, spell);
            check(name + " stored charges and timers unchanged", charges.current() == charges.max() && charges.intervalRemaining() == 0 && charges.rechargeRemaining() == 0, charges);
        }
    }

    // Reproduce the game event ordering, rather than calling the production cancellation helper directly.
    private static void rightPress(Minecraft mc) {
        var event = NeoForge.EVENT_BUS.post(new InputEvent.MouseButton.Pre(GLFW.GLFW_MOUSE_BUTTON_RIGHT, GLFW.GLFW_PRESS, 0));
        if (!event.isCanceled()) {
            mc.options.keyUse.setDown(true);
            NeoForge.EVENT_BUS.post(new InputEvent.MouseButton.Post(GLFW.GLFW_MOUSE_BUTTON_RIGHT, GLFW.GLFW_PRESS, 0));
            use(mc);
        }
    }
    private static void rightRelease(Minecraft mc) {
        NeoForge.EVENT_BUS.post(new InputEvent.MouseButton.Pre(GLFW.GLFW_MOUSE_BUTTON_RIGHT, GLFW.GLFW_RELEASE, 0));
        mc.options.keyUse.setDown(false);
        NeoForge.EVENT_BUS.post(new InputEvent.MouseButton.Post(GLFW.GLFW_MOUSE_BUTTON_RIGHT, GLFW.GLFW_RELEASE, 0));
    }
    private static void use(Minecraft mc) { ((MinecraftUseAccessor) mc).cube_tale_magic_lib$startUseItem(); }
    private static void key(Minecraft mc, int action) {
        var mapping = CastInputClient.CAST;
        mapping.setDown(action != GLFW.GLFW_RELEASE);
        if (action != GLFW.GLFW_RELEASE) KeyMapping.click(mapping.getKey());
        NeoForge.EVENT_BUS.post(new InputEvent.Key(mapping.getKey().getValue(), 0, action, 0));
    }
    private static void releaseAll(Minecraft mc) { rightRelease(mc); key(mc, GLFW.GLFW_RELEASE); }

    private void serverTick(ServerTickEvent.Post event) {
        if (!connected || finished || serverDone || event.getServer().getPlayerList().getPlayers().isEmpty()) return;
        player = event.getServer().getPlayerList().getPlayers().getFirst();
        if (player.tickCount < 60) return;
        try {
            var step = steps.get(stepIndex);
            if (step.body().getAsBoolean()) { stepIndex++; stepTicks = 0; }
            else if (++stepTicks > 180) throw new AssertionError("step timeout " + step.name());
        } catch (Throwable error) {
            check("server controller step " + stepIndex, false, error);
            LogUtils.getLogger().error("chant cancel server controller", error); serverDone = true;
        }
    }
    private void clientTick(ClientTickEvent.Post event) {
        if (finished) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (System.nanoTime() > deadline) throw new AssertionError("timeout at step " + stepIndex);
            if (!requested && mc.getOverlay() == null && mc.screen != null && (mc.screen instanceof TitleScreen
                    || mc.screen.getClass().getSimpleName().equals("AccessibilityOnboardingScreen"))) {
                requested = true;
                mc.options.pauseOnLostFocus = false; mc.options.onboardAccessibility = false;
                mc.options.renderDistance().set(2); mc.options.simulationDistance().set(5); mc.options.save();
                mc.createWorldOpenFlows().createFreshLevel(worldName,
                        new LevelSettings(worldName, GameType.SURVIVAL, false, Difficulty.PEACEFUL, true, new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(23841L, false, false),
                        a -> a.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new TitleScreen());
            }
            if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null || mc.screen != null) return;
            connected = true;
            // Keep normal rays away from interactable blocks except for the dedicated priority probe.
            mc.player.setXRot(-45);
            Probe probe = clientProbe;
            if (probe != null && ++probeTicks >= 5) { probe.body().accept(mc); probeTicks = 0; clientProbe = null; }
            if (serverDone) finish(mc);
        } catch (Throwable error) {
            check("client controller", false, error);
            LogUtils.getLogger().error("chant cancel client controller", error); finish(mc);
        }
    }
    private synchronized void check(String name, boolean success, Object detail) {
        var entry = new LinkedHashMap<String, Object>(); entry.put("name", name); entry.put("status", success ? "passed" : "failed");
        if (!success) entry.put("detail", String.valueOf(detail)); checks.add(entry);
        LogUtils.getLogger().info("Chant cancel smoke {}: {} {}", success ? "PASS" : "FAIL", name, success ? "" : detail);
    }
    private void finish(Minecraft mc) {
        if (finished) return;
        finished = true;
        releaseAll(mc);
        if (originalCastKey != null) { CastInputClient.CAST.setKey(originalCastKey); KeyMapping.resetMapping(); }
        var report = new LinkedHashMap<String, Object>();
        synchronized (this) {
            report.put("status", !checks.isEmpty() && checks.stream().allMatch(c -> "passed".equals(c.get("status"))) && stepIndex >= steps.size() ? "passed" : "failed");
            report.put("checks", new ArrayList<>(checks));
        }
        report.put("completedAt", Instant.now().toString()); report.put("stepsCompleted", stepIndex + "/" + steps.size()); report.put("evidence", evidence);
        try (var writer = Files.newBufferedWriter(mc.gameDirectory.toPath().resolve("chant-cancel-smoke-report.json"), StandardCharsets.UTF_8)) {
            new GsonBuilder().setPrettyPrinting().create().toJson(report, writer);
        } catch (Exception error) { LogUtils.getLogger().error("chant cancel report", error); }
        if (mc.level != null) mc.level.disconnect(); mc.disconnect(); mc.stop();
    }
}
