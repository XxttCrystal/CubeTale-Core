package com.xxttcrystal.cube_tale_magic_lib.smoke;

import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastSource;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCaster;
import com.xxttcrystal.cube_tale_magic_lib.client.codex.SpellCodexScreen;
import com.xxttcrystal.cube_tale_magic_lib.client.spell.ClientSpellState;
import com.xxttcrystal.cube_tale_magic_lib.client.spell.SpellBarHud;
import com.xxttcrystal.cube_tale_magic_lib.client.spell.SpellIcons;
import com.xxttcrystal.cube_tale_magic_lib.client.spell.SpellKeys;
import com.xxttcrystal.cube_tale_magic_lib.client.spell.SpellWheelScreen;
import com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells;
import com.xxttcrystal.cube_tale_magic_lib.item.SpellText;
import com.xxttcrystal.cube_tale_magic_lib.mana.Mana;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModItems;
import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import com.xxttcrystal.cube_tale_magic_lib.spell.SpellSlots;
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
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Codex / spell core / spell bar smoke: Curios loaded, the four new attributes, spell levels, auto-generated items and
 * creative tab, tooltips with actual values, codex screen, core consumption rules, multipliers in the pipeline, spell
 * slot sync and selection request, spell bar HUD and wheel screenshots.
 */
public final class CodexSmokeClient {
    private final List<Map<String, Object>> checks = new ArrayList<>();
    private final Map<String, Object> evidence = new LinkedHashMap<>();
    private final String worldName = "codex-smoke-" + UUID.randomUUID();
    private final long deadline = System.nanoTime() + 300_000_000_000L;
    private final List<Step> steps = new ArrayList<>();
    private boolean requested, languageSet;
    private volatile boolean connected, finished, serverDone;
    private int stepIndex, stepTicks;
    private ServerPlayer player;
    private Pig pig;
    /** Client probe in progress: the server step waits until the client clears it. */
    private volatile String clientProbe;
    private int probeTicks;
    private int readyBaseline, readySeen;

    private record Step(String name, BooleanSupplier body) {}

