package com.xxttcrystal.cube_tale_magic_lib.smoke;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastFailure;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastMode;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastSource;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellCaster;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellProperties;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.event.SpellEvent;
import com.xxttcrystal.cube_tale_magic_lib.debug.DebugChargeSpells;
import com.xxttcrystal.cube_tale_magic_lib.debug.DebugSpells;
import com.xxttcrystal.cube_tale_magic_lib.mana.Mana;
import com.xxttcrystal.cube_tale_magic_lib.spell.SpellAttachments;
import com.xxttcrystal.cube_tale_magic_lib.spell.SpellCasterData;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;

/** Server-only assertions shared by the integrated and real TCP smoke drivers. */
final class SpellChargeSmoke {
    interface Check { void accept(String name, boolean passed, Object detail); }

    private SpellChargeSmoke() {}

    static void runImmediate(ServerPlayer player, Check check) {
        double mana = Mana.get(player);
        double cooldownMultiplier = com.xxttcrystal.cube_tale_magic_lib.registry.ModAttributes.value(player, "cooldown_multiplier");
        var orb = DebugChargeSpells.ORB;
        try {
            SpellCaster.cancel(player);
            SpellCaster.clearCooldowns(player);
            AttributeSmokeSuite.set(player, "cooldown_multiplier", 1);
            Mana.set(player, Mana.max(player));
            var defaults = SpellProperties.builder(CastMode.INSTANT).build();
            check.accept("ordinary spell defaults to no stored charges and book enabled", !defaults.hasCharges()
                    && defaults.maxCharges() == 0 && defaults.castIntervalTicks() == 0 && !defaults.noBook(), defaults);
            check.accept("stored-charge and noBook registration flags", orb.get().properties().hasCharges()
                    && orb.get().properties().maxCharges() == 3 && orb.get().properties().castIntervalTicks() == 6
                    && orb.get().properties().noBook(), orb.get().properties());
            check.accept("noBook can be explicitly reset", !SpellProperties.builder(CastMode.INSTANT).noBook().noBook(false).build().noBook(), "");
            check.accept("reject zero maximum charges", rejects(() -> SpellProperties.builder(CastMode.INSTANT).charges(0, 6).build()), "");
            check.accept("reject negative charge interval", rejects(() -> SpellProperties.builder(CastMode.INSTANT).charges(3, -1).build()), "");
            check.accept("non-charge spell status is empty", SpellCaster.charges(player, DebugSpells.FIRE_BOLT).max() == 0, "");
            check.accept("untouched charge spell starts full", SpellCaster.charges(player, orb).current() == 3, SpellCaster.charges(player, orb));

            Mana.set(player, 0);
            var insufficient = SpellCaster.cast(player, orb, CastSource.API);
            check.accept("rejected mana precheck retains charges", insufficient.failureReason().filter(CastFailure.NOT_ENOUGH_MANA::equals).isPresent()
                    && SpellCaster.charges(player, orb).current() == 3, insufficient.failureReason());
            Mana.set(player, Mana.max(player));
            Consumer<SpellEvent.Resolve> cancelled = event -> {
                if (event.context().caster() == player && event.context().spell() == orb.get()) event.setCanceled(true);
            };
            NeoForge.EVENT_BUS.addListener(cancelled);
            try {
                SpellCaster.cast(player, orb, CastSource.API);
                var status = SpellCaster.charges(player, orb);
                check.accept("cancelled resolve spends no charge or interval", status.current() == 3 && status.rechargeRemaining() == 0
                        && status.intervalRemaining() == 0 && !SpellCaster.isCasting(player), status);
            } finally { NeoForge.EVENT_BUS.unregister(cancelled); }

            Consumer<SpellEvent.Resolve> tooExpensive = event -> {
                if (event.context().caster() == player && event.context().spell() == orb.get()) event.setManaCost(Mana.max(player) + 1);
            };
            NeoForge.EVENT_BUS.addListener(tooExpensive);
            try {
                SpellCaster.cast(player, orb, CastSource.API);
                var failed = SpellCaster.charges(player, orb);
                check.accept("mana failure at resolve spends no layer or interval", failed.current() == 3 && failed.rechargeRemaining() == 0
                        && failed.intervalRemaining() == 0 && !SpellCaster.isCasting(player), failed);
            } finally { NeoForge.EVENT_BUS.unregister(tooExpensive); }

            SpellCaster.cast(player, DebugChargeSpells.CHANT, CastSource.API);
            check.accept("chant reserves no layer before resolve", SpellCaster.charges(player, DebugChargeSpells.CHANT).current() == 2, "");
            SpellCaster.cancel(player);
            check.accept("cancelled chant spends no layer", SpellCaster.charges(player, DebugChargeSpells.CHANT).current() == 2
                    && SpellCaster.cooldown(player, DebugChargeSpells.CHANT) == 0, "");
            SpellCaster.cast(player, DebugChargeSpells.HOLD, CastSource.API);
            SpellCaster.release(player);
            check.accept("early hold release spends no layer", SpellCaster.charges(player, DebugChargeSpells.HOLD).current() == 2
                    && SpellCaster.cooldown(player, DebugChargeSpells.HOLD) == 0, "");
            SpellCaster.castChain(player, DebugChargeSpells.CHANT_COMBO, CastSource.API);
            SpellCaster.cancel(player);
            check.accept("chain cancelled before first resolve spends no layer", SpellCaster.charges(player, DebugChargeSpells.CHANT).current() == 2
                    && SpellCaster.chainStatus(player).isEmpty() && SpellCaster.chainCooldown(player, DebugChargeSpells.CHANT_COMBO) == 0, "");

            AttributeSmokeSuite.set(player, "cooldown_multiplier", 2);
            SpellCaster.cast(player, orb, CastSource.API);
            var status = SpellCaster.charges(player, orb);
            check.accept("first resolve spends exactly one layer and starts recovery immediately", status.current() == 2
                    && status.rechargeRemaining() == 120 && status.rechargeTotal() == 120, status);
            check.accept("recovery multiplier leaves cast interval fixed", status.intervalRemaining() == 6
                    && status.intervalTotal() == 6 && SpellCaster.cooldown(player, orb) == 6, status);
            check.accept("cast interval blocks immediate recast", SpellCaster.cast(player, orb, CastSource.API).failureReason()
                    .filter(CastFailure.ON_COOLDOWN::equals).isPresent(), "");
            AttributeSmokeSuite.set(player, "cooldown_multiplier", 1);
            check.accept("active recovery keeps its sampled duration after multiplier change", SpellCaster.charges(player, orb).equals(status), "");
            for (var source : new CastSource[] { CastSource.COMMAND, CastSource.CORE, CastSource.ENCHANTED_CORE }) {
                double before = Mana.get(player);
                var result = SpellCaster.cast(player, orb, source);
                var after = SpellCaster.charges(player, orb);
                check.accept(source + " bypasses interval without consuming charges or changing timers", result.succeeded() && after.equals(status), after);
                check.accept(source + " preserves its mana policy", Math.abs(Mana.get(player) - before + (source.consumesMana() ? 2 : 0)) < 1e-6,
                        Mana.get(player) + " before " + before);
            }
            SpellCaster.setCooldown(player, orb, 40);
            check.accept("explicit cooldown still blocks a stocked spell", SpellCaster.cooldown(player, orb) == 40
                    && SpellCaster.charges(player, orb).current() == 2, "");

            var provider = player.registryAccess();
            var original = player.getData(SpellAttachments.CASTER);
            var written = SpellCasterData.SERIALIZER.write(original, provider);
            var reread = SpellCasterData.SERIALIZER.read(player, written, provider);
            check.accept("charges and both timers round-trip through NBT", written.equals(SpellCasterData.SERIALIZER.write(reread, provider))
                    && written.getCompound("charges").contains(orb.getId().toString()), written);
            player.setData(SpellAttachments.CASTER, reread);
            check.accept("reloaded charge state retains usable count and timer", SpellCaster.charges(player, orb).equals(status), SpellCaster.charges(player, orb));
            var elapsed = written.copy();
            var entry = elapsed.getCompound("charges").getCompound(orb.getId().toString());
            entry.putInt("current", 0);
            entry.putInt("recharge_ticks", 60);
            entry.putLong("next_recharge", player.level().getGameTime() - 61);
            entry.putLong("interval_until", 0);
            player.setData(SpellAttachments.CASTER, SpellCasterData.SERIALIZER.read(player, elapsed, provider));
            var caughtUp = SpellCaster.charges(player, orb);
            check.accept("saved absolute recovery catches up multiple layers", caughtUp.current() == 2 && caughtUp.rechargeRemaining() == 59, caughtUp);
            var legacy = written.copy();
            legacy.remove("charges");
            player.setData(SpellAttachments.CASTER, SpellCasterData.SERIALIZER.read(player, legacy, provider));
            check.accept("old save without charges starts full", SpellCaster.charges(player, orb).current() == 3, "");
            player.setData(SpellAttachments.CASTER, original);
            SpellCaster.clearCooldowns(player);
            check.accept("clearCooldowns restores full layers and clears both timers", SpellCaster.charges(player, orb).current() == 3
                    && SpellCaster.cooldown(player, orb) == 0 && SpellCaster.charges(player, orb).rechargeRemaining() == 0, "");
            AttributeSmokeSuite.set(player, "cooldown_multiplier", 0);
            SpellCaster.cast(player, orb, CastSource.API);
            var free = SpellCaster.charges(player, orb);
            check.accept("zero recovery multiplier restores layers immediately but keeps interval", free.current() == 3
                    && free.rechargeRemaining() == 0 && free.intervalRemaining() == 6 && SpellCaster.cooldown(player, orb) == 6, free);
        } finally {
            SpellCaster.cancel(player);
            SpellCaster.clearCooldowns(player);
            AttributeSmokeSuite.set(player, "cooldown_multiplier", cooldownMultiplier);
            Mana.set(player, mana);
        }
    }

    private static boolean rejects(Runnable action) {
        try { action.run(); return false; } catch (IllegalArgumentException expected) { return true; }
    }
}
