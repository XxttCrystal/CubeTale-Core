package com.xxttcrystal.cube_tale_magic_lib.debug;

import com.xxttcrystal.cube_tale_magic_lib.api.damage.DamageHelper;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.*;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.projectile.SpellProjectile;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModDamageTypes;
import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Small deterministic fixtures for entity AI, kept out of both release artifacts. */
public final class DebugEntitySpells {
    private static final DeferredRegister<Spell> REGISTER = DeferredRegister.create(Spells.REGISTRY_KEY, DebugSpellsMod.ID);
    private static final DeferredRegister<SpellChain> CHAINS = DeferredRegister.create(Spells.CHAIN_REGISTRY_KEY, DebugSpellsMod.ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES = DeferredRegister.create(Registries.ENTITY_TYPE, DebugSpellsMod.ID);
    public record Resolution(String spell, java.util.UUID caster, int level, Vec3 aim, long tick) {}
    public static final List<Resolution> RESOLUTIONS = new CopyOnWriteArrayList<>();
    private static final TargetingSpec SUPPORT = new TargetingSpec(SpellTarget.Kind.ENTITY, 16, true, true, true, 2, 0,
            (caster, entity) -> entity instanceof LivingEntity && entity.isAlive() && !entity.isSpectator());

    public static final DeferredHolder<Spell, Spell> ATTACK = register("entity_attack", CastMode.CHANT_RELEASE, 20, 6, "attack");
    public static final DeferredHolder<Spell, Spell> HEAL = register("entity_heal", CastMode.INSTANT, 0, 4, "heal");
    public static final DeferredHolder<Spell, Spell> BUFF = register("entity_buff", CastMode.INSTANT, 0, 2, "buff");
    public static final DeferredHolder<Spell, Spell> DEFEND = register("entity_defend", CastMode.INSTANT, 0, 2, "defend");
    public static final DeferredHolder<Spell, Spell> STEP = register("entity_step", CastMode.INSTANT, 0, 2, "step");
    public static final DeferredHolder<Spell, Spell> CHARGE = register("entity_charge", CastMode.CHARGE_HOLD, 10, 3, "mark");
    public static final DeferredHolder<Spell, Spell> CHANNEL = register("entity_channel", CastMode.CONTINUOUS, 0, 3, "mark");
    public static final DeferredHolder<Spell, Spell> MOBILE_CHANNEL = REGISTER.register("entity_mobile_channel", () ->
            new Spell(SpellProperties.builder(CastMode.CONTINUOUS).warmupTicks(12).resolveInterval(2).cooldown(200)
                    .interrupt(SpellInterruptRules.NONE.withMove(true, 0.05)).channelInterrupt(SpellInterruptRules.NONE).build()) {
                @Override public TargetRule targetRule() { return TargetRule.NONE; }
                @Override public void onResolve(SpellCastContext context) {}
            });
    public static final DeferredHolder<SpellChain, SpellChain> CHAIN = CHAINS.register("entity_combo", () -> SpellChain.builder()
            .head(CHARGE).thenManual(CHARGE, 2, 20).thenAuto(CHARGE, 2).maxSegments(3).cooldown(20).build());
    public static final DeferredHolder<EntityType<?>, EntityType<TestProjectile>> PROJECTILE = ENTITIES.register("entity_test_projectile",
            () -> EntityType.Builder.<TestProjectile>of(TestProjectile::new, MobCategory.MISC)
                    .sized(0.2f, 0.2f).clientTrackingRange(4).updateInterval(1).build("entity_test_projectile"));

    private DebugEntitySpells() {}
    public static void register(IEventBus bus) { REGISTER.register(bus); CHAINS.register(bus); ENTITIES.register(bus); }

    private static DeferredHolder<Spell, Spell> register(String id, CastMode mode, int chant, double mana, String effect) {
        return REGISTER.register(id, () -> new Spell(SpellProperties.builder(mode).chantTicks(chant).resolveInterval(2)
                .minCharge(0.2).manaCost(mana).cooldown(10).level(1, 8).interrupt(SpellInterruptRules.NONE).build()) {
            @Override public TargetRule targetRule() {
                return switch (effect) {
                    case "attack", "step" -> TargetRule.of(TargetingSpec.position(16),
                            SpellIndicator.circle(SpellIndicator.Anchor.TARGET, 1, 0xB0D060FF));
                    case "heal", "buff" -> TargetRule.of(SUPPORT);
                    default -> TargetRule.NONE;
                };
            }
            @Override public void onResolve(SpellCastContext context) {
                Vec3 aim = context.aimPoint(16);
                RESOLUTIONS.add(new Resolution(id, context.caster().getUUID(), context.spellLevel(), aim,
                        context.level().getGameTime()));
                var target = context.targetEntity() instanceof LivingEntity living ? living : context.caster();
                switch (effect) {
                    case "heal" -> target.heal(6);
                    case "buff" -> target.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SPEED, 100, 0));
                    case "defend" -> context.caster().addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 100, 0));
                    case "step" -> {
                        var box = context.caster().getBoundingBox().move(aim.subtract(context.caster().position()));
                        if (context.level().noCollision(context.caster(), box)) context.caster().teleportTo(aim.x, aim.y, aim.z);
                    }
                    case "attack" -> {
                        var source = DamageHelper.source(context.level(), ModDamageTypes.MAGIC, null, context.caster(), context.caster(), null);
                        for (var victim : context.level().getEntities(context.caster(), new AABB(aim, aim).inflate(1),
                                entity -> entity instanceof LivingEntity && entity.isAlive())) SpellDamage.hurt(victim, source, 4);
                    }
                    default -> {}
                }
            }
        });
    }
    public static final class TestProjectile extends SpellProjectile {
        public TestProjectile(EntityType<? extends TestProjectile> type, Level level) { super(type, level); }
    }
}