    public CodexSmokeClient() {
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

    private void buildSteps() {
        once("setup", () -> {
            player.teleportTo(0.5, -60, 0.5);
            player.setYRot(0);
            player.setXRot(12);
            pig = EntityType.PIG.create(player.serverLevel());
            pig.setNoAi(true);
            pig.moveTo(0.5, -60, 5.5, 180, 0);
            pig.getAttribute(Attributes.MAX_HEALTH).setBaseValue(400);
            pig.setHealth(400);
            player.serverLevel().addFreshEntity(pig);
            Mana.set(player, Mana.max(player));
            // Player casts need learned spells (2026-10-23); teach every registered spell for these tests.
            com.xxttcrystal.cube_tale_magic_lib.registry.Spells.REGISTRY.keySet().forEach(id ->
                    com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge.learn(player, id,
                            com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge.LearnSource.API));
            check("curios is loaded as a dependency", ModList.get().isLoaded("curios"), ModList.get().getModFileById("curios"));
            check("72 attribute definitions", ModAttributes.all().size() == 72, ModAttributes.all().size());
            close("spell_slots default 5", ModAttributes.value(player, "spell_slots"), 5, 0);
            for (String path : List.of("mana_cost_multiplier", "chant_time_multiplier", "cooldown_multiplier"))
                close(path + " default 1", ModAttributes.value(player, path), 1, 0);
            check("spell_slots count 5", SpellSlots.count(player) == 5, SpellSlots.count(player));
            var fire = DebugSpells.FIRE_BOLT.get().properties();
            check("fire bolt level 1 of 5", fire.level() == 1 && fire.maxLevel() == 5, fire.level() + "/" + fire.maxLevel());
            check("rarity order E D C B A S", java.util.Arrays.toString(com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellRarity.values())
                    .equals("[E, D, C, B, A, S]"), java.util.Arrays.toString(com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellRarity.values()));
            check("rarity defaults to E", com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellProperties.builder(
                    com.xxttcrystal.cube_tale_magic_lib.api.spell.CastMode.INSTANT).build().rarity()
                    == com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellRarity.E, "");
            check("fire bolt rarity D", fire.rarity() == com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellRarity.D, fire.rarity());
        });

        // ---- multipliers in the pipeline
        once("mana cost multiplier", () -> {
            set("mana_cost_multiplier", 0.5);
            SpellCaster.clearCooldowns(player);
            check("half-cost fire bolt casts", SpellCaster.cast(player, DebugSpells.FIRE_BOLT, CastSource.PLAYER).succeeded(), "");
            close("half-cost fire bolt spends 5", Mana.get(player), Mana.max(player) - 5, 0.01);
            set("mana_cost_multiplier", 1);
        });
        once("cooldown multiplier", () -> {
            set("cooldown_multiplier", 2);
            SpellCaster.clearCooldowns(player);
            SpellCaster.cast(player, DebugSpells.FIRE_BOLT, CastSource.PLAYER);
            check("cooldown doubled to 80", SpellCaster.cooldown(player, DebugSpells.FIRE_BOLT) == 80,
                    SpellCaster.cooldown(player, DebugSpells.FIRE_BOLT));
            set("cooldown_multiplier", 0);
            SpellCaster.clearCooldowns(player);
            SpellCaster.cast(player, DebugSpells.FIRE_BOLT, CastSource.PLAYER);
            check("cooldown multiplier 0 leaves no cooldown", SpellCaster.cooldown(player, DebugSpells.FIRE_BOLT) == 0,
                    SpellCaster.cooldown(player, DebugSpells.FIRE_BOLT));
            set("cooldown_multiplier", 1);
            SpellCaster.clearCooldowns(player);
        });
        once("chant time multiplier", () -> {
            set("chant_time_multiplier", 0.5);
            DebugSpells.LOG.clear();
            check("half chant thunder starts", SpellCaster.cast(player, DebugSpells.THUNDER, CastSource.PLAYER).succeeded(), "");
        });
        waitTicks(11);
        once("half chant resolved", () -> {
            check("half chant (10 ticks) resolved", DebugSpells.LOG.contains("thunder_strike:end:COMPLETED"), DebugSpells.LOG);
            set("chant_time_multiplier", 0);
            SpellCaster.clearCooldowns(player);
            DebugSpells.LOG.clear();
            SpellCaster.cast(player, DebugSpells.THUNDER, CastSource.PLAYER);
            check("zero chant resolves immediately", DebugSpells.LOG.contains("thunder_strike:end:COMPLETED")
                    && !SpellCaster.isCasting(player), DebugSpells.LOG);
            set("chant_time_multiplier", 1);
            SpellCaster.clearCooldowns(player);
        });

        // ---- spell cores
        once("core instant", () -> {
            Mana.set(player, Mana.max(player));
            player.setItemInHand(InteractionHand.MAIN_HAND, withCount(ModItems.core(DebugSpells.FIRE_BOLT, false), 2));
            use();
            check("core cast consumes one core", player.getMainHandItem().getCount() == 1, player.getMainHandItem());
            close("ordinary core spends mana", Mana.get(player), Mana.max(player) - 10, 0.01);
            check("core cast applies no cooldown", SpellCaster.cooldown(player, DebugSpells.FIRE_BOLT) == 0,
                    SpellCaster.cooldown(player, DebugSpells.FIRE_BOLT));
            Mana.set(player, Mana.max(player));
            player.setItemInHand(InteractionHand.MAIN_HAND, ModItems.core(DebugSpells.FIRE_BOLT, true));
            use();
            check("enchanted core consumed", player.getMainHandItem().isEmpty(), player.getMainHandItem());
            close("enchanted core spends no mana", Mana.get(player), Mana.max(player), 0.01);
            Mana.set(player, 5);
            player.setItemInHand(InteractionHand.MAIN_HAND, ModItems.core(DebugSpells.FIRE_BOLT, false));
            use();
            check("core without mana is kept", player.getMainHandItem().getCount() == 1, player.getMainHandItem());
            Mana.set(player, Mana.max(player));
        });
        once("core interrupted", () -> {
            player.setItemInHand(InteractionHand.MAIN_HAND, ModItems.core(DebugSpells.THUNDER, false));
            use();
            check("chant core is casting", SpellCaster.isCasting(player), "");
            SpellCaster.cancel(player);
            check("cancelled chant keeps the core", player.getMainHandItem().getCount() == 1, player.getMainHandItem());
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        });

        // ---- spell slots
        once("slots", () -> {
            var ids = List.of(DebugSpells.FIRE_BOLT.getId(), DebugSpells.THUNDER.getId(), DebugSpells.WATER_STREAM.getId(),
                    DebugSpells.EARTH_SPIKE.getId(), DebugSpells.ARCANE_NOVA.getId());
            for (int i = 0; i < ids.size(); i++) SpellSlots.set(player, i, Optional.of(ids.get(i)));
            SpellSlots.select(player, 1);
            SpellSlots.set(player, 7, Optional.of(DebugSpells.LINK_A.getId()));
            check("slot beyond count is stored", SpellSlots.get(player).spell(7).isPresent(), SpellSlots.get(player));
            SpellSlots.select(player, 9);
            check("select wraps to the slot count", SpellSlots.get(player).selected() == 4, SpellSlots.get(player).selected());
            SpellSlots.select(player, 1);
            SpellCaster.clearCooldowns(player);
            SpellCaster.cast(player, DebugSpells.WATER_STREAM, CastSource.COMMAND);
            SpellCaster.cancel(player);
            // Cooldown on slot 2 and too little mana for slot 4 (arcane nova costs 20).
            SpellCaster.cast(player, DebugSpells.FIRE_BOLT, CastSource.PLAYER);
            Mana.set(player, 15);
        });
        probe("slots_synced");
        probe("select_request");
        once("select applied", () -> check("server applied client select request", SpellSlots.get(player).selected() == 3,
                SpellSlots.get(player).selected()));
        probe("hud");
        once("three slots", () -> set("spell_slots", 3));
        probe("hud_three");
        once("restore slots", () -> set("spell_slots", 5));
        // Empty slots are not drawn: equip 0, 2 and 4 only, select 2.
        once("gaps", () -> {
            SpellSlots.set(player, 1, Optional.empty());
            SpellSlots.set(player, 3, Optional.empty());
            SpellSlots.select(player, 2);
        });
        probe("hud_gaps");
        // Let earlier casts and their ready flashes finish before observing a fresh cooldown transition.
        waitTicks(60);
        // Cooldown running out flashes the cell and chimes once.
        once("ready cast", () -> {
            SpellCaster.clearCooldowns(player);
            Mana.set(player, Mana.max(player));
            check("fire bolt cast for ready flash", SpellCaster.cast(player, DebugSpells.FIRE_BOLT, CastSource.PLAYER).succeeded(), "");
        });
        probe("ready_flash");
        once("empty", () -> {
            for (int i = 0; i < 8; i++) SpellSlots.set(player, i, Optional.empty());
        });
        probe("hud_empty");
        once("refill", () -> {
            var ids = List.of(DebugSpells.FIRE_BOLT.getId(), DebugSpells.THUNDER.getId(), DebugSpells.WATER_STREAM.getId(),
                    DebugSpells.EARTH_SPIKE.getId(), DebugSpells.ARCANE_NOVA.getId());
            for (int i = 0; i < ids.size(); i++) SpellSlots.set(player, i, Optional.of(ids.get(i)));
            SpellSlots.select(player, 3);
            Mana.set(player, 15);
        });
        waitTicks(4);
        probe("codex");
        probe("wheel");
        probe("creative");
        probe("rarity");
        once("done", () -> serverDone = true);
    }

    // ------------------------------------------------------------------ client probes

    /** Returns true when the probe is finished. Runs every client tick while active. */
    private boolean runProbe(Minecraft mc, String probe, int tick) throws Exception {
        switch (probe) {
            case "slots_synced" -> {
                SpellSlots slots = SpellSlots.get(mc.player);
                check("client receives slots", slots.spell(0).equals(Optional.of(DebugSpells.FIRE_BOLT.getId()))
                        && slots.selected() == 1, slots);
                return true;
            }
            case "select_request" -> {
                if (tick == 0) SpellSlots.requestSelect(3);
                return tick >= 3;
            }
            case "hud", "hud_three" -> {
                if (tick < 6) return false;
                int slots = SpellSlots.count(mc.player);
                int gw = mc.getWindow().getGuiScaledWidth(), gh = mc.getWindow().getGuiScaledHeight();
                int bx = SpellBarHud.originX(gw, slots, mc.player), by = SpellBarHud.originY(gw, gh, slots, mc.player);
                check(probe + " bar clears the hotbar and the chat", bx + SpellBarHud.width(slots) <= gw / 2 - 91
                        ? by >= gh - 40 : by + SpellBarHud.height() <= gh - 40, bx + "," + by);
                check(probe + " slot count " + slots, slots == (probe.equals("hud") ? 5 : 3), slots);
                check(probe + " all slots equipped are shown", SpellBarHud.visibleSlots(mc.player).size() == slots,
                        SpellBarHud.visibleSlots(mc.player));
                check(probe + " bar width even", SpellBarHud.width(slots) % 2 == 0, SpellBarHud.width(slots));
                evidence.put(probe + "Bounds", bx + "," + by + " " + SpellBarHud.width(slots) + "x" + SpellBarHud.height());
                shot(mc, "codex-" + probe + "-client.png");
                return true;
            }
            case "hud_gaps" -> {
                if (tick < 4) return false;
                var visible = SpellBarHud.visibleSlots(mc.player);
                check("gaps: only equipped slots shown", visible.equals(List.of(0, 2, 4)), visible);
                check("gaps: bar width for 3 cells", SpellBarHud.width(visible.size()) == SpellBarHud.width(3), visible.size());
                check("scroll steps over empty slots", SpellKeys.step(0, 1, visible) == 2 && SpellKeys.step(4, 1, visible) == 0
                        && SpellKeys.step(0, -1, visible) == 4, visible);
                check("scroll from an empty slot finds the next equipped", SpellKeys.step(1, 1, visible) == 2
                        && SpellKeys.step(3, -1, visible) == 2, visible);
                var wheel = new SpellWheelScreen(null, visible, 2);
                check("wheel sectors map to equipped slots", wheel.slotOf(0) == 0 && wheel.slotOf(1) == 2 && wheel.slotOf(2) == 4, "");
                shot(mc, "codex-hud_gaps-client.png");
                return true;
            }
            case "ready_flash" -> {
                var fire = DebugSpells.FIRE_BOLT.getId();
                long now = mc.level.getGameTime();
                if (tick == 0) {
                    readyBaseline = ClientSpellState.readySounds();
                    readySeen = -1;
                    return false;
                }
                if (tick == 3) check("cooldown visible before ready", ClientSpellState.cooldown(fire).isPresent(), "");
                if (readySeen < 0) {
                    if (ClientSpellState.readyFlash(fire, now, 0.5f) > 0) {
                        readySeen = tick;
                        check("ready flash starts when the cooldown ends", ClientSpellState.cooldown(fire).isEmpty(), "");
                        check("ready chime played once", ClientSpellState.readySounds() == readyBaseline + 1,
                                ClientSpellState.readySounds() - readyBaseline);
                    }
                    return false;
                }
                if (tick == readySeen + 4) shot(mc, "codex-ready-flash-client.png");
                if (tick < readySeen + ClientSpellState.READY_FLASH_TICKS + 2) return false;
                check("ready flash fades", ClientSpellState.readyFlash(fire, now, 0) == 0, "");
                check("no extra chime", ClientSpellState.readySounds() == readyBaseline + 1,
                        ClientSpellState.readySounds() - readyBaseline);
                return true;
            }
            case "hud_empty" -> {
                if (tick < 4) return false;
                check("nothing equipped: bar hidden", SpellBarHud.visibleSlots(mc.player).isEmpty(),
                        SpellBarHud.visibleSlots(mc.player));
                shot(mc, "codex-hud_empty-client.png");
                return true;
            }
            case "codex" -> {
                var holder = DebugSpells.FIRE_BOLT;
                if (tick == 0) {
                    mc.setScreen(new SpellCodexScreen(Spells.REGISTRY.getHolder(holder.getId()).orElseThrow()));
                    return false;
                }
                if (tick < 8) return false;
                check("codex screen open", mc.screen instanceof SpellCodexScreen, mc.screen);
                var spell = holder.get();
                check("codex description from lang", SpellText.description(spell).map(Component::getString)
                        .filter(s -> s.contains("火焰弹") || s.contains("bolt")).isPresent(), SpellText.description(spell));
                check("own spell icon used", SpellIcons.texture(spell).getPath().equals("textures/gui/spell/fire_bolt.png"),
                        SpellIcons.texture(spell));
                check("element icon fallback", SpellIcons.texture(DebugSpells.THUNDER.get()).getPath().contains("elements/lightning"),
                        SpellIcons.texture(DebugSpells.THUNDER.get()));
                check("arcane icon fallback", SpellIcons.texture(DebugSpells.ARCANE_NOVA.get()).equals(SpellIcons.ARCANE),
                        SpellIcons.texture(DebugSpells.ARCANE_NOVA.get()));
                check("level shown as roman", SpellText.level(spell).getString().equals("I / V"), SpellText.level(spell).getString());
                var scaled = new SpellText.Scale(0.8, 0.5, 0.8);
                check("actual mana 8", SpellText.mana(spell, scaled).getString().equals("8"), SpellText.mana(spell, scaled).getString());
                check("actual cooldown 1.6s", SpellText.cooldown(spell, scaled).getString().contains("1.6"),
                        SpellText.cooldown(spell, scaled).getString());
                check("actual chant 0.5s", SpellText.chant(DebugSpells.THUNDER.get(), scaled).getString().contains("0.5"),
                        SpellText.chant(DebugSpells.THUNDER.get(), scaled).getString());
                shot(mc, "codex-screen-client.png");
                mc.setScreen(new SpellCodexScreen(Spells.REGISTRY.getHolder(DebugSpells.WATER_STREAM.getId()).orElseThrow()));
                return true;
            }
            case "wheel" -> {
                if (tick == 0) {
                    shot(mc, "codex-screen-channel-client.png");
                    mc.setScreen(new SpellWheelScreen(null, SpellBarHud.visibleSlots(mc.player), SpellSlots.get(mc.player).selected(5)));
                    return false;
                }
                if (tick < 8) return false;
                if (tick == 8) {
                    check("wheel top sector 0", sectorAt(0, -60) == 0, sectorAt(0, -60));
                    check("wheel right sector 1", sectorAt(60, -15) == 1, sectorAt(60, -15));
                    check("wheel centre is no sector", sectorAt(5, 5) == -1, sectorAt(5, 5));
                    check("wheel stays open without hold key", mc.screen instanceof SpellWheelScreen, mc.screen);
                    shot(mc, "codex-wheel-client.png");
                    ((SpellWheelScreen) mc.screen).forceHover(1);
                    return false;
                }
                if (tick < 14) return false;
                check("wheel shows forced hover", ((SpellWheelScreen) mc.screen).hovered() == 1,
                        ((SpellWheelScreen) mc.screen).hovered());
                shot(mc, "codex-wheel-hover-client.png");
                mc.setScreen(null);
                return true;
            }
            case "creative" -> {
                var params = new net.minecraft.world.item.CreativeModeTab.ItemDisplayParameters(
                        mc.player.connection.enabledFeatures(), true, mc.level.registryAccess());
                CreativeModeTabs.tryRebuildTabContents(params.enabledFeatures(), true, params.holders());
                var tab = ModItems.SPELL_TAB.get();
                int spells = Spells.REGISTRY.size();
                check("tab has codex + 2 cores per spell", tab.getDisplayItems().size() == spells * 3,
                        tab.getDisplayItems().size() + " for " + spells);
                check("tab has a search bar", tab.hasSearchBar(), "");
                check("creative books and cores all carry maximum level", tab.getDisplayItems().stream().allMatch(stack ->
                        ModItems.spellLevel(stack) == ModItems.spellOf(stack).orElseThrow().value().properties().maxLevel()), "");
                check("search includes spell items", tab.getSearchTabDisplayItems().size() == spells * 3,
                        tab.getSearchTabDisplayItems().size());
                ItemStack codex = ModItems.codex(DebugSpells.FIRE_BOLT);
                check("codex named after its spell", codex.getHoverName().getString().contains("火焰弹")
                        || codex.getHoverName().getString().contains("Fire"), codex.getHoverName().getString());
                List<Component> tip = codex.getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.NORMAL);
                evidence.put("codexTooltip", tip.stream().map(Component::getString).toList());
                check("codex tooltip lists mana and cooldown", tip.stream().map(Component::getString)
                        .anyMatch(s -> s.contains("10") && s.contains("2")), evidence.get("codexTooltip"));
                ItemStack enchanted = ModItems.core(DebugSpells.FIRE_BOLT, true);
                List<Component> coreTip = enchanted.getTooltipLines(Item.TooltipContext.of(mc.level), mc.player, TooltipFlag.NORMAL);
                evidence.put("enchantedCoreTooltip", coreTip.stream().map(Component::getString).toList());
                check("enchanted core has glint", enchanted.hasFoil(), "");
                check("enchanted core tooltip says no mana", coreTip.stream().map(Component::getString)
                        .anyMatch(s -> s.contains("不消耗魔力") || s.contains("No mana")), evidence.get("enchantedCoreTooltip"));
                check("codex name uses rarity colour", codex.getHoverName().getStyle().getColor() != null
                        && codex.getHoverName().getStyle().getColor().getValue() == com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellRarity.D.rgb(),
                        codex.getHoverName().getStyle().getColor());
                check("codex model index fire = 4", ModItems.elementModelIndex(DebugSpells.FIRE_BOLT.get()) == 4, "");
                check("codex model index arcane = 0", ModItems.elementModelIndex(DebugSpells.ARCANE_NOVA.get()) == 0, "");
                return true;
            }
            case "rarity" -> {
                if (tick == 0) {
                    // Tooltips of the six debug spells side by side, one rarity each, for a visual colour check.
                    List<ItemStack> stacks = Spells.REGISTRY.holders()
                            .sorted(java.util.Comparator.comparing(h -> h.value().properties().rarity()))
                            .map(h -> (ItemStack) ModItems.codex(h)).toList();
                    var rarities = stacks.stream().map(st -> ModItems.spellOf(st).orElseThrow().value().properties().rarity()).toList();
                    evidence.put("rarities", rarities.stream().map(Enum::name).toList());
                    check("debug spells cover all six rarities", rarities.stream().distinct().count() == 6, rarities);
                    mc.setScreen(new RarityPreviewScreen(stacks));
                    return false;
                }
                if (tick < 6) return false;
                shot(mc, "codex-rarity-client.png");
                mc.setScreen(null);
                return true;
            }
            default -> throw new IllegalStateException(probe);
        }
    }

