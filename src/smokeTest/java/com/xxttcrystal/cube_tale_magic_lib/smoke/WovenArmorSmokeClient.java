package com.xxttcrystal.cube_tale_magic_lib.smoke;

import com.google.gson.GsonBuilder;
import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import com.xxttcrystal.cube_tale_magic_lib.item.WovenArmor;
import com.xxttcrystal.cube_tale_magic_lib.mana.Mana;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.CombatRules;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.EquipmentSlotGroup;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Only the four equipment sets. Uses a disposable integrated world and no cursor input. */
final class WovenArmorSmokeClient {
    private static final List<EquipmentSlot> SLOTS = List.of(
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);
    private static final List<Integer> DURABILITY = List.of(363, 528, 495, 429);
    private static final List<String> VIEWS = List.of("front", "side", "back", "angle", "stride",
            "look-down", "look-up", "crouch", "crouch-side", "removed", "mixed", "split", "refitted");
    private record Loadout(String name, double armor, double toughness, int mana, double power, int... sets) {}
    private static final List<Loadout> TESTS = List.of(
            new Loadout("astral", 13, 4, 260, 1.16, 0, 0, 0, 0),
            new Loadout("aegis", 16, 6, 212, 1.10, 1, 1, 1, 1),
            new Loadout("vermilion", 13, 4, 260, 1.16, 2, 2, 2, 2),
            new Loadout("brand", 16, 6, 212, 1.10, 3, 3, 3, 3),
            new Loadout("aegis helmet", 2.5, 1.5, 128, 1.025, 1, -1, -1, -1),
            new Loadout("aegis chest", 6.5, 1.5, 128, 1.025, -1, 1, -1, -1),
            new Loadout("brand helmet", 2.5, 1.5, 128, 1.025, 3, -1, -1, -1),
            new Loadout("brand chest", 6.5, 1.5, 128, 1.025, -1, 3, -1, -1),
            new Loadout("mixed at base power 2", 14.5, 5, 236, 2.26, 1, 2, 3, 0),
            new Loadout("removed and held", 0, 0, 100, 1, -1, -1, -1, -1));

    private final List<Map<String, Object>> checks = new ArrayList<>();
    private final List<RemotePlayer> models = new ArrayList<>();
    private final long deadline = System.nanoTime() + 240_000_000_000L;
    private CompletableFuture<Void> pending = CompletableFuture.completedFuture(null);
    private boolean started, finished;
    private int delay = 90, phase = -1;

    private final boolean[][] verified = new boolean[VIEWS.size()][4];
    private int currentView = -1;
    private boolean skinOptions = true;

    private void inspectModel(RenderLivingEvent.Pre<?, ?> event) {
        if (currentView < 0 || finished || !(event.getRenderer().getModel() instanceof PlayerModel<?> model)) return;
        int slot = models.indexOf(event.getEntity());
        if (slot < 0 || verified[currentView][slot]) return;
        String view = VIEWS.get(currentView);
        boolean expectHat = view.equals("removed") || view.equals("mixed") && slot == 0
                || view.equals("split") && slot >= 2;
        boolean hasBodyLayers = model.leftPants.visible && model.rightPants.visible && model.jacket.visible
                && model.leftSleeve.visible && model.rightSleeve.visible;
        check(view + " " + TESTS.get(slot).name + " base head, hat=" + model.hat.visible + " and body layers",
                model.head.visible && model.hat.visible == expectHat && hasBodyLayers
                        && model.crouching == view.startsWith("crouch"));
        verified[currentView][slot] = true;
    }

