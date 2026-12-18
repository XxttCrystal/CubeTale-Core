package com.xxttcrystal.cube_tale_magic_lib.item;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.mixin.combat.ImpulseGraceAccess;
import java.util.List;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.TagKey;
import net.minecraft.util.valueproviders.FloatProvider;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.*;
import net.minecraft.world.item.enchantment.effects.EnchantmentEntityEffect;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.*;
import net.minecraft.world.level.storage.loot.predicates.*;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.*;

public final class SpearEnchantments {
    private static final String MOD=CubeTaleMagicLib.MOD_ID;
    public static final TagKey<Enchantment> MELEE=TagKey.create(Registries.ENCHANTMENT,ResourceLocation.fromNamespaceAndPath(MOD,"spear_melee_primary"));
    private static final DeferredRegister.DataComponents COMPONENTS=DeferredRegister.createDataComponents(Registries.ENCHANTMENT_EFFECT_COMPONENT_TYPE,MOD);
    public static final DeferredHolder<DataComponentType<?>,DataComponentType<List<ConditionalEffect<EnchantmentEntityEffect>>>> AFTER_JAB=
            COMPONENTS.registerComponentType("post_piercing_attack",builder->builder.persistent(ConditionalEffect.codec(EnchantmentEntityEffect.CODEC,LootContextParamSets.ENCHANTED_ENTITY).listOf()));
    private static final DeferredRegister<MapCodec<? extends EnchantmentEntityEffect>> EFFECTS=DeferredRegister.create(Registries.ENCHANTMENT_ENTITY_EFFECT_TYPE,MOD);
    private static final DeferredRegister<LootItemConditionType> CONDITIONS=DeferredRegister.create(Registries.LOOT_CONDITION_TYPE,MOD);
    private static final DeferredHolder<LootItemConditionType,LootItemConditionType> LAND=CONDITIONS.register("not_gliding_or_in_water",()->new LootItemConditionType(MapCodec.unit(Land.INSTANCE)));

    static void register(IEventBus bus) {
        EFFECTS.register("apply_exhaustion",()->Exhaustion.CODEC);
        EFFECTS.register("apply_impulse",()->Impulse.CODEC);
        EFFECTS.register("level_sound",()->LevelSound.CODEC);
        COMPONENTS.register(bus); EFFECTS.register(bus); CONDITIONS.register(bus);
    }
    public static void afterJab(ServerPlayer owner,ItemStack stack) {
        if(!owner.getAbilities().mayfly && owner.getFoodData().getFoodLevel()<=6) return;
        var level=owner.serverLevel();
        EnchantmentHelper.runIterationOnItem(stack,EquipmentSlot.MAINHAND,owner,(enchantment,rank,item)->{
            var effects=enchantment.value().getEffects(AFTER_JAB.get());
            if(!effects.isEmpty()) Enchantment.applyEffects(effects,Enchantment.entityContext(level,rank,owner,owner.position()),
                    effect->effect.apply(level,rank,item,owner,owner.position()));
        });
    }
    private enum Land implements LootItemCondition {
        INSTANCE;
        public LootItemConditionType getType() { return LAND.get(); }
        public Set<LootContextParam<?>> getReferencedContextParams() { return Set.of(LootContextParams.THIS_ENTITY); }
        public boolean test(LootContext context) {
            return context.getParamOrNull(LootContextParams.THIS_ENTITY) instanceof LivingEntity entity && !entity.isFallFlying() && !entity.isInWater();
        }
    }
    public record Exhaustion(LevelBasedValue amount) implements EnchantmentEntityEffect {
        static final MapCodec<Exhaustion> CODEC=LevelBasedValue.CODEC.fieldOf("amount").xmap(Exhaustion::new,Exhaustion::amount);
        public MapCodec<Exhaustion> codec() { return CODEC; }
        public void apply(ServerLevel level,int rank,EnchantedItemInUse item,Entity user,Vec3 position) {
            if(user instanceof Player player) player.causeFoodExhaustion(amount.calculate(rank));
        }
    }
    public record Impulse(Vec3 direction,Vec3 scale,LevelBasedValue magnitude) implements EnchantmentEntityEffect {
        static final MapCodec<Impulse> CODEC=RecordCodecBuilder.mapCodec(build->build.group(Vec3.CODEC.fieldOf("direction").forGetter(Impulse::direction),
                Vec3.CODEC.fieldOf("coordinate_scale").forGetter(Impulse::scale),LevelBasedValue.CODEC.fieldOf("magnitude").forGetter(Impulse::magnitude)).apply(build,Impulse::new));
        public MapCodec<Impulse> codec() { return CODEC; }
        public void apply(ServerLevel level,int rank,EnchantedItemInUse item,Entity user,Vec3 position) {
            var forward=user.getLookAngle();
            var left=Vec3.directionFromRotation(0,user.getYRot()-90);
            var up=forward.cross(left);
            var push=left.scale(direction.x).add(up.scale(direction.y)).add(forward.scale(direction.z)).multiply(scale).scale(magnitude.calculate(rank));
            user.setDeltaMovement(user.getDeltaMovement().add(push)); user.hurtMarked=true; user.hasImpulse=true;
            if(user instanceof Player player) {
                var grace=(ImpulseGraceAccess)player;
                grace.cubeMagic$setGrace(Math.max(10,grace.cubeMagic$grace()));
            }
        }
    }
    public record LevelSound(List<Holder<SoundEvent>> sounds,FloatProvider volume,FloatProvider pitch) implements EnchantmentEntityEffect {
        static final MapCodec<LevelSound> CODEC=RecordCodecBuilder.mapCodec(build->build.group(SoundEvent.CODEC.listOf(1,255).fieldOf("sound").forGetter(LevelSound::sounds),
                FloatProvider.codec(.00001f,10).fieldOf("volume").forGetter(LevelSound::volume),FloatProvider.codec(.00001f,2).fieldOf("pitch").forGetter(LevelSound::pitch)).apply(build,LevelSound::new));
        public MapCodec<LevelSound> codec() { return CODEC; }
        public void apply(ServerLevel level,int rank,EnchantedItemInUse item,Entity user,Vec3 position) {
            if(!user.isSilent()) level.playSound(null,position.x,position.y,position.z,sounds.get(Math.clamp(rank-1,0,sounds.size()-1)),user.getSoundSource(),volume.sample(user.getRandom()),pitch.sample(user.getRandom()));
        }
    }
    private SpearEnchantments() {}
}