    private static int sectorAt(double dx, double dy) {
        try {
            var method = SpellWheelScreen.class.getDeclaredMethod("sectorAt", double.class, double.class, int.class);
            method.setAccessible(true);
            return (int) method.invoke(null, dx, dy, 5);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException(error);
        }
    }

    // ------------------------------------------------------------------ helpers

    private void use() {
        player.getMainHandItem().getItem().use(player.level(), player, InteractionHand.MAIN_HAND);
    }

    private static ItemStack withCount(ItemStack stack, int count) {
        stack.setCount(count);
        return stack;
    }

    private void set(String path, double value) {
        player.getAttribute(ModAttributes.get(path)).setBaseValue(value);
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
            } else if (++stepTicks > 400) {
                throw new AssertionError("step stuck: " + current.name());
            }
        } catch (Throwable error) {
            record("server step " + stepIndex + " " + steps.get(stepIndex).name(), false, error.toString());
            LogUtils.getLogger().error("Codex smoke server failure", error);
            serverDone = true;
        }
    }

    private void clientTick(ClientTickEvent.Post event) {
        if (finished) return;
        Minecraft mc = Minecraft.getInstance();
        try {
            if (System.nanoTime() > deadline) throw new AssertionError("timeout at step " + stepIndex);
            // Run in Simplified Chinese (the project's main language) so Chinese text widths are checked.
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
            mc.player.setYRot(0);
            mc.player.setXRot(12);
            String probe = clientProbe;
            if (probe != null) {
                if (runProbe(mc, probe, probeTicks++)) {
                    probeTicks = 0;
                    clientProbe = null;
                }
            }
            if (serverDone) finish(mc);
        } catch (Throwable error) {
            record("client fatal", false, error.toString());
            LogUtils.getLogger().error("Codex smoke client failure", error);
            finish(mc);
        }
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
        LogUtils.getLogger().info("Codex smoke {}: {} {}", ok ? "PASS" : "FAIL", name, ok ? "" : detail);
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
        synchronized (this) {
            boolean passed = !checks.isEmpty() && checks.stream().allMatch(c -> c.get("status").equals("passed"))
                    && stepIndex >= steps.size();
            report.put("status", passed ? "passed" : "failed");
            report.put("completedAt", Instant.now().toString());
            report.put("stepsCompleted", stepIndex + "/" + steps.size());
            report.put("checks", new ArrayList<>(checks));
        }
        report.put("evidence", evidence);
        try (var w = Files.newBufferedWriter(mc.gameDirectory.toPath().resolve("codex-smoke-report.json"), StandardCharsets.UTF_8)) {
            new GsonBuilder().setPrettyPrinting().create().toJson(report, w);
        } catch (Exception e) {
            LogUtils.getLogger().error("codex report", e);
        }
        if (mc.level != null) mc.level.disconnect();
        mc.disconnect();
        mc.stop();
    }
}
