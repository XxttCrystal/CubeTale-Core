package com.xxttcrystal.cube_tale_magic_lib.api.spell.ai;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.spell.ai.MobRangedItems;
import com.xxttcrystal.cube_tale_magic_lib.spell.ai.SpellAiProfile;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.ai.SpellAiAction.Check;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.ai.SpellAiAction.Context;
import java.util.Optional;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class SpellAiActions {
    public static final ResourceKey<Registry<SpellAiActionType<?>>> KEY = ResourceKey.createRegistryKey(id("spell_ai_action_type"));
    public static final DeferredRegister<SpellAiActionType<?>> TYPES = DeferredRegister.create(KEY, CubeTaleMagicLib.MOD_ID);
    public static final Registry<SpellAiActionType<?>> REGISTRY = TYPES.makeRegistry(builder -> {});
    public static final DeferredHolder<SpellAiActionType<?>, SpellAiActionType<Spell>> SPELL = register("spell", CodecHelper.SPELL);
    public static final DeferredHolder<SpellAiActionType<?>, SpellAiActionType<Chain>> CHAIN = register("chain", CodecHelper.CHAIN);
    public static final DeferredHolder<SpellAiActionType<?>, SpellAiActionType<Melee>> MELEE = register("melee", CodecHelper.MELEE);
    public static final DeferredHolder<SpellAiActionType<?>, SpellAiActionType<Ranged>> RANGED = register("ranged", CodecHelper.RANGED);
    public static final DeferredHolder<SpellAiActionType<?>, SpellAiActionType<Item>> ITEM = register("ranged_item", CodecHelper.ITEM);
    private SpellAiActions() {}

    private static final class CodecHelper {
        static final MapCodec<Spell> SPELL = ResourceLocation.CODEC.fieldOf("spell").xmap(Spell::new, Spell::id);
        static final MapCodec<Chain> CHAIN = ResourceLocation.CODEC.fieldOf("chain").xmap(Chain::new, Chain::id);
        static final MapCodec<Melee> MELEE = Codec.intRange(1, 12000).optionalFieldOf("cooldown_ticks", 20).xmap(Melee::new, Melee::cooldownTicks);
        static final MapCodec<Ranged> RANGED = Codec.intRange(1, 12000).optionalFieldOf("cooldown_ticks", 20).xmap(Ranged::new, Ranged::cooldownTicks);
        static final MapCodec<Item> ITEM = RecordCodecBuilder.mapCodec(group -> group.group(
                ResourceLocation.CODEC.fieldOf("handler").forGetter(Item::handler),
                Codec.intRange(1, 12000).optionalFieldOf("cooldown_ticks", 20).forGetter(Item::cooldownTicks),
                SpellAiProfile.names(MobAmmo.Mode.class).optionalFieldOf("ammo").forGetter(Item::ammo),
                SpellAiProfile.names(MobRangedItems.TridentMode.class).optionalFieldOf("trident_mode", MobRangedItems.TridentMode.THROW).forGetter(Item::tridentMode)
        ).apply(group, Item::new));
    }

    public static void register(IEventBus bus) { TYPES.register(bus); }
    public static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, path); }
    private static <T extends SpellAiAction> DeferredHolder<SpellAiActionType<?>, SpellAiActionType<T>> register(String path, MapCodec<T> codec) {
        return TYPES.register(path, () -> new SpellAiActionType<>(codec));
    }
    @SuppressWarnings({"rawtypes", "unchecked"})
    public static Codec<SpellAiAction> codec() {
        return REGISTRY.byNameCodec().dispatch("type", SpellAiAction::type, type -> (MapCodec) type.codec());
    }

    public record Spell(ResourceLocation id) implements Cast {
        public SpellAiActionType<?> type() { return SPELL.get(); }
    }
    public record Chain(ResourceLocation id) implements Cast {
        public SpellAiActionType<?> type() { return CHAIN.get(); }
    }
    public sealed interface Cast extends SpellAiAction permits Spell, Chain {
        ResourceLocation id();
        @Override default Check check(Context context) { return Check.reject("handled by spell pipeline"); }
        @Override default Session start(Context context) { throw new UnsupportedOperationException("Use the spell controller for casts"); }
    }

    public record Melee(int cooldownTicks) implements SpellAiAction {
        public SpellAiActionType<?> type() { return MELEE.get(); }
        public Check check(Context context) {
            if (!(context.caster() instanceof Mob mob) || !MobRangedItems.valid(mob, context.target())) return Check.reject("invalid mob/target");
            if (!mob.isWithinMeleeAttackRange(context.target())) return Check.position("melee reach");
            return visible(mob, context);
        }
        public Session start(Context context) {
            if (check(context).state() != Check.State.READY) return null;
            Mob mob = (Mob) context.caster();
            mob.swing(InteractionHand.MAIN_HAND);
            mob.doHurtTarget(context.target());
            return () -> Session.Step.COMPLETE;
        }
    }

    public record Ranged(int cooldownTicks) implements SpellAiAction {
        public SpellAiActionType<?> type() { return RANGED.get(); }
        public Check check(Context context) {
            if (!(context.caster() instanceof Mob mob) || !(mob instanceof RangedAttackMob) || !MobRangedItems.valid(mob, context.target()))
                return Check.reject("requires RangedAttackMob and a target");
            return visible(mob, context);
        }
        public Session start(Context context) {
            if (check(context).state() != Check.State.READY) return null;
            float factor = (float) (context.caster().distanceTo(context.target()) / Math.max(1, context.behavior().maxDistance()));
            ((RangedAttackMob) context.caster()).performRangedAttack(context.target(), Mth.clamp(factor, 0.1F, 1));
            return () -> Session.Step.COMPLETE;
        }
    }

    public record Item(ResourceLocation handler, int cooldownTicks, Optional<MobAmmo.Mode> ammo,
                       MobRangedItems.TridentMode tridentMode) implements SpellAiAction {
        public Item(ResourceLocation handler, int cooldownTicks) {
            this(handler, cooldownTicks, Optional.empty(), MobRangedItems.TridentMode.THROW);
        }
        public SpellAiActionType<?> type() { return ITEM.get(); }
        public Check check(Context context) { return MobRangedItems.check(context, this); }
        public Session start(Context context) { return MobRangedItems.start(context, this); }
    }

    public static Check visible(Mob mob, Context context) {
        return mob.getSensing().hasLineOfSight(context.target()) ? Check.READY : Check.position("no line of sight");
    }
}
