package com.xxttcrystal.cube_tale_magic_lib.smoke;

import com.google.gson.GsonBuilder;
import com.mojang.logging.LogUtils;
import com.xxttcrystal.cube_tale_magic_lib.api.combat.OffensiveSnapshot;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastSource;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCaster;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellTarget;
import com.xxttcrystal.cube_tale_magic_lib.api.vitality.Vitality;
import com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells;
import com.xxttcrystal.cube_tale_magic_lib.effect.BleedingEffect;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes;
import com.xxttcrystal.cube_tale_magic_lib.api.damage.DamageBranch;
import com.xxttcrystal.cube_tale_magic_lib.api.damage.DamageClassification;
import com.xxttcrystal.cube_tale_magic_lib.api.damage.DamageHelper;
import com.xxttcrystal.cube_tale_magic_lib.api.damage.TrueDamageResistanceEvent;
import com.xxttcrystal.cube_tale_magic_lib.registry.DamageBranches;
import com.xxttcrystal.cube_tale_magic_lib.registry.ElementTypes;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModDamageTypes;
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
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.common.Mod;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

/** Dev-only smoke mod: real client, unique disposable save, and live vanilla hurt calls. */
@Mod(value = DamageSmokeMod.ID, dist = Dist.CLIENT)
public final class DamageSmokeMod {
    public static final String ID = "cube_tale_magic_lib_smoke";
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final List<ResourceKey<DamageType>> TYPES = List.of(
            ModDamageTypes.METAL, ModDamageTypes.WOOD, ModDamageTypes.WATER,
            ModDamageTypes.FIRE, ModDamageTypes.EARTH, ModDamageTypes.WIND,
            ModDamageTypes.LIGHTNING, ModDamageTypes.LIGHT, ModDamageTypes.DARK,
            ModDamageTypes.PHYSICAL, ModDamageTypes.MAGIC, ModDamageTypes.TRUE);
    private final List<Map<String, Object>> checks = new ArrayList<>();
    private final List<String> failures = new ArrayList<>();
    private final List<Pig> victims = new ArrayList<>();
    private final Map<UUID, Trace> traces = new LinkedHashMap<>();
    private final Map<String, Object> evidence = new LinkedHashMap<>();
    private final long deadline = System.nanoTime() + 240_000_000_000L;
    private final String worldName = "damage-smoke-" + Instant.now().toEpochMilli() + "-" + UUID.randomUUID();
    private boolean requestedWorld;
    private volatile boolean localConnected;
    private volatile boolean serverDone;
    private boolean finished;
    private int phase;
    private int shieldReadyTick;
    private UUID resistantVictim;
    private UUID nestedOuter;
    private Pig nestedInner;
    private DamageSource nestedSource;
    private AttributeTimedSmoke timedSmoke;

    public DamageSmokeMod(net.neoforged.bus.api.IEventBus modBus) {
        if (Boolean.getBoolean("ctml.handheldStudySmoke")) {
            new HandheldStudySmokeClient();
            return;
        }
        if (Boolean.getBoolean("ctml.jadeTooltipSmoke")) {
            new JadeTooltipSmokeClient();
            return;
        }
        if (Boolean.getBoolean("ctml.chantCancelSmoke")) {
            new ChantCancelSmokeClient();
            return;
        }
        if (Boolean.getBoolean("ctml.indicatorSmoke")) {
            new IndicatorSmokeClient();
            return;
        }
        if (Boolean.getBoolean("ctml.entityAiSmoke")) {
            new EntityAiSmokeClient();
            return;
        }
        if (Boolean.getBoolean("ctml.learningSmoke")) {
            new LearningSmokeClient();
            return;
        }
        if (Boolean.getBoolean("ctml.codexSmoke")) {
            new CodexSmokeClient();
            return;
        }
        if (Boolean.getBoolean("ctml.spellSmoke")) {
            new SpellSmokeClient();
            return;
        }
        if (Boolean.getBoolean("ctml.wovenArmorSmoke")) {
            new WovenArmorSmokeClient();
            return;
        }
        if (Boolean.getBoolean("ctml.manaSmoke")) {
            new ManaSmokeClient();
            return;
        }
        if (Boolean.getBoolean("ctml.damageNumberSmoke")) {
            new DamageNumberSmokeClient();
            return;
        }
        if (Boolean.getBoolean("ctml.remoteSmoke")) {
            new RemoteAttributeSmokeClient();
            return;
        }
        NeoForge.EVENT_BUS.addListener(this::clientTick);
        NeoForge.EVENT_BUS.addListener(this::serverTick);
        NeoForge.EVENT_BUS.addListener(this::incoming);
        NeoForge.EVENT_BUS.addListener(this::damagePre);
        NeoForge.EVENT_BUS.addListener(this::damagePost);
        NeoForge.EVENT_BUS.addListener(this::specialResistance);
    }

