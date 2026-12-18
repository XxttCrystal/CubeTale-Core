package com.xxttcrystal.cube_tale_magic_lib.spell;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastSource;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastOptions;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellTarget;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCastContext;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.attachment.IAttachmentHolder;
import net.neoforged.neoforge.attachment.IAttachmentSerializer;

/**
 * Persistent per-entity spell state: cooldowns, charge pools and the pending chain step.
 * The active cast is runtime-only and lives in {@link #active}.
 */
public final class SpellCasterData {
    final Map<ResourceLocation, Long> spellCooldowns = new HashMap<>();
    final Map<ResourceLocation, Long> chainCooldowns = new HashMap<>();
    final Map<ResourceLocation, Integer> cooldownTotals = new HashMap<>();
    final Map<ResourceLocation, ChargeState> charges = new HashMap<>();
    /** Current authored form per spell; persisted independently from the equipped spell slot. */
    final Map<ResourceLocation, Integer> spellForms = new HashMap<>();
    /** Server-side debounce for B-key form changes; not gameplay state and therefore not persisted. */
    transient long nextFormSwitch;
    @Nullable
    ChainState chain;
    @Nullable transient ChainState companion;
    @Nullable
    transient SpellCastContext active;
    transient int nextCastId = 1;
    transient boolean persistChain = true;

    /** Missing layers recover one at a time using a fixed period until the pool is full. */
    static final class ChargeState {
        int current;
        long nextRecharge;
        int rechargeTicks;
        long intervalUntil;
        int intervalTicks;
    }

    /** A chain waiting for its next node, or currently casting it ({@code casting}). */
    static final class ChainState {
        final ResourceLocation chainId;
        final CastSource source;
        final CompoundTag data;
        int node;
        int segments;
        long deadline;
        /** Game time from which a waiting MANUAL node accepts its recast. */
        long earliest;
        boolean casting;
        final UUID sessionId = UUID.randomUUID();
        CastOptions options = CastOptions.DEFAULT;
        boolean consumesMana;
        boolean chargeConsumed;

        ChainState(ResourceLocation chainId, CastSource source, CompoundTag data) {
            this.chainId = chainId;
            this.source = source;
            this.data = data;
        }
    }

