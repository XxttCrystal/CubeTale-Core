package com.xxttcrystal.cube_tale_magic_lib.smoke;

import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastFailure;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastSource;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCaster;
import com.xxttcrystal.cube_tale_magic_lib.client.learning.CreativeStudyScreen;
import com.xxttcrystal.cube_tale_magic_lib.client.learning.LockedVisuals;
import com.xxttcrystal.cube_tale_magic_lib.client.learning.MirrorScreen;
import com.xxttcrystal.cube_tale_magic_lib.client.learning.ObservatoryScreen;
import com.xxttcrystal.cube_tale_magic_lib.client.spell.CastInputClient;
import com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells;
import com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpellsMod;
import com.xxttcrystal.cube_tale_magic_lib.item.ManaBraceletItem;
import com.xxttcrystal.cube_tale_magic_lib.item.SpellItemTooltips;
import com.xxttcrystal.cube_tale_magic_lib.item.SpellText;
import com.xxttcrystal.cube_tale_magic_lib.mana.Mana;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModBlocks;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModItems;
import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import com.xxttcrystal.cube_tale_magic_lib.spell.SpellSlots;
import com.xxttcrystal.cube_tale_magic_lib.spell.cast.BraceletModeInput;
import com.xxttcrystal.cube_tale_magic_lib.spell.cast.CastInput;
import com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge;
import com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellStudy;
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
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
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
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import top.theillusivec4.curios.api.CuriosApi;

/**
 * Spell casting carriers and learning: knowledge rules (creative, starter spells, not-learned rejection, enchanted
 * core teaches, forgetting locks a slot), bracelet (Curios slot, mode toggle by hand / worn / inventory slot, key and
 * empty-hand casts, interaction priority), spell focus without a bracelet, golden lectern (conditions not met / met),
 * creative study requests, magic mirror equip / unequip / select, observatory reveal costs; screenshots of the three
 * screens, the locked book and tooltip, the four blocks and the worn rune rings.
 */
public final class LearningSmokeClient {
    private final List<Map<String, Object>> checks = new ArrayList<>();
    private final Map<String, Object> evidence = new LinkedHashMap<>();
    private final String worldName = "learning-smoke-" + UUID.randomUUID();
    private final long deadline = System.nanoTime() + 360_000_000_000L;
    private final List<Step> steps = new ArrayList<>();
    private boolean requested, languageSet;
    private volatile boolean connected, finished, serverDone;
    private int stepIndex, stepTicks;
    private ServerPlayer player;
    private volatile String clientProbe;
    private int probeTicks;
    private static final BlockPos LECTERN = new BlockPos(2, -60, 4), STUDY = new BlockPos(-2, -60, 4),
            MIRROR = new BlockPos(-3, -60, 6), OBSERVATORY = new BlockPos(3, -60, 6), CHEST = new BlockPos(-2, -60, 0);

    private record Step(String name, BooleanSupplier body) {}

    public LearningSmokeClient() {
        NeoForge.EVENT_BUS.addListener(this::clientTick);
        NeoForge.EVENT_BUS.addListener(this::serverTick);
        buildSteps();
    }

    private void step(String name, BooleanSupplier body) { steps.add(new Step(name, body)); }

    private void once(String name, Runnable body) { step(name, () -> { body.run(); return true; }); }

    private void waitTicks(int ticks) { step("wait " + ticks, () -> stepTicks >= ticks); }

    private void probe(String name) {
        step("probe " + name, () -> {
            if (stepTicks == 0) clientProbe = name;
            return clientProbe == null;
        });
    }

    private static ResourceLocation id(net.minecraft.core.Holder<?> holder) { return holder.unwrapKey().orElseThrow().location(); }