    private void clientTick(ClientTickEvent.Post event) {
        if (finished) return;
        Minecraft minecraft = Minecraft.getInstance();
        try {
            if (System.nanoTime() > deadline) {
                failures.add("Timed out waiting for the real client/integrated-world smoke sequence");
                finish(minecraft);
                return;
            }
            if (!requestedWorld && minecraft.getOverlay() == null && minecraft.screen != null
                    && (minecraft.screen instanceof TitleScreen
                    || minecraft.screen.getClass().getSimpleName().equals("AccessibilityOnboardingScreen"))) {
                requestedWorld = true;
                minecraft.options.pauseOnLostFocus = false;
                minecraft.options.onboardAccessibility = false;
                minecraft.options.renderDistance().set(2);
                minecraft.options.simulationDistance().set(5);
                minecraft.options.save();
                GameRules rules = new GameRules();
                minecraft.createWorldOpenFlows().createFreshLevel(worldName,
                        new LevelSettings(worldName, GameType.SURVIVAL, false, Difficulty.NORMAL,
                                true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(71524931L, false, false),
                        access -> access.registryOrThrow(Registries.WORLD_PRESET)
                                .getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),
                        new TitleScreen());
            }
            if (minecraft.level != null && minecraft.player != null && minecraft.getSingleplayerServer() != null) {
                localConnected = true;
            }
            if (serverDone) {
                test("client_registry_icons_and_translations", () -> {
                    require(minecraft.level != null && minecraft.player != null, "No logged-in client world/player");
                    for (var type : TYPES) {
                        minecraft.level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(type);
                    }
                    require(ElementTypes.REGISTRY.size() == 9, "Expected nine registered elements");
                    for (var element : ElementTypes.REGISTRY) {
                        require(minecraft.getResourceManager().getResource(element.icon()).isPresent(),
                                "Missing client icon " + element.icon());
                        require(!element.displayName().getString().equals(element.translationKey()),
                                "Missing client element translation " + element.translationKey());
                    }
                    for (var branch : DamageBranches.REGISTRY) {
                        require(!branch.displayName().getString().equals(branch.translationKey()),
                                "Missing client branch translation " + branch.translationKey());
                    }
                    evidence.put("clientLevelClass", minecraft.level.getClass().getName());
                    evidence.put("clientPlayerClass", minecraft.player.getClass().getName());
                    evidence.put("clientDamageTypeCount", minecraft.level.registryAccess()
                            .registryOrThrow(Registries.DAMAGE_TYPE).size());
                });
                test("client_framebuffer_capture", () -> {
                    var screenshot = minecraft.gameDirectory.toPath().resolve("damage-smoke-client.png");
                    try (var image = Screenshot.takeScreenshot(minecraft.getMainRenderTarget())) {
                        image.writeToFile(screenshot);
                    }
                    require(Files.size(screenshot) > 0, "Empty framebuffer image");
                });
                finish(minecraft);
            }
        } catch (Throwable error) {
            failures.add("client controller: " + error);
            LOGGER.error("Damage smoke client controller failed", error);
            finish(minecraft);
        }
    }