    WovenArmorSmokeClient() {
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::inspectModel);
    }

    private void tick(ClientTickEvent.Post event) {
        if (finished) return;
        var mc = Minecraft.getInstance();
        try {
            if (System.nanoTime() > deadline) throw new AssertionError("timeout at " + phase);
            if (!started && mc.getOverlay() == null && mc.screen != null && (mc.screen instanceof TitleScreen
                    || mc.screen.getClass().getSimpleName().equals("AccessibilityOnboardingScreen"))) {
                started = true;
                mc.options.pauseOnLostFocus = false;
                mc.options.guiScale().set(3);
                mc.options.fov().set(30);
                mc.options.bobView().set(false);
                mc.options.hideGui = true;
                mc.resizeDisplay();
                String world = "woven-armor-" + UUID.randomUUID();
                mc.createWorldOpenFlows().createFreshLevel(world,
                        new LevelSettings(world, GameType.SURVIVAL, false, Difficulty.PEACEFUL, true,
                                new GameRules(), WorldDataConfiguration.DEFAULT),
                        new WorldOptions(7L, false, false),
                        a -> a.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                                .value().createWorldDimensions(), new TitleScreen());
            }
            var server = mc.getSingleplayerServer();
            if (currentView >= 0 && VIEWS.get(currentView).equals("stride")) {
                for (var model : models) model.walkAnimation.update(0.78F, 1);
            }
            if (server == null || mc.level == null || mc.player == null || mc.getOverlay() != null
                    || (mc.screen != null && !(mc.screen instanceof CreativeModeInventoryScreen))
                    || !pending.isDone() || --delay > 0) return;
            pending.join();
            var uuid = mc.player.getUUID();
            if (phase == -1) {
                checkPieces();
                pending = server.submit(() -> equip(server.getPlayerList().getPlayer(uuid), TESTS.getFirst()));
            } else if (phase < TESTS.size()) {
                int i = phase;
                var test = TESTS.get(i);
                attributes(mc.player, test, "client");
                pending = server.submit(() -> {
                    var player = server.getPlayerList().getPlayer(uuid);
                    attributes(player, test, "server");
                    hit(player, test.name, (float) test.armor, (float) test.toughness, false);
                    if (i == 1) hit(player, "armor bypass", 0, 0, true);
                    if (i + 1 < TESTS.size()) {
                        equip(player, TESTS.get(i + 1));
                        if (i + 1 == TESTS.size() - 2) player.getAttribute(ModAttributes.get("spell_power")).setBaseValue(2);
                        if (i + 1 == TESTS.size() - 1) {
                            player.getAttribute(ModAttributes.get("spell_power")).setBaseValue(1);
                            player.setItemSlot(EquipmentSlot.MAINHAND, WovenArmor.OUTFITS.get(1).pieces().getFirst().get().getDefaultInstance());
                        }
                    } else {
                        player.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
                        player.getAttribute(Attributes.ARMOR).setBaseValue(2.5);
                        hit(player, "unrelated fraction still floors", 2, 0, false);
                        player.getAttribute(Attributes.ARMOR).setBaseValue(0);
                        stage(player);
                    }
                });
            } else {
                int view = phase - TESTS.size();
                if (view == 0) lineup(mc);
                if (view > 0 && view <= VIEWS.size()) shot(mc, VIEWS.get(view - 1));
                if (view < VIEWS.size()) pose(view);
                else if (view == VIEWS.size()) openTab(mc);
                else {
                    shot(mc, "equipment");
                    finish(mc);
                }
            }
            phase++;
            delay = phase == TESTS.size() ? 45 : 12;
        } catch (Throwable e) {
            LogUtils.getLogger().error("Woven armor smoke at phase " + phase, e);
            checks.add(Map.of("name", "phase " + phase, "status", "failed", "error", e.toString()));
            finish(mc);
        }
    }

    private void checkPieces() {
        var tags = List.of(ItemTags.HEAD_ARMOR, ItemTags.CHEST_ARMOR, ItemTags.LEG_ARMOR, ItemTags.FOOT_ARMOR);
        for (var set : WovenArmor.OUTFITS) {
            boolean battle = set.name().equals("aegis") || set.name().equals("brand");
            var defense = battle ? List.of(2.5, 6.5, 5.0, 2.0) : List.of(2.0, 5.0, 4.0, 2.0);
            for (int j = 0; j < 4; j++) {
                var item = set.pieces().get(j).get();
                var stack = item.getDefaultInstance();
                check(set.name() + " " + item.getType().getName() + " slot, tag, durability, name",
                        item.getEquipmentSlot() == SLOTS.get(j) && stack.is(tags.get(j))
                                && stack.getMaxDamage() == DURABILITY.get(j)
                                && !stack.getHoverName().getString().equals(item.getDescriptionId()));
                var expected = Map.of(Attributes.ARMOR, defense.get(j), Attributes.ARMOR_TOUGHNESS, battle ? 1.5 : 1.0,
                        ModAttributes.get("max_mana"), battle ? 28.0 : 40.0, ModAttributes.get("spell_power"), battle ? .025 : .04);
                var modifiers = stack.getAttributeModifiers().modifiers();
                var slot = EquipmentSlotGroup.bySlot(SLOTS.get(j));
                check(set.name() + " " + item.getType().getName() + " four slot modifiers",
                        modifiers.size() == 4 && modifiers.stream().map(entry -> entry.attribute()).distinct().count() == 4
                        && modifiers.stream().allMatch(entry -> entry.slot() == slot
                                && expected.get(entry.attribute()) == entry.modifier().amount()
                                && entry.modifier().operation() == (entry.attribute().equals(ModAttributes.get("spell_power"))
                                        ? AttributeModifier.Operation.ADD_MULTIPLIED_BASE : AttributeModifier.Operation.ADD_VALUE)));
            }
        }
    }

    private static void equip(LivingEntity wearer, Loadout test) {
        for (int j = 0; j < 4; j++) {
            int set = test.sets[j];
            wearer.setItemSlot(SLOTS.get(j), set < 0 ? ItemStack.EMPTY
                    : WovenArmor.OUTFITS.get(set).pieces().get(j).get().getDefaultInstance());
        }
    }

    private void attributes(LivingEntity wearer, Loadout test, String side) {
        double armor = wearer.getAttributeValue(Attributes.ARMOR);
        double toughness = wearer.getAttributeValue(Attributes.ARMOR_TOUGHNESS);
        double power = ModAttributes.value(wearer, "spell_power");
        double mana = Mana.max(wearer);
        check(side + " " + test.name + " armor=" + armor + " toughness=" + toughness + " mana=" + mana + " power=" + power,
                armor == test.armor && toughness == test.toughness && mana == test.mana && Math.abs(power - test.power) < 1e-6);
    }

    private void hit(ServerPlayer player, String name, float armor, float toughness, boolean bypass) {
        var source = bypass ? player.damageSources().generic() : player.damageSources().cactus();
        float expected = bypass ? 4 : CombatRules.getDamageAfterAbsorb(player, 4, source, armor, toughness);
        player.invulnerableTime = 0;
        player.setHealth(player.getMaxHealth());
        boolean hurt = player.hurt(source, 4);
        float actual = player.getMaxHealth() - player.getHealth();
        check(name + " damage=" + actual + " expected=" + expected, hurt && Math.abs(actual - expected) < 1e-4);
        player.setHealth(player.getMaxHealth());
    }

    private static void stage(ServerPlayer player) {
        player.setGameMode(GameType.CREATIVE);
        var level = player.serverLevel();
        level.setDayTime(6000);
        for (int x = -9; x <= 9; x++) {
            for (int z = -5; z <= 10; z++) {
                var floor = z == 1 || z == -1 ? Blocks.POLISHED_ANDESITE : Blocks.SMOOTH_STONE;
                level.setBlockAndUpdate(new BlockPos(x, 0, z), floor.defaultBlockState());
            }
            for (int y = 1; y <= 7; y++) {
                var block = y == 1 ? Blocks.SMOOTH_QUARTZ : Blocks.LIGHT_GRAY_CONCRETE;
                level.setBlockAndUpdate(new BlockPos(x, y, -4), block.defaultBlockState());
            }
        }
        player.teleportTo(0.5, 1, 9);
    }

    private void lineup(Minecraft mc) {
        for (int i = 0; i < 4; i++) {
            // Vanilla slim and wide skins, with no network profile lookup.
            var profile = new GameProfile(new UUID(0, 18L * (i + 1) + (i % 2 == 0 ? 0 : 15)), "Outfit" + i);
            var model = new RemotePlayer(mc.level, profile) {
                @Override public boolean isModelPartShown(PlayerModelPart part) {
                    return part != PlayerModelPart.HAT || skinOptions || getId() == -200;
                }
            };
            model.setId(-200 - i);
            model.moveTo(0.5 + (i - 1.5) * 1.5, 1, 0.5, 0, 0);
            model.setNoGravity(true);
            model.setOnGround(true);
            equip(model, TESTS.get(i));
            mc.level.addEntity(model);
            models.add(model);
        }
        var camera = EntityType.MARKER.create(mc.level);
        camera.moveTo(0.5, 2.55, 7, 180, 4.5F);
        mc.setCameraEntity(camera);
    }

    private void pose(int view) {
        currentView = view;
        String name = VIEWS.get(view);
        skinOptions = !name.equals("mixed");
        boolean crouching = name.startsWith("crouch");
        float yaw = switch (name) {
            case "side", "crouch-side" -> 90;
            case "back" -> 180;
            case "angle", "crouch" -> -28;
            case "stride" -> 42;
            default -> 0;
        };
        for (int i = 0; i < models.size(); i++) {
            RemotePlayer model = models.get(i);
            equip(model, TESTS.get(i));
            // Render two players of each arm width, one with a hood and one without, in the same frame.
            if (name.equals("removed") || name.equals("mixed") && i == 1 || name.equals("split") && i >= 2)
                model.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
            if (name.equals("mixed") && i == 0)
                model.setItemSlot(EquipmentSlot.HEAD, Items.DIAMOND_HELMET.getDefaultInstance());
            model.setShiftKeyDown(crouching);
            model.setPose(crouching ? Pose.CROUCHING : Pose.STANDING);
            model.xRotO = switch (name) {
                case "look-down" -> 32;
                case "look-up" -> -38;
                case "crouch", "crouch-side" -> 22;
                default -> 0;
            };
            model.setXRot(model.xRotO);
            model.setYRot(yaw);
            model.yBodyRotO = model.yBodyRot = model.yHeadRotO = model.yHeadRot = yaw;
            if (name.equals("stride")) model.walkAnimation.update(0.78F, 1);
        }
    }

    private void openTab(Minecraft mc) throws ReflectiveOperationException {
        var tab = WovenArmor.TAB.get();
        var selected = CreativeModeInventoryScreen.class.getDeclaredField("selectedTab");
        selected.setAccessible(true);
        selected.set(null, tab);
        mc.options.hideGui = false;
        var screen = new CreativeModeInventoryScreen(mc.player, mc.player.connection.enabledFeatures(), false);
        mc.setScreen(screen);
        var expected = WovenArmor.OUTFITS.stream().flatMap(set -> set.pieces().stream()).map(p -> p.get()).toList();
        check("equipment tab contains exactly the 16 pieces in order", selected.get(null) == tab
                && expected.size() == 16 && screen.getMenu().items.stream().map(ItemStack::getItem).toList().equals(expected));
    }

    private void check(String name, boolean ok) {
        checks.add(Map.of("name", name, "status", ok ? "passed" : "failed"));
    }

    private static void shot(Minecraft mc, String view) throws Exception {
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(mc.gameDirectory.toPath().resolve(view + ".png"));
        }
    }

    private void finish(Minecraft mc) {
        finished = true;
        boolean passed = checks.size() == 65 + 4 * VIEWS.size() && checks.stream().allMatch(c -> "passed".equals(c.get("status")));
        try (var file = Files.newBufferedWriter(mc.gameDirectory.toPath().resolve("woven-armor-report.json"))) {
            new GsonBuilder().setPrettyPrinting().create().toJson(
                    Map.of("status", passed ? "passed" : "failed", "checks", checks), file);
        } catch (Exception e) {
            LogUtils.getLogger().error("Writing woven armor report", e);
        }
        if (mc.level != null) mc.level.disconnect();
        mc.disconnect();
        mc.stop();
    }
}