    public static final IAttachmentSerializer<CompoundTag, SpellCasterData> SERIALIZER = new IAttachmentSerializer<>() {
        @Override
        public SpellCasterData read(IAttachmentHolder holder, CompoundTag tag, HolderLookup.Provider provider) {
            SpellCasterData data = new SpellCasterData();
            data.persistChain = holder instanceof Player;
            readTimes(tag.getCompound("spell_cooldowns"), data.spellCooldowns);
            readTimes(tag.getCompound("chain_cooldowns"), data.chainCooldowns);
            CompoundTag totals = tag.getCompound("cooldown_totals");
            for (String key : totals.getAllKeys()) {
                ResourceLocation id = ResourceLocation.tryParse(key);
                if (id != null) data.cooldownTotals.put(id, totals.getInt(key));
            }
            CompoundTag charges = tag.getCompound("charges");
            for (String key : charges.getAllKeys()) {
                ResourceLocation id = ResourceLocation.tryParse(key);
                if (id == null) continue;
                CompoundTag entry = charges.getCompound(key);
                ChargeState state = new ChargeState();
                state.current = Math.max(0, entry.getInt("current"));
                state.nextRecharge = entry.getLong("next_recharge");
                state.rechargeTicks = Math.max(0, entry.getInt("recharge_ticks"));
                state.intervalUntil = entry.getLong("interval_until");
                state.intervalTicks = Math.max(0, entry.getInt("interval_ticks"));
                data.charges.put(id, state);
            }
            CompoundTag forms = tag.getCompound("spell_forms");
            for (String key : forms.getAllKeys()) {
                ResourceLocation id = ResourceLocation.tryParse(key);
                if (id != null) data.spellForms.put(id, Math.max(0, forms.getInt(key)));
            }
            if (data.persistChain && tag.contains("chain", Tag.TAG_COMPOUND)) {
                CompoundTag chainTag = tag.getCompound("chain");
                ResourceLocation id = ResourceLocation.tryParse(chainTag.getString("id"));
                CastSource source;
                try {
                    source = CastSource.valueOf(chainTag.getString("source"));
                } catch (IllegalArgumentException e) {
                    source = CastSource.API;
                }
                if (id != null) {
                    ChainState chain = new ChainState(id, source, chainTag.getCompound("data"));
                    chain.node = chainTag.getInt("node");
                    chain.segments = chainTag.getInt("segments");
                    chain.deadline = chainTag.getLong("deadline");
                    chain.earliest = chainTag.getLong("earliest");
                    chain.options = CastOptions.DEFAULT.withLevel(Math.max(0, chainTag.getInt("cast_level")))
                            .withFixedAim(chainTag.getBoolean("fixed_aim"));
                    if (chainTag.contains("target", Tag.TAG_COMPOUND))
                        chain.options = chain.options.withTarget(SpellTarget.load(chainTag.getCompound("target")));
                    chain.consumesMana = chainTag.contains("consumes_mana") ? chainTag.getBoolean("consumes_mana") : source.consumesMana();
                    chain.chargeConsumed = chainTag.getBoolean("charge_consumed") || chain.segments > 0;
                    // An in-flight segment cannot survive a reload; resume the chain at its waiting step.
                    chain.casting = false;
                    data.chain = chain;
                }
            }
            return data;
        }

        @Override
        public CompoundTag write(SpellCasterData data, HolderLookup.Provider provider) {
            CompoundTag tag = new CompoundTag();
            tag.put("spell_cooldowns", writeTimes(data.spellCooldowns));
            tag.put("chain_cooldowns", writeTimes(data.chainCooldowns));
            CompoundTag totals = new CompoundTag();
            data.cooldownTotals.forEach((id, total) -> totals.putInt(id.toString(), total));
            tag.put("cooldown_totals", totals);
            CompoundTag charges = new CompoundTag();
            data.charges.forEach((id, state) -> {
                CompoundTag entry = new CompoundTag();
                entry.putInt("current", state.current);
                entry.putLong("next_recharge", state.nextRecharge);
                entry.putInt("recharge_ticks", state.rechargeTicks);
                entry.putLong("interval_until", state.intervalUntil);
                entry.putInt("interval_ticks", state.intervalTicks);
                charges.put(id.toString(), entry);
            });
            tag.put("charges", charges);
            CompoundTag forms = new CompoundTag();
            data.spellForms.forEach((id, form) -> forms.putInt(id.toString(), Math.max(0, form)));
            tag.put("spell_forms", forms);
            if (data.chain != null && data.persistChain) {
                CompoundTag chainTag = new CompoundTag();
                chainTag.putString("id", data.chain.chainId.toString());
                chainTag.putString("source", data.chain.source.name());
                chainTag.put("data", data.chain.data);
                chainTag.putInt("node", data.chain.node);
                chainTag.putInt("segments", data.chain.segments);
                chainTag.putLong("deadline", data.chain.deadline);
                chainTag.putLong("earliest", data.chain.earliest);
                chainTag.putInt("cast_level", data.chain.options.level());
                chainTag.putBoolean("fixed_aim", data.chain.options.fixedAim());
                chainTag.putBoolean("consumes_mana", data.chain.consumesMana);
                if (data.chain.options.target() != null) chainTag.put("target", SpellTarget.save(data.chain.options.target()));
                chainTag.putBoolean("charge_consumed", data.chain.chargeConsumed);
                tag.put("chain", chainTag);
            }
            return tag;
        }
    };

    private static void readTimes(CompoundTag tag, Map<ResourceLocation, Long> target) {
        for (String key : tag.getAllKeys()) {
            ResourceLocation id = ResourceLocation.tryParse(key);
            if (id != null) target.put(id, tag.getLong(key));
        }
    }

    private static CompoundTag writeTimes(Map<ResourceLocation, Long> times) {
        CompoundTag tag = new CompoundTag();
        times.forEach((id, expiry) -> tag.putLong(id.toString(), expiry));
        return tag;
    }

    int formIndex(ResourceLocation spell) { return Math.max(0, spellForms.getOrDefault(spell, 0)); }

    void setFormIndex(ResourceLocation spell, int form) {
        if (form <= 0) spellForms.remove(spell);
        else spellForms.put(spell, form);
    }

    boolean isIdle() {
        return active == null && chain == null && spellCooldowns.isEmpty() && chainCooldowns.isEmpty()
                && charges.isEmpty() && spellForms.isEmpty();
    }
}