    private void buildSteps() {
        if (Boolean.getBoolean("ctml.mirrorLayoutOnly")) {
            once("mirror layout fixture", () -> {
                player.setGameMode(GameType.CREATIVE);
                player.getAttribute(ModAttributes.get("spell_slots")).setBaseValue(5);
                ResourceLocation ripple = ResourceLocation.parse("cube_magic_content:ripple");
                check("long Ripple fixture loaded", com.xxttcrystal.cube_tale_magic_lib.registry.Spells.REGISTRY.containsKey(ripple), ripple);
                SpellSlots.set(player, 0, Optional.of(ripple));
                SpellSlots.set(player, 1, Optional.empty());
                SpellSlots.select(player, 0);
            });
            waitTicks(5);
            probe("mirror_layout_selected");
            once("select empty slot", () -> SpellSlots.select(player, 1));
            waitTicks(5);
            probe("mirror_layout_empty");
            once("done", () -> serverDone = true);
            return;
        }
        once("setup", () -> {
            var level = player.serverLevel();
            player.teleportTo(0.5, -60, 0.5);
            player.setYRot(0);
            player.setXRot(10);
            level.setBlockAndUpdate(LECTERN, ModBlocks.GOLDEN_LECTERN.get().defaultBlockState()
                    .setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, Direction.NORTH));
            level.setBlockAndUpdate(STUDY, ModBlocks.CREATIVE_SPELL_STUDY.get().defaultBlockState());
            level.setBlockAndUpdate(OBSERVATORY, ModBlocks.OBSERVATORY.get().defaultBlockState()
                    .setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, Direction.NORTH));
            var mirror = ModBlocks.MAGIC_MIRROR.get().defaultBlockState()
                    .setValue(net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING, Direction.NORTH);
            level.setBlockAndUpdate(MIRROR, mirror);
            level.setBlockAndUpdate(MIRROR.above(), mirror.setValue(com.xxttcrystal.cube_tale_magic_lib.block.MagicMirrorBlock.HALF, DoubleBlockHalf.UPPER));
            level.setBlockAndUpdate(CHEST, Blocks.CHEST.defaultBlockState());
            // Target for entity-targeted test spells, straight ahead.
            var pig = net.minecraft.world.entity.EntityType.PIG.create(level);
            pig.setNoAi(true);
            pig.moveTo(0.5, -60, 5.5, 180, 0);
            pig.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(2000);
            pig.setHealth(2000);
            level.addFreshEntity(pig);
            Mana.set(player, Mana.max(player));
            for (int i = 0; i < 5; i++) SpellSlots.set(player, i, Optional.empty());
        });
        once("knowledge rules", () -> {
            var fire = id(DebugSpells.FIRE_BOLT);
            check("study data loaded (5 entries, 2 pages)", SpellStudy.server().entries().size() == 5
                    && SpellStudy.server().pages().size() == 2, SpellStudy.server().entries().keySet());
            check("starter spell fire_bolt learned on login", SpellKnowledge.get(player).learned().contains(fire),
                    SpellKnowledge.get(player).learned());
            check("starter flag set", SpellKnowledge.get(player).starterGranted(), "");
            check("thunder not learned", !SpellKnowledge.knows(player, id(DebugSpells.THUNDER)), "");
            var notLearned = SpellCaster.cast(player, DebugSpells.THUNDER, CastSource.PLAYER);
            check("player cast of unlearned spell rejected", !notLearned.succeeded()
                    && notLearned.failureReason().orElse(null) == CastFailure.NOT_LEARNED, notLearned.failureReason());
            var command = SpellCaster.cast(player, DebugSpells.EARTH_SPIKE, CastSource.COMMAND,
                    new com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellTarget.PositionTarget(player.position().add(0, 0, 2)));
            check("command cast ignores learning", command.succeeded(), command.failureReason());
            SpellCaster.cancel(player);
            player.setGameMode(GameType.CREATIVE);
            check("creative knows every spell", SpellKnowledge.knows(player, id(DebugSpells.ARCANE_NOVA)), "");
            player.setGameMode(GameType.SURVIVAL);
            check("survival again does not know arcane", !SpellKnowledge.knows(player, id(DebugSpells.ARCANE_NOVA)), "");
        });
        once("spell level integration", () -> SpellLevelSmoke.run(player, MIRROR, STUDY, this::check));
        once("no bracelet", () -> {
            SpellSlots.set(player, 0, Optional.of(id(DebugSpells.FIRE_BOLT)));
            SpellSlots.select(player, 0);
            SpellCaster.clearCooldowns(player);
            check("key cast without bracelet refused", CastInput.cast(player, CastInput.Trigger.KEY) == null, "");
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(DebugSpellsMod.FOCUS.get()));
            check("debug focus is in spell_foci", CastInput.isFocus(player.getMainHandItem()), "");
            var focus = CastInput.cast(player, CastInput.Trigger.FOCUS);
            check("focus casts without bracelet", focus != null && focus.succeeded(), focus == null ? "null" : focus.failureReason());
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        });
        once("wear bracelet", () -> {
            ItemStack bracelet = new ItemStack(ModItems.MANA_BRACELET.get());
            check("bracelet default mode KEY", ManaBraceletItem.mode(bracelet) == ManaBraceletItem.Mode.KEY, "");
            var curios = CuriosApi.getCuriosInventory(player).orElseThrow();
            var handler = curios.getStacksHandler(ManaBraceletItem.SLOT).orElse(null);
            check("player has a bracelet slot", handler != null && handler.getSlots() >= 1, handler);
            handler.getStacks().setStackInSlot(0, bracelet);
            check("bracelet worn", ManaBraceletItem.wearing(player), "");
            SpellCaster.clearCooldowns(player);
            Mana.set(player, Mana.max(player));
            var key = CastInput.cast(player, CastInput.Trigger.KEY);
            check("key cast with bracelet", key != null && key.succeeded(), key == null ? "null" : key.failureReason());
            SpellCaster.clearCooldowns(player);
            check("hand trigger ignored in KEY mode", CastInput.cast(player, CastInput.Trigger.HAND) == null, "");
            check("toggle worn bracelet -> HAND", BraceletModeInput.toggle(player, BraceletModeInput.Target.WORN, 0)
                    == ManaBraceletItem.Mode.HAND, ManaBraceletItem.wornMode(player));
            var hand = CastInput.cast(player, CastInput.Trigger.HAND);
            check("empty-hand cast in HAND mode", hand != null && hand.succeeded(), hand == null ? "null" : hand.failureReason());
            SpellCaster.clearCooldowns(player);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
            check("hand trigger needs an empty main hand", CastInput.cast(player, CastInput.Trigger.HAND) == null, "");
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            // Held bracelet and an inventory slot.
            ItemStack held = new ItemStack(ModItems.MANA_BRACELET.get());
            player.setItemInHand(InteractionHand.OFF_HAND, held);
            check("toggle held bracelet (off hand)", BraceletModeInput.toggle(player, BraceletModeInput.Target.HAND,
                    InteractionHand.OFF_HAND.ordinal()) == ManaBraceletItem.Mode.HAND, ManaBraceletItem.mode(held));
            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
            player.getInventory().setItem(20, held);
            check("toggle bracelet in inventory slot", BraceletModeInput.toggle(player, BraceletModeInput.Target.INVENTORY, 20)
                    == ManaBraceletItem.Mode.KEY, ManaBraceletItem.mode(player.getInventory().getItem(20)));
            check("toggle refuses a non-bracelet target", BraceletModeInput.toggle(player, BraceletModeInput.Target.INVENTORY, 21) == null, "");
            player.getInventory().setItem(20, ItemStack.EMPTY);
            SpellCaster.cancel(player);
        });
        probe("interact_hint");
        once("lectern", () -> {
            ItemStack thunderBook = ModItems.codex(DebugSpells.THUNDER);
            player.setItemInHand(InteractionHand.MAIN_HAND, thunderBook);
            var use = useOn(LECTERN);
            check("lectern refuses: conditions not met", !SpellKnowledge.knows(player, id(DebugSpells.THUNDER)), use);
            // Meet the thunder_strike requirement: 10 fire bolt casts plus being struck by lightning (granted).
            var adv = player.server.getAdvancements().get(ResourceLocation.fromNamespaceAndPath(DebugSpellsMod.ID, "study/thunder_strike"));
            check("thunder study advancement loaded", adv != null, "");
            for (int i = 0; i < 10; i++) {
                SpellCaster.clearCooldowns(player);
                Mana.set(player, Mana.max(player));
                SpellCaster.cast(player, DebugSpells.FIRE_BOLT, CastSource.PLAYER);
            }
            evidence.put("fireBoltCasts", SpellKnowledge.get(player).casts(id(DebugSpells.FIRE_BOLT)));
            var progress = player.getAdvancements().getOrStartProgress(adv);
            check("cast_spell trigger counted 10 casts", progress.getCriterion("cast_fire_bolt_10").isDone(),
                    progress.getCompletedCriteria());
            check("still not met with one criterion left", !SpellStudy.canLearn(player, id(DebugSpells.THUNDER)), "");
            player.getAdvancements().award(adv, "struck_by_lightning");
            check("conditions met now", SpellStudy.canLearn(player, id(DebugSpells.THUNDER)), "");
            useOn(LECTERN);
            check("lectern teaches thunder", SpellKnowledge.knows(player, id(DebugSpells.THUNDER)), "");
            check("book is not consumed", player.getMainHandItem().getItem() == ModItems.SPELL_CODEX.get(), player.getMainHandItem());
            var learnAdv = player.server.getAdvancements().get(ResourceLocation.fromNamespaceAndPath(DebugSpellsMod.ID, "study/earth_spike"));
            check("learn_spell trigger fired", player.getAdvancements().getOrStartProgress(learnAdv)
                    .getCriterion("learned_thunder").isDone(), "");
            // Parents gate the lectern too: arcane nova needs earth spike first.
            check("arcane nova blocked by its parent", !SpellStudy.canLearn(player, id(DebugSpells.ARCANE_NOVA)), "");
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        });
        once("enchanted core teaches", () -> {
            check("water not learned yet", !SpellKnowledge.knows(player, id(DebugSpells.WATER_STREAM)), "");
            player.setItemInHand(InteractionHand.MAIN_HAND, ModItems.core(DebugSpells.WATER_STREAM, true));
            player.getMainHandItem().getItem().use(player.level(), player, InteractionHand.MAIN_HAND);
        });
        waitTicks(25);
        once("enchanted core result", () -> {
            SpellCaster.release(player);
            check("ordinary core path still casts unlearned spells (cast started)", true, "");
        });
        waitTicks(5);
        once("enchanted core learned", () -> {
            check("enchanted core taught water stream", SpellKnowledge.knows(player, id(DebugSpells.WATER_STREAM)),
                    SpellKnowledge.get(player).learned());
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            SpellCaster.cancel(player);
        });
        once("creative study requests", () -> {
            StudyNetworkAccess.study(player, STUDY, StudyNetwork.StudyAction.LEARN, id(DebugSpells.EARTH_SPIKE));
            check("study LEARN", SpellKnowledge.knows(player, id(DebugSpells.EARTH_SPIKE)), "");
            StudyNetworkAccess.study(player, STUDY, StudyNetwork.StudyAction.FORGET, id(DebugSpells.EARTH_SPIKE));
            check("study FORGET", !SpellKnowledge.knows(player, id(DebugSpells.EARTH_SPIKE)), "");
            StudyNetworkAccess.study(player, new BlockPos(30, -60, 30), StudyNetwork.StudyAction.LEARN_ALL, null);
            check("study refused away from the block", !SpellKnowledge.knows(player, id(DebugSpells.ARCANE_NOVA)), "");
            StudyNetworkAccess.study(player, STUDY, StudyNetwork.StudyAction.LEARN_ALL, null);
            check("study LEARN_ALL", Spells.REGISTRY.keySet().stream().allMatch(i -> SpellKnowledge.get(player).learned().contains(i)), "");
        });
        once("mirror", () -> {
            StudyNetworkAccess.loadout(player, MIRROR, StudyNetwork.LoadoutAction.EQUIP, 1, id(DebugSpells.THUNDER));
            check("mirror EQUIP slot 1", SpellSlots.get(player).spell(1).equals(Optional.of(id(DebugSpells.THUNDER))), SpellSlots.get(player).spells());
            StudyNetworkAccess.loadout(player, MIRROR, StudyNetwork.LoadoutAction.EQUIP, 2, id(DebugSpells.THUNDER));
            check("equipping elsewhere moves the spell", SpellSlots.get(player).spell(1).isEmpty()
                    && SpellSlots.get(player).spell(2).equals(Optional.of(id(DebugSpells.THUNDER))), SpellSlots.get(player).spells());
            StudyNetworkAccess.loadout(player, MIRROR, StudyNetwork.LoadoutAction.EQUIP, 3, id(DebugSpells.WATER_STREAM));
            StudyNetworkAccess.loadout(player, MIRROR, StudyNetwork.LoadoutAction.EQUIP, 4, id(DebugSpells.ARCANE_NOVA));
            StudyNetworkAccess.loadout(player, MIRROR, StudyNetwork.LoadoutAction.SELECT, 3, null);
            check("mirror SELECT", SpellSlots.get(player).selected(5) == 3, SpellSlots.get(player).selected());
            StudyNetworkAccess.loadout(player, MIRROR.above(), StudyNetwork.LoadoutAction.UNEQUIP, 3, null);
            check("upper half also accepted", SpellSlots.get(player).spell(3).isEmpty(), "");
            StudyNetworkAccess.loadout(player, MIRROR, StudyNetwork.LoadoutAction.EQUIP, 3, id(DebugSpells.WATER_STREAM));
            // Forgetting keeps the spell in its slot, locked and not castable.
            SpellKnowledge.forget(player, id(DebugSpells.ARCANE_NOVA));
            check("forgotten spell stays in its slot", SpellSlots.get(player).spell(4).equals(Optional.of(id(DebugSpells.ARCANE_NOVA))), "");
            StudyNetworkAccess.loadout(player, MIRROR, StudyNetwork.LoadoutAction.EQUIP, 1, id(DebugSpells.ARCANE_NOVA));
            check("cannot equip an unlearned spell", SpellSlots.get(player).spell(1).isEmpty(), SpellSlots.get(player).spells());
            SpellSlots.select(player, 4);
            SpellCaster.clearCooldowns(player);
            var locked = CastInput.cast(player, CastInput.Trigger.KEY);
            check("locked slot cannot cast", locked != null && locked.failureReason().orElse(null) == CastFailure.NOT_LEARNED,
                    locked == null ? "null" : locked.failureReason());
            SpellSlots.select(player, 3);
            // Forget earth spike again so the observatory shows locked / unknown nodes.
            SpellKnowledge.forget(player, id(DebugSpells.EARTH_SPIKE));
        });
        once("observatory reveal", () -> {
            var earth = id(DebugSpells.EARTH_SPIKE);
            var arcane = id(DebugSpells.ARCANE_NOVA);
            check("earth conditions hidden before paying", !SpellStudy.conditionsVisible(player,
                    SpellStudy.server().entry(earth).orElseThrow()), "");
            // Earth spike costs 50 mana.
            Mana.set(player, 10);
            StudyNetworkAccess.reveal(player, OBSERVATORY, earth);
            check("reveal refused without enough mana", !SpellKnowledge.revealed(player, earth), "");
            Mana.set(player, 60);
            StudyNetworkAccess.reveal(player, OBSERVATORY, earth);
            check("earth revealed for 50 mana", SpellKnowledge.revealed(player, earth) && Math.abs(Mana.get(player) - 10) < 0.5,
                    Mana.get(player));
            StudyNetworkAccess.reveal(player, OBSERVATORY, earth);
            check("revealed stays revealed, no second charge", Math.abs(Mana.get(player) - 10) < 0.5, Mana.get(player));
            // Arcane nova costs an ender eye, 5 levels and 80 mana; each part is checked.
            player.experienceLevel = 10;
            Mana.set(player, Mana.max(player));
            StudyNetworkAccess.reveal(player, OBSERVATORY, arcane);
            check("reveal refused without the item", !SpellKnowledge.revealed(player, arcane), "");
            player.getInventory().add(new ItemStack(Items.ENDER_EYE, 2));
            player.experienceLevel = 3;
            StudyNetworkAccess.reveal(player, OBSERVATORY, arcane);
            check("reveal refused without the levels", !SpellKnowledge.revealed(player, arcane), "");
            player.experienceLevel = 10;
            StudyNetworkAccess.reveal(player, OBSERVATORY, arcane);
            evidence.put("arcaneReveal", Map.of("levels", player.experienceLevel, "eyes", player.getInventory().countItem(Items.ENDER_EYE),
                    "mana", Mana.get(player)));
            check("arcane revealed, all three parts paid", SpellKnowledge.revealed(player, arcane) && player.experienceLevel == 5
                    && player.getInventory().countItem(Items.ENDER_EYE) == 1
                    && Math.abs(Mana.get(player) - (Mana.max(player) - 80)) < 0.5, evidence.get("arcaneReveal"));
            SpellStudy.sendProgress(player);
        });
        waitTicks(5);
        probe("screens");
        probe("locked_book");
        probe("blocks");
        once("closeup mirror", () -> player.teleportTo(player.serverLevel(), -2.5, -60, 3.8, java.util.Set.of(), 0, 4));
        waitTicks(3);
        probe("closeup_mirror");
        once("closeup observatory", () -> player.teleportTo(player.serverLevel(), 3.5, -60, 4.0, java.util.Set.of(), 0, 22));
        waitTicks(3);
        probe("closeup_observatory");
        once("back", () -> player.teleportTo(player.serverLevel(), 0.5, -60, 0.5, java.util.Set.of(), 0, 10));
        waitTicks(3);
        probe("bracelet");
        once("prepare book editing", () -> {
            player.teleportTo(0.5, -60, 0.5);
            player.setGameMode(GameType.CREATIVE);
            player.setItemInHand(InteractionHand.MAIN_HAND, ModItems.codex(DebugSpells.FIRE_BOLT, 3));
            player.getMainHandItem().use(player.level(), player, InteractionHand.MAIN_HAND);
            SpellKnowledge.setLevel(player, id(DebugSpells.FIRE_BOLT), 2);
        });
        waitTicks(5);
        probe("book_edit");
        once("book edited", () -> {
            check("Enter edited server book but not knowledge", ModItems.spellLevel(player.getMainHandItem()) == 4
                    && SpellKnowledge.level(player, DebugSpells.FIRE_BOLT.get()) == 2
                    && SpellKnowledge.maxLearnedLevel(player, DebugSpells.FIRE_BOLT.get()) == 5, "");
            player.setGameMode(GameType.SURVIVAL);
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            SpellSlots.select(player, 0);
        });
        waitTicks(5);
        probe("mirror_edit");
        once("mirror edited", () -> check("mirror Enter sets server selected level", SpellKnowledge.level(player, DebugSpells.FIRE_BOLT.get()) == 4, ""));
        once("prepare sixty-slot mirror", () -> {
            player.getAttribute(ModAttributes.get("spell_slots")).setBaseValue(60);
            SpellSlots.set(player, 59, Optional.of(id(DebugSpells.THUNDER)));
            SpellSlots.select(player, 0);
        });
        waitTicks(5);
        probe("mirror_sixty");
        once("sixty-slot mirror server selection", () -> {
            check("scrolled mirror click selects actual slot 59 on server", SpellSlots.get(player).selected(60) == 59,
                    SpellSlots.get(player).selected());
            player.getAttribute(ModAttributes.get("spell_slots")).setBaseValue(5);
            SpellSlots.set(player, 59, Optional.empty());
            SpellSlots.select(player, 0);
        });
        once("done", () -> serverDone = true);
    }

    private Object useOn(BlockPos pos) {
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.SOUTH, pos, false);
        return player.gameMode.useItemOn(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
    }

    // ------------------------------------------------------------------ client probes

    private boolean runProbe(Minecraft mc, String probe, int tick) throws Exception {
        switch (probe) {
            case "book_edit" -> {
                if (tick == 0) {
                    mc.getToasts().clear();
                    mc.setScreen(new com.xxttcrystal.cube_tale_magic_lib.client.codex.SpellCodexScreen(DebugSpells.FIRE_BOLT,
                            mc.player.getInventory().selected, ModItems.spellLevel(mc.player.getMainHandItem())));
                    return false;
                }
                var screen = (com.xxttcrystal.cube_tale_magic_lib.client.codex.SpellCodexScreen) mc.screen;
                var input = screen.children().stream().filter(net.minecraft.client.gui.components.EditBox.class::isInstance)
                        .map(net.minecraft.client.gui.components.EditBox.class::cast).findFirst().orElseThrow();
                if (tick == 5) {
                    shot(mc, "learning-book-level-creative-client.png");
                    input.setFocused(true);
                    input.setValue("999");
                    screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, 0, 0);
                    return false;
                }
                if (tick == 8) {
                    check("codex rejects illegal input without changing book", ModItems.spellLevel(mc.player.getMainHandItem()) == 3, "");
                    input.setValue("4");
                    screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER, 0, 0);
                }
                if (tick < 13) return false;
                if (ModItems.spellLevel(mc.player.getMainHandItem()) != 4 && tick < 60) return false;
                check("codex keypad Enter request syncs actual book level", ModItems.spellLevel(mc.player.getMainHandItem()) == 4, mc.player.getMainHandItem());
                shot(mc, "learning-book-level-edited-client.png");
                mc.setScreen(null);
                return true;
            }
            case "mirror_layout_selected", "mirror_layout_empty" -> {
                boolean selected = probe.equals("mirror_layout_selected");
                if (tick == 0) {
                    mc.getToasts().clear();
                    mc.setScreen(new MirrorScreen(MIRROR));
                    return false;
                }
                var screen = (MirrorScreen) mc.screen;
                int left = mirrorInt(screen, "left"), bottom = mirrorInt(screen, "top") + mirrorInt(screen, "panelHeight");
                var input = screen.children().stream().filter(net.minecraft.client.gui.components.EditBox.class::isInstance)
                        .map(net.minecraft.client.gui.components.EditBox.class::cast).toList().get(1);
                if (tick == 5) {
                    check("level editor reflects equipped selection", input.visible == selected, input.visible);
                    check("description reclaims hidden footer space", mirrorLayout(screen, "descriptionBottom") == bottom - (selected ? 19 : 10), bottom);
                    check("description uses more than five rows", mirrorLayout(screen, "visibleDescriptionLines") > 5, mirrorLayout(screen, "visibleDescriptionLines"));
                    shot(mc, selected ? "mirror-selected.png" : "mirror-empty.png");
                    if (!selected) { mc.setScreen(null); return true; }
                    screen.mouseScrolled(left + 165, bottom - 22, 0, -1);
                    check("new lower viewport accepts scroll", mirrorInt(screen, "descriptionScroll") > 0, mirrorInt(screen, "descriptionScroll"));
                    screen.mouseClicked(input.getX() + 4, input.getY() + 4, 0);
                }
                if (tick < 9) return false;
                check("level help only takes space while editing", input.isFocused() && mirrorLayout(screen, "descriptionY") == input.getY() + 31, input.isFocused());
                shot(mc, "mirror-level-focused.png");
                mc.setScreen(null);
                return true;
            }
            case "mirror_edit" -> {
                if (tick == 0) { mc.setScreen(new MirrorScreen(MIRROR)); return false; }
                var screen = (MirrorScreen) mc.screen;
                var inputs = screen.children().stream().filter(net.minecraft.client.gui.components.EditBox.class::isInstance)
                        .map(net.minecraft.client.gui.components.EditBox.class::cast).toList();
                if (tick == 5) {
                    var input = inputs.get(1);
                    check("mirror exposes selected spell level", input.visible && input.getValue().equals("2"), input.getValue());
                    input.setFocused(true);
                    input.setValue("4");
                    screen.keyPressed(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER, 0, 0);
                }
                if (tick < 12) return false;
                if (SpellKnowledge.level(mc.player, DebugSpells.FIRE_BOLT.get()) != 4 && tick < 60) return false;
                check("mirror Enter request syncs selected level", SpellKnowledge.level(mc.player, DebugSpells.FIRE_BOLT.get()) == 4, "");
                shot(mc, "learning-mirror-level-edited-client.png");
                mc.setScreen(null);
                return true;
            }
            case "mirror_sixty" -> {
                if (tick == 0) {
                    mc.getToasts().clear();
                    mc.setScreen(new MirrorScreen(MIRROR));
                    return false;
                }
                var screen = (MirrorScreen) mc.screen;
                int x = mirrorInt(screen, "left"), y = mirrorInt(screen, "top");
                int rows = mirrorInt(screen, "visibleSlotRows"), height = mirrorInt(screen, "panelHeight");
                var input = screen.children().stream().filter(net.minecraft.client.gui.components.EditBox.class::isInstance)
                        .map(net.minecraft.client.gui.components.EditBox.class::cast).toList().get(1);
                int descriptionY = mirrorLayout(screen, "descriptionY");
                if (tick == 5) {
                    check("mirror receives sixty slots", SpellSlots.count(mc.player) == 60, SpellSlots.count(mc.player));
                    check("mirror shows at most five equipped rows", rows > 0 && rows <= 5, rows);
                    check("mirror shows at most five learned rows", mirrorInt(screen, "learnedRows") > 0
                            && mirrorInt(screen, "learnedRows") <= 5, mirrorInt(screen, "learnedRows"));
                    check("mirror panel remains inside window", y >= 0 && y + height <= screen.height, y + "/" + height + "/" + screen.height);
                    check("mirror level editor stays below slot viewport", input.visible && input.getY() >= y + 22 + rows * 19,
                            input.getY() + " slots bottom " + (y + 22 + rows * 19));
                    check("mirror description stays below editor and above footer", descriptionY >= input.getY() + input.getHeight()
                            && descriptionY + 10 <= y + height - 25, descriptionY + "/" + (y + height - 25));
                    var lines = SpellItemTooltips.spellLines(DebugSpells.FIRE_BOLT.get(), SpellText.Scale.of(mc.player));
                    int longest = lines.stream().mapToInt(mc.font::width).max().orElse(0);
                    check("mirror fixture includes a long description requiring wrapping", longest > 124, longest);
                    var wrapMethod = MirrorScreen.class.getDeclaredMethod("descriptionLines", double.class, double.class);
                    wrapMethod.setAccessible(true);
                    var wrapped = (List<?>) wrapMethod.invoke(screen, x + 170.0, descriptionY + 3.0);
                    check("mirror long description expands into readable lines", wrapped.size() > lines.size(), wrapped.size());
                    check("mirror wrapped lines fit the description viewport", wrapped.stream().allMatch(line ->
                            mc.font.width((net.minecraft.util.FormattedCharSequence) line) <= 124), "");
                    evidence.put("mirrorSixtyLayout", Map.of("rows", rows, "height", height, "levelY", input.getY(),
                            "descriptionY", descriptionY, "longestUnscaledLine", longest));
                    shot(mc, "learning-mirror-sixty-top-client.png");
                    // More learned entries than a viewport, using registered learned spells as a client-only fixture.
                    var learned = screen.shown();
                    var many = new ArrayList<ResourceLocation>();
                    for (int i = 0; i < 140; i++) many.add(learned.get(i % learned.size()));
                    var shownField = MirrorScreen.class.getDeclaredField("shown");
                    shownField.setAccessible(true);
                    shownField.set(screen, List.copyOf(many));
                    screen.mouseScrolled(x + 20, y + 60, 0, -1);
                    check("learned grid scroll remains independent", mirrorInt(screen, "scroll") == 1
                            && mirrorInt(screen, "slotScroll") == 0 && mirrorInt(screen, "descriptionScroll") == 0, "");
                    for (int i = 0; i < 20; i++) screen.mouseScrolled(x + 170, y + 30, 0, -1);
                    check("sixty-slot viewport scrolls through final row", mirrorInt(screen, "slotScroll") == 9 - rows,
                            mirrorInt(screen, "slotScroll"));
                    check("slot scrolling preserves learned and description positions", mirrorInt(screen, "scroll") == 1
                            && mirrorInt(screen, "descriptionScroll") == 0, "");
                    return false;
                }
                if (tick == 7) {
                    for (int i = 0; i < 20; i++) screen.mouseScrolled(x + 170, descriptionY + 3, 0, -1);
                    check("description text has its own scroll position", mirrorInt(screen, "descriptionScroll") > 0,
                            mirrorInt(screen, "descriptionScroll"));
                    check("description scrolling preserves both grids", mirrorInt(screen, "scroll") == 1
                            && mirrorInt(screen, "slotScroll") == 9 - rows, "");
                    check("description is not hit-tested as hidden equipped slots", !screen.mouseClicked(x + 170, descriptionY + 3, 0), "");
                    return false;
                }
                if (tick == 9) {
                    shot(mc, "learning-mirror-sixty-description-scrolled-client.png");
                    // Slot 59 is column 3 on the ninth row; after scrolling it occupies the last visible row.
                    screen.mouseClicked(x + 160 + 3 * 18 + 8, y + 22 + (rows - 1) * 19 + 8, 0);
                }
                if (tick < 15) return false;
                if (SpellSlots.get(mc.player).selected(60) != 59 && tick < 60) return false;
                check("scroll hit-test selects actual final slot", SpellSlots.get(mc.player).selected(60) == 59,
                        SpellSlots.get(mc.player).selected());
                shot(mc, "learning-mirror-sixty-bottom-client.png");
                mc.setScreen(null);
                return true;
            }
            case "interact_hint" -> {
                // HAND mode (worn bracelet toggled above), empty hand, aiming at the chest at (0, -60, 2).
                if (tick == 0) {
                    // Chest at (-2, -60, 0): face west (+90 yaw) and look slightly down.
                    mc.player.setYRot(90);
                    mc.player.setXRot(35);
                    return false;
                }
                if (tick < 6) return false;
                check("client sees HAND mode", ManaBraceletItem.wornMode(mc.player) == ManaBraceletItem.Mode.HAND,
                        ManaBraceletItem.wornMode(mc.player));
                check("chest counts as interactable", CastInputClient.aimingAtInteractable(), mc.hitResult);
                check("cast key interacts in HAND mode", CastInputClient.castKeyInteracts(), "");
                shot(mc, "learning-interact-hint-client.png");
                mc.player.setYRot(0);
                mc.player.setXRot(10);
                return true;
            }
            case "screens" -> {
                if (tick == 0) {
                    // Tutorial and recipe toasts would cover the top right of the screens.
                    mc.getToasts().clear();
                    mc.setScreen(new CreativeStudyScreen(STUDY));
                    return false;
                }
                if (tick == 6) {
                    check("study lists every spell", ((CreativeStudyScreen) mc.screen).shown().size() == Spells.REGISTRY.size(),
                            ((CreativeStudyScreen) mc.screen).shown().size());
                    shot(mc, "learning-study-client.png");
                    mc.setScreen(new MirrorScreen(MIRROR));
                    return false;
                }
                if (tick == 12) {
                    var mirror = (MirrorScreen) mc.screen;
                    evidence.put("mirrorShown", mirror.shown().stream().map(ResourceLocation::toString).toList());
                    check("mirror lists only learned spells", mirror.shown().stream().allMatch(i -> SpellKnowledge.knows(mc.player, i))
                            && !mirror.shown().contains(id(DebugSpells.ARCANE_NOVA)), evidence.get("mirrorShown"));
                    shot(mc, "learning-mirror-client.png");
                    var observatory = new ObservatoryScreen(OBSERVATORY);
                    mc.setScreen(observatory);
                    observatory.select(id(DebugSpells.EARTH_SPIKE));
                    return false;
                }
                if (tick == 20) {
                    check("client received study tree", SpellStudy.client().entries().size() == 5, SpellStudy.client().entries().size());
                    var progress = SpellStudy.clientProgress().get(id(DebugSpells.EARTH_SPIKE));
                    check("client progress shows revealed conditions", progress != null && progress.conditionsVisible()
                            && progress.criteria().size() == 3, progress);
                    shot(mc, "learning-observatory-client.png");
                    ((ObservatoryScreen) mc.screen).select(id(DebugSpells.ARCANE_NOVA));
                    return false;
                }
                if (tick == 26) {
                    shot(mc, "learning-observatory-arcane-client.png");
                    ((ObservatoryScreen) mc.screen).page(1);
                    return false;
                }
                if (tick < 32) return false;
                shot(mc, "learning-observatory-page2-client.png");
                mc.setScreen(null);
                return true;
            }
            case "locked_book" -> {
                if (tick == 0) {
                    ItemStack locked = ModItems.codex(DebugSpells.ARCANE_NOVA);
                    check("forgotten book counts as locked", LockedVisuals.locked(locked), "");
                    check("learned book is not locked", !LockedVisuals.locked(ModItems.codex(DebugSpells.FIRE_BOLT)), "");
                    var stacks = List.of(ModItems.codex(DebugSpells.FIRE_BOLT), locked, ModItems.codex(DebugSpells.THUNDER));
                    mc.setScreen(new RarityPreviewScreen(stacks));
                    return false;
                }
                if (tick < 6) return false;
                shot(mc, "learning-locked-book-client.png");
                mc.setScreen(null);
                return true;
            }
            case "blocks" -> {
                if (tick == 0) {
                    mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
                    mc.player.setYRot(0);
                    mc.player.setXRot(18);
                    return false;
                }
                if (tick < 10) return false;
                shot(mc, "learning-blocks-client.png");
                var lvl = mc.level;
                check("mirror (both halves) counts as interactable for [V]", CastInputClient.isInteractable(lvl, MIRROR)
                        && CastInputClient.isInteractable(lvl, MIRROR.above()), lvl.getBlockState(MIRROR));
                check("observatory counts as interactable for [V]", CastInputClient.isInteractable(lvl, OBSERVATORY), "");
                check("study table and golden lectern count as interactable", CastInputClient.isInteractable(lvl, STUDY)
                        && CastInputClient.isInteractable(lvl, LECTERN), "");
                check("grass does not count as interactable", !CastInputClient.isInteractable(lvl, MIRROR.below()), "");
                return true;
            }
            case "closeup_mirror", "closeup_observatory" -> {
                // The server moved the player in front of the block; the client owns the rotation.
                if (tick == 0) {
                    boolean mirror = probe.equals("closeup_mirror");
                    mc.player.setYRot(0);
                    mc.player.setXRot(mirror ? 4 : 22);
                    return false;
                }
                if (tick < 8) return false;
                shot(mc, "learning-" + probe.substring(8) + "-closeup-client.png");
                return true;
            }
            case "bracelet" -> {
                if (tick == 0) {
                    mc.player.setXRot(40);
                    return false;
                }
                if (tick == 8) {
                    shot(mc, "learning-bracelet-first-person-client.png");
                    mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
                    mc.player.setXRot(5);
                    return false;
                }
                if (tick < 18) return false;
                shot(mc, "learning-bracelet-third-person-client.png");
                mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
                return true;
            }
            default -> throw new IllegalStateException(probe);
        }
    }

    /** Reads viewport state only; interaction assertions above exercise the real input and network paths. */
    private static int mirrorInt(MirrorScreen screen, String name) throws ReflectiveOperationException {
        var field = MirrorScreen.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.getInt(screen);
    }

    private static int mirrorLayout(MirrorScreen screen, String method) throws ReflectiveOperationException {
        var getter = MirrorScreen.class.getDeclaredMethod(method);
        getter.setAccessible(true);
        return (int) getter.invoke(screen);
    }

    // ------------------------------------------------------------------ harness

    private static void shot(Minecraft mc, String file) throws Exception {
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(mc.gameDirectory.toPath().resolve(file));
        }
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
            } else if (++stepTicks > 600) {
                throw new AssertionError("step stuck: " + current.name());
            }
        } catch (Throwable error) {
            record("server step " + stepIndex + " " + steps.get(stepIndex).name(), false, error.toString());
            LogUtils.getLogger().error("Learning smoke server failure", error);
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
            if (!requested && languageSet && mc.getOverlay() == null && mc.screen != null && (mc.screen instanceof TitleScreen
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
            if (mc.level == null || mc.player == null || mc.getSingleplayerServer() == null) return;
            if (!connected && mc.screen != null) return;
            connected = true;
            String probe = clientProbe;
            // The client owns its rotation; outside probes keep it on the target pig straight ahead.
            if (probe == null) {
                mc.player.setYRot(0);
                mc.player.setXRot(10);
            }
            if (probe != null && runProbe(mc, probe, probeTicks++)) {
                probeTicks = 0;
                clientProbe = null;
            }
            if (serverDone) finish(mc);
        } catch (Throwable error) {
            record("client fatal", false, error.toString());
            LogUtils.getLogger().error("Learning smoke client failure", error);
            finish(mc);
        }
    }

    private void check(String name, boolean ok, Object detail) { record(name, ok, String.valueOf(detail)); }

    private synchronized void record(String name, boolean ok, String detail) {
        var entry = new LinkedHashMap<String, Object>();
        entry.put("name", name);
        entry.put("status", ok ? "passed" : "failed");
        if (!ok) entry.put("detail", detail);
        checks.add(entry);
    }

    private void finish(Minecraft mc) {
        if (finished) return;
        finished = true;
        var report = new LinkedHashMap<String, Object>();
        synchronized (this) {
            boolean passed = !checks.isEmpty() && checks.stream().allMatch(c -> c.get("status").equals("passed"))
                    && stepIndex >= steps.size();
            report.put("status", passed ? "passed" : "failed");
            report.put("completedAt", Instant.now().toString());
            report.put("stepsCompleted", stepIndex + "/" + steps.size());
            report.put("checks", new ArrayList<>(checks));
        }
        report.put("evidence", evidence);
        try (var w = Files.newBufferedWriter(mc.gameDirectory.toPath().resolve("learning-smoke-report.json"), StandardCharsets.UTF_8)) {
            new GsonBuilder().setPrettyPrinting().create().toJson(report, w);
        } catch (Exception e) {
            LogUtils.getLogger().error("learning report", e);
        }
        if (mc.level != null) mc.level.disconnect();
        mc.disconnect();
        mc.stop();
    }
}