    private void serverTick(ServerTickEvent.Post event) {
        if (!localConnected || serverDone || finished) return;
        var server = event.getServer();
        if (server.isDedicatedServer()) return;
        if (server.getPlayerList().getPlayers().isEmpty()) return;
        ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
        // Vanilla grants a newly joined ServerPlayer sixty spawn-invulnerability ticks.
        if (player.tickCount < 85) return;
        ServerLevel level = player.serverLevel();
        try {
            if (phase == 0) {
                phase = 1;
                evidence.put("serverClass", server.getClass().getName());
                evidence.put("serverThread", Thread.currentThread().getName());
                evidence.put("serverLevelClass", level.getClass().getName());
                evidence.put("serverPlayerClass", player.getClass().getName());
                evidence.put("serverPlayerUuid", player.getUUID().toString());
                evidence.put("worldDimension", level.dimension().location().toString());
                evidence.put("worldGameTime", level.getGameTime());
                serverTests(level, player);
                new AttributeSmokeSuite(level, player, (name, task) -> test(name, task::run)).run();
                player.setGameMode(GameType.SURVIVAL);
                player.removeAllEffects();
                player.setHealth(player.getMaxHealth());
                player.setAbsorptionAmount(0);
                player.invulnerableTime = 0;
                for (var slot : EquipmentSlot.values()) player.setItemSlot(slot, ItemStack.EMPTY);
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.SHIELD));
                player.setYRot(0);
                player.setYHeadRot(0);
                player.startUsingItem(InteractionHand.MAIN_HAND);
                shieldReadyTick = server.getTickCount() + 8;
            } else if (phase == 1 && server.getTickCount() >= shieldReadyTick) {
                phase = 2;
                shieldTests(level, player);
                player.stopUsingItem();
                timedSmoke = new AttributeTimedSmoke(level, player, (name, task) -> test(name, task::run));
            } else if (phase == 2 && timedSmoke.tick()) {
                phase = 3;
                for (Pig pig : victims) pig.discard();
                evidence.put("liveVictimCount", victims.size());
                evidence.put("completedServerTick", server.getTickCount());
                serverDone = true;
            }
        } catch (Throwable error) {
            failures.add("server controller: " + error);
            LOGGER.error("Damage smoke server controller failed", error);
            if (timedSmoke != null) timedSmoke.close();
            for (Pig pig : victims) pig.discard();
            serverDone = true;
        }
    }

    private void serverTests(ServerLevel level, ServerPlayer player) {
        test("all_twelve_damage_types_and_default_leaf_nodes", () -> {
            for (var type : TYPES) {
                var source = DamageHelper.source(level, type);
                var expected = ResourceKey.create(DamageBranches.REGISTRY_KEY, type.location());
                require(source.branch().equals(expected), "Incorrect default leaf for " + type.location());
            }
            DamageClassification.validate(level.registryAccess());
        });
        test("vanilla_and_unknown_classification", () -> {
            require(DamageHelper.source(level, DamageTypes.ARROW).isPhysicalDamage(), "Arrow default");
            require(DamageHelper.source(level, DamageTypes.MAGIC).isMagicDamage(), "Magic default");
            require(DamageHelper.source(level, DamageTypes.ON_FIRE).branch().equals(DamageBranches.FIRE.getKey()),
                    "Vanilla on_fire default");
            var unknown = new DamageSource(Holder.direct(new DamageType("smoke_unknown", 0)));
            require(DamageClassification.branch(unknown).equals(DamageBranches.UNDEFINED.getKey()), "Unknown fallback");
        });
        test("element_ancestors_and_negative_physical_query", () -> {
            var source = DamageHelper.source(level, ModDamageTypes.FIRE);
            require(source.isElementalDamage() && source.isMagicDamage() && !source.isPhysicalDamage(), "Fire ancestors");
            require(DamageClassification.isInBranch(source, DamageBranches.ROOT.getKey()), "Fire root membership");
        });
        test("overrides_replace_defaults_without_changing_mechanics", () -> {
            var magic = DamageHelper.source(level, ModDamageTypes.PHYSICAL, DamageBranches.MAGIC.getKey());
            require(magic.isMagicDamage() && !magic.isPhysicalDamage(), "Magic must replace physical");
            var trueBranch = DamageHelper.source(level, ModDamageTypes.PHYSICAL, DamageBranches.TRUE.getKey());
            require(trueBranch.isTrueDamage() && !DamageClassification.usesTrueDamageRules(trueBranch), "Tree enabled mechanics");
            var trueType = DamageHelper.source(level, ModDamageTypes.TRUE, DamageBranches.PHYSICAL.getKey());
            require(trueType.isPhysicalDamage() && !trueType.isTrueDamage()
                    && DamageClassification.usesTrueDamageRules(trueType), "Type lost mechanics");
        });
        test("invalid_branch_is_rejected", () -> {
            var invalid = ResourceKey.<DamageBranch>create(DamageBranches.REGISTRY_KEY,
                    ResourceLocation.fromNamespaceAndPath(ID, "nonexistent"));
            boolean rejected = false;
            try { DamageHelper.source(level, ModDamageTypes.PHYSICAL, invalid); }
            catch (IllegalArgumentException expected) { rejected = true; }
            require(rejected, "Unregistered explicit branch was accepted");
        });
        test("physical_baseline_and_armor_mitigation", () -> {
            Pig plain = pig(level, player);
            float plainHealth = plain.getHealth();
            require(DamageHelper.hurt(plain, ModDamageTypes.PHYSICAL, 8), "Baseline hit rejected");
            close(plainHealth - plain.getHealth(), 8, "Baseline health loss");
            Pig armored = pig(level, player);
            armor(armored, false);
            float health = armored.getHealth();
            require(DamageHelper.hurt(armored, ModDamageTypes.PHYSICAL, 8), "Armor hit rejected");
            float loss = health - armored.getHealth();
            require(loss > 0 && loss < 8, "Armor failed to mitigate: " + loss);
        });
        test("magic_matches_vanilla_armor_and_resistance", () -> {
            for (var type : List.of(DamageTypes.MAGIC, DamageTypes.INDIRECT_MAGIC, ModDamageTypes.MAGIC)) {
                var source = DamageHelper.source(level, type);
                require(source.is(DamageTypeTags.BYPASSES_WOLF_ARMOR), type + " blocked by wolf armor");
                Pig armored = pig(level, player);
                armor(armored, false);
                float before = armored.getHealth();
                require(armored.hurt(source, 8), type + " armored hit rejected");
                close(before - armored.getHealth(), 8, type + " armor mitigation");
                Pig resistant = pig(level, player);
                armor(resistant, false);
                resistant.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 200, 0));
                before = resistant.getHealth();
                require(DamageHelper.hurt(resistant, type, 8), type + " Resistance hit rejected");
                close(before - resistant.getHealth(), 6.4F, type + " Resistance I");
                Pig enchanted = pig(level, player);
                armor(enchanted, true);
                before = enchanted.getHealth();
                require(DamageHelper.hurt(enchanted, type, 8), type + " Protection hit rejected");
                require(before - enchanted.getHealth() < 8, type + " ignored Protection");
            }
            var cross = DamageHelper.source(level, ModDamageTypes.PHYSICAL, DamageBranches.MAGIC.getKey());
            require(!cross.is(DamageTypeTags.BYPASSES_ARMOR), "Magic branch changed physical armor rules");
        });
        test("protection_and_resistance_mitigate_physical", () -> {
            Pig armorOnly = pig(level, player);
            armor(armorOnly, false);
            float first = armorOnly.getHealth();
            DamageHelper.hurt(armorOnly, ModDamageTypes.PHYSICAL, 8);
            float armorLoss = first - armorOnly.getHealth();
            Pig protectedPig = pig(level, player);
            armor(protectedPig, true);
            float second = protectedPig.getHealth();
            DamageHelper.hurt(protectedPig, ModDamageTypes.PHYSICAL, 8);
            require(second - protectedPig.getHealth() < armorLoss, "Protection enchantments did not mitigate");
            Pig resistant = pig(level, player);
            resistant.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 200, 1));
            float third = resistant.getHealth();
            DamageHelper.hurt(resistant, ModDamageTypes.PHYSICAL, 8);
            float loss = third - resistant.getHealth();
            require(loss > 0 && loss < 8, "Ordinary Resistance did not mitigate");
        });
        test("physical_consumes_absorption", () -> {
            Pig pig = pig(level, player);
            absorption(pig);
            float before = pig.getHealth();
            DamageHelper.hurt(pig, ModDamageTypes.PHYSICAL, 8);
            close(pig.getHealth(), before, "Yellow hearts should protect health");
            close(pig.getAbsorptionAmount(), 0, "Yellow hearts not consumed");
        });
        test("true_bypasses_mitigation_but_consumes_absorption", () -> {
            Pig pig = pig(level, player);
            armor(pig, true);
            pig.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 200, 4));
            absorption(pig);
            float before = pig.getHealth();
            require(DamageHelper.hurt(pig, ModDamageTypes.TRUE, 10), "True hit rejected");
            close(before - pig.getHealth(), 2, "Only damage beyond absorption reaches health");
            close(pig.getAbsorptionAmount(), 0, "True failed to consume yellow hearts");
        });
        test("bleed_pulse_uses_true_type_and_preserves_owner", () -> {
            Pig victim = pig(level, player);
            armor(victim, true);
            absorption(victim);
            victim.getAttribute(ModAttributes.get("dodge_chance")).setBaseValue(1);
            victim.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 200, 4));
            float before = victim.getHealth();
            BleedingEffect.apply(victim, player, OffensiveSnapshot.capture(player), 60);
            for (int i = 0; i < 19; i++) victim.tick();
            close(victim.getHealth(), before, "Premature pulse");
            victim.invulnerableTime = 18;
            victim.tick();
            close(victim.getHealth(), before - 1, "First pulse");
            close(victim.getAbsorptionAmount(), 8, "Bleed consumed absorption");
            var source = victim.getLastDamageSource();
            require(source != null && source.is(ModDamageTypes.TRUE) && source.getEntity() == player, "Lost pulse attribution");
            for (int i = 0; i < 20; i++) victim.tick();
            close(victim.getHealth(), before - 2, "Second pulse");
            close(victim.getAbsorptionAmount(), 8, "Second pulse consumed absorption");
        });
        test("bleed_preserves_motion_frames_and_chant_only", () -> {
            Pig caster = pig(level, player);
            Pig target = pig(level, player);
            target.moveTo(caster.getX() + 3, caster.getY(), caster.getZ());
            require(SpellCaster.cast(caster, DebugSpells.THUNDER, CastSource.MOB,
                    SpellTarget.EntityTarget.of(target)).succeeded(), "Chant did not start");
            var chant = SpellCaster.activeCast(caster).orElseThrow();
            BleedingEffect.apply(caster, player, OffensiveSnapshot.capture(player), 60);
            for (var motion : List.of(Vec3.ZERO, new Vec3(0.24, -0.12, 0.08))) {
                caster.setOnGround(true);
                caster.setDeltaMovement(motion);
                caster.hurtMarked = false;
                int frames = caster.invulnerableTime = motion == Vec3.ZERO ? 17 : 0;
                float before = caster.getHealth();
                bleedPulse(caster, 0);
                close(caster.getHealth(), before - 1, "Direct drain");
                require(caster.getDeltaMovement().equals(motion) && !caster.hurtMarked, "Knockback");
                require(caster.invulnerableTime == frames && caster.hurtTime == 0, "Changed hurt state");
                require(SpellCaster.activeCast(caster).orElseThrow() == chant, "Chant replaced");
            }
            require(caster.hurt(caster.damageSources().generic(), 1) && !SpellCaster.isCasting(caster),
                    "Ordinary damage should still interrupt");
        });
        test("bleed_preserves_player_chant_and_absorption", () -> {
            player.setGameMode(GameType.SURVIVAL);
            Pig attacker = pig(level, player);
            float before = player.getHealth();
            try {
                absorption(player);
                BleedingEffect.apply(player, attacker, OffensiveSnapshot.capture(attacker), 60);
                require(SpellCaster.cast(player, DebugSpells.THUNDER, CastSource.COMMAND,
                        SpellTarget.EntityTarget.of(attacker)).succeeded(), "Player chant did not start");
                var chant = SpellCaster.activeCast(player).orElseThrow();
                var motion = player.getDeltaMovement();
                bleedPulse(player, 0);
                close(player.getHealth(), before - 1, "Player health drain");
                close(player.getAbsorptionAmount(), 8, "Player absorption changed");
                require(player.getDeltaMovement().equals(motion), "Player knockback");
                require(SpellCaster.activeCast(player).orElseThrow() == chant, "Player chant replaced");
            } finally {
                SpellCaster.cancel(player);
                player.removeEffect(BleedingEffect.EFFECT);
                player.removeEffect(MobEffects.ABSORPTION);
                player.setHealth(before);
            }
        });
        test("bleed_respects_immunity_totem_and_critical_debt", () -> {
            Pig victim = pig(level, player);
            victim.setInvulnerable(true);
            victim.setHealth(1);
            bleedPulse(victim, 1);
            close(victim.getHealth(), 1, "Invulnerable target");
            victim.setInvulnerable(false);
            victim.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
            bleedPulse(victim, 1);
            require(victim.isAlive() && victim.getMainHandItem().isEmpty(), "Totem did not save victim");
            Pig reserve = pig(level, player);
            reserve.getAttribute(ModAttributes.get("critical_health")).setBaseValue(4);
            reserve.setHealth(1);
            BleedingEffect.apply(reserve, player, OffensiveSnapshot.capture(player), 100);
            bleedPulse(reserve, 1);
            require(Vitality.isCritical(reserve) && Vitality.getLogicalHealth(reserve) == -1, "First debt");
            bleedPulse(reserve, 1);
            require(Vitality.getLogicalHealth(reserve) == -3, "Existing debt lost");
            bleedPulse(reserve, 0);
            require(!reserve.isAlive() && reserve.getKillCredit() == player, "Lethal bleed attribution");
        });
        test("physical_type_with_true_branch_still_mitigates", () -> {
            Pig pig = pig(level, player);
            armor(pig, true);
            absorption(pig);
            float before = pig.getHealth();
            DamageHelper.hurt(pig, ModDamageTypes.PHYSICAL, DamageBranches.TRUE.getKey(), 8);
            close(pig.getHealth(), before, "Classification override enabled true mechanics");
            require(pig.getAbsorptionAmount() < 8, "Physical type stopped consuming yellow hearts");
        });
        test("true_type_with_physical_branch_keeps_true_mechanics", () -> {
            Pig pig = pig(level, player);
            armor(pig, true);
            absorption(pig);
            float before = pig.getHealth();
            DamageHelper.hurt(pig, ModDamageTypes.TRUE, DamageBranches.PHYSICAL.getKey(), 8);
            close(pig.getHealth(), before, "True type bypassed yellow hearts");
            close(pig.getAbsorptionAmount(), 0, "True type lost armor bypass");
        });
        test("invulnerable_entity_rejects_true_including_creative_attacker", () -> {
            Pig pig = pig(level, player);
            pig.setInvulnerable(true);
            float before = pig.getHealth();
            require(!DamageHelper.hurt(pig, ModDamageTypes.TRUE, 8), "Invulnerable entity was hurt");
            player.setGameMode(GameType.CREATIVE);
            var source = DamageHelper.source(level, ModDamageTypes.TRUE, null, player, player, null);
            require(!pig.hurt(source, 8), "Creative attribution bypassed explicit entity invulnerability");
            close(pig.getHealth(), before, "Invulnerable entity health changed");
        });
        test("creative_player_rejects_true", () -> {
            player.setGameMode(GameType.CREATIVE);
            float before = player.getHealth();
            require(!DamageHelper.hurt(player, ModDamageTypes.TRUE, 8), "Creative player was hurt");
            bleedPulse(player, 0);
            close(player.getHealth(), before, "Creative player health changed");
            player.setGameMode(GameType.SURVIVAL);
        });
        test("true_preserves_vanilla_hurt_cooldown", () -> {
            Pig pig = pig(level, player);
            float before = pig.getHealth();
            require(DamageHelper.hurt(pig, ModDamageTypes.TRUE, 4), "First hit rejected");
            require(!DamageHelper.hurt(pig, ModDamageTypes.TRUE, 4), "Equal immediate second hit bypassed cooldown");
            close(before - pig.getHealth(), 4, "Cooldown health loss");
        });
        test("true_lethal_hit_consumes_totem_and_preserves_life", () -> {
            Pig pig = pig(level, player);
            pig.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
            require(DamageHelper.hurt(pig, ModDamageTypes.TRUE, 100), "Lethal hit rejected");
            require(pig.isAlive() && pig.getHealth() > 0, "Totem did not preserve life");
            require(pig.getMainHandItem().isEmpty(), "Totem was not consumed");
            close(pig.getHealth(), 1, "Totem saved health");
        });
        test("true_ignores_legacy_resistance_hook", () -> {
            Pig pig = pig(level, player);
            resistantVictim = pig.getUUID();
            float before = pig.getHealth();
            DamageHelper.hurt(pig, ModDamageTypes.TRUE, 8);
            close(before - pig.getHealth(), 8, "Legacy resistance reduced true damage");
            resistantVictim = null;
            var probe = new TrueDamageResistanceEvent(pig, DamageHelper.source(level, ModDamageTypes.TRUE), 8);
            probe.setNewDamage(4);
            boolean rejected = false;
            try { probe.setNewDamage(5); } catch (IllegalArgumentException expected) { rejected = true; }
            require(rejected, "Later listener could increase remaining damage");
        });
        test("incoming_pre_post_keep_normal_source_and_branch", () -> {
            Pig pig = pig(level, player);
            var source = DamageHelper.source(level, ModDamageTypes.FIRE);
            Trace trace = observe(pig, source, DamageBranches.FIRE.getKey());
            require(pig.hurt(source, 1), "Normal observed hit rejected");
            trace.verify();
        });
        test("nested_cross_tree_hits_keep_source_attribution_position_and_isolation", () -> {
            Pig outer = pig(level, player);
            Pig inner = pig(level, player);
            Vec3 position = outer.position().add(0, 0, 2);
            var outerSource = DamageHelper.source(level, ModDamageTypes.PHYSICAL,
                    DamageBranches.MAGIC.getKey(), player, player, position);
            var innerSource = DamageHelper.source(level, ModDamageTypes.TRUE, DamageBranches.PHYSICAL.getKey());
            require(outerSource.getDirectEntity() == player && outerSource.getEntity() == player
                    && position.equals(outerSource.sourcePositionRaw()), "Attribution or raw position changed");
            Trace outerTrace = observe(outer, outerSource, DamageBranches.MAGIC.getKey());
            Trace innerTrace = observe(inner, innerSource, DamageBranches.PHYSICAL.getKey());
            nestedOuter = outer.getUUID();
            nestedInner = inner;
            nestedSource = innerSource;
            require(outer.hurt(outerSource, 1), "Outer hit rejected");
            outerTrace.verify();
            innerTrace.verify();
            require(outerSource.isMagicDamage() && !outerSource.isPhysicalDamage(), "Outer classification leaked");
            require(innerSource.isPhysicalDamage() && !innerSource.isTrueDamage(), "Inner classification leaked");
            nestedOuter = null;
        });
    }

    private void shieldTests(ServerLevel level, ServerPlayer player) {
        test("real_player_blocks_physical_with_raised_shield", () -> {
            require(player.isBlocking(), "Player did not raise shield after eight real server ticks");
            Vec3 front = shieldFront(player);
            var source = DamageHelper.source(level, ModDamageTypes.PHYSICAL, null, null, null, front);
            require(player.isDamageSourceBlocked(source), "Physical source is not in shield facing direction");
            float health = player.getHealth();
            player.hurt(source, 8);
            close(player.getHealth(), health, "Shield did not block physical damage");
        });
        test("magic_bypasses_raised_shield", () -> {
            require(player.isBlocking(), "Shield no longer raised");
            var source = DamageHelper.source(level, ModDamageTypes.MAGIC, null, null, null, shieldFront(player));
            require(!player.isDamageSourceBlocked(source), "Magic source was blocked");
        });
        test("true_bypasses_real_player_raised_shield", () -> {
            require(player.isBlocking(), "Shield no longer raised");
            player.invulnerableTime = 0;
            Vec3 front = shieldFront(player);
            var source = DamageHelper.source(level, ModDamageTypes.TRUE, null, null, null, front);
            require(!player.isDamageSourceBlocked(source), "True source was blocked");
            int durability = player.getMainHandItem().getDamageValue();
            float before = player.getHealth();
            require(player.hurt(source, 8), "True shield hit rejected");
            close(before - player.getHealth(), 8, "True shield hit health loss");
            require(player.getMainHandItem().getDamageValue() == durability, "True damaged shield durability");
        });
    }

    private static void bleedPulse(LivingEntity target, int amplifier) {
        for (int tick = 0; tick < 20; tick++) BleedingEffect.EFFECT.get().applyEffectTick(target, amplifier);
    }

    private Pig pig(ServerLevel level, ServerPlayer player) {
        Pig pig = new Pig(EntityType.PIG, level);
        pig.setNoAi(true);
        pig.setSilent(true);
        pig.setNoGravity(true);
        pig.moveTo(player.getX() + 2, player.getY() + 1, player.getZ());
        require(level.addFreshEntity(pig), "Could not add live smoke victim");
        victims.add(pig);
        return pig;
    }

    private void armor(Pig pig, boolean protection) {
        EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
        Item[] items = {Items.DIAMOND_HELMET, Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_BOOTS};
        for (int i = 0; i < slots.length; i++) {
            ItemStack stack = new ItemStack(items[i]);
            if (protection) stack.enchant(pig.registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                    .getHolderOrThrow(Enchantments.PROTECTION), 4);
            pig.setItemSlot(slots[i], stack);
        }
        // Vanilla installs equipment attribute modifiers during the entity tick.
        // Tick the isolated, no-AI victim once rather than fabricating armor attributes.
        pig.tick();
        require(pig.getArmorValue() >= 20, "Smoke fixture has no diamond armor attributes");
    }

    private static Vec3 shieldFront(ServerPlayer player) {
        double angle = Math.toRadians(player.getYHeadRot());
        return player.position().add(-Math.sin(angle) * 2, 0, Math.cos(angle) * 2);
    }

    private void absorption(LivingEntity entity) {
        entity.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, 200, 1));
        entity.setAbsorptionAmount(8);
        close(entity.getAbsorptionAmount(), 8, "Absorption fixture");
    }

    private Trace observe(LivingEntity entity, DamageSource source, ResourceKey<DamageBranch> branch) {
        Trace trace = new Trace(source, branch);
        traces.put(entity.getUUID(), trace);
        return trace;
    }

    private void incoming(LivingIncomingDamageEvent event) {
        record(event.getEntity(), event.getSource(), "incoming");
        if (event.getEntity().getUUID().equals(nestedOuter)) {
            nestedOuter = null;
            nestedInner.hurt(nestedSource, 1);
        }
    }

    private void damagePre(LivingDamageEvent.Pre event) { record(event.getEntity(), event.getSource(), "pre"); }
    private void damagePost(LivingDamageEvent.Post event) { record(event.getEntity(), event.getSource(), "post"); }

    private void record(LivingEntity entity, DamageSource source, String stage) {
        if (entity.level().isClientSide) return;
        Trace trace = traces.get(entity.getUUID());
        if (trace == null) return;
        trace.stages.add(stage);
        trace.sources.add(source);
        trace.branches.add(DamageClassification.branch(source));
    }

    private void specialResistance(TrueDamageResistanceEvent event) {
        if (event.getEntity().getUUID().equals(resistantVictim)) event.setNewDamage(event.getNewDamage() / 2);
    }

    private void test(String name, CheckedTask task) {
        var result = new LinkedHashMap<String, Object>();
        result.put("name", name);
        try {
            task.run();
            result.put("status", "passed");
            LOGGER.info("Damage smoke PASS: {}", name);
        } catch (Throwable error) {
            result.put("status", "failed");
            result.put("error", error.toString());
            failures.add(name + ": " + error);
            LOGGER.error("Damage smoke FAIL: {}", name, error);
        }
        checks.add(result);
    }

    private void finish(Minecraft minecraft) {
        if (finished) return;
        finished = true;
        var report = new LinkedHashMap<String, Object>();
        report.put("status", failures.isEmpty() && serverDone ? "passed" : "failed");
        report.put("worldName", worldName);
        report.put("completedAt", Instant.now().toString());
        report.put("checkCount", checks.size());
        report.put("checks", checks);
        report.put("failures", failures);
        report.put("evidence", evidence);
        report.put("limitations", List.of("This report covers integrated play; remote synchronization is checked by the separate attribute-server and attribute-remote reports",
                "Duplicate default-owner rejection is not tested using a conflicting datapack fixture",
                "Wolf body armor not independently exercised; true type bypass tag is verified by production data checks"));
        try (var writer = Files.newBufferedWriter(minecraft.gameDirectory.toPath()
                .resolve("damage-smoke-report.json"), StandardCharsets.UTF_8)) {
            new GsonBuilder().setPrettyPrinting().create().toJson(report, writer);
        } catch (Exception error) {
            LOGGER.error("Could not write damage smoke report", error);
        }
        LOGGER.info("Damage smoke final status: {} ({} checks, {} failures)", report.get("status"), checks.size(), failures.size());
        if (minecraft.level != null) minecraft.level.disconnect();
        minecraft.disconnect();
        minecraft.stop();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void close(float actual, float expected, String message) {
        require(Math.abs(actual - expected) < 0.0001F, message + ": expected " + expected + ", got " + actual);
    }

    @FunctionalInterface
    private interface CheckedTask { void run() throws Exception; }

    private static final class Trace {
        private final DamageSource expectedSource;
        private final ResourceKey<DamageBranch> expectedBranch;
        private final List<String> stages = new ArrayList<>();
        private final List<DamageSource> sources = new ArrayList<>();
        private final List<ResourceKey<DamageBranch>> branches = new ArrayList<>();

        private Trace(DamageSource source, ResourceKey<DamageBranch> branch) {
            expectedSource = source;
            expectedBranch = branch;
        }

        private void verify() {
            require(stages.equals(List.of("incoming", "pre", "post")), "Event stages: " + stages);
            require(sources.stream().allMatch(source -> source == expectedSource), "Damage source reference changed");
            require(branches.stream().allMatch(expectedBranch::equals), "Effective branch changed: " + branches);
        }
    }
}
