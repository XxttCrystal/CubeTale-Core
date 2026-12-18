package com.xxttcrystal.cube_tale_magic_lib.client.spell;

import com.xxttcrystal.cube_tale_magic_lib.api.spell.Spell;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellChain;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellIndicator;
import com.xxttcrystal.cube_tale_magic_lib.api.effect.ActionRestrictions;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.SpellTarget;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.TargetSelector;
import com.xxttcrystal.cube_tale_magic_lib.item.ManaBraceletItem;
import com.xxttcrystal.cube_tale_magic_lib.mana.Mana;
import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import com.xxttcrystal.cube_tale_magic_lib.spell.SpellPipeline;
import com.xxttcrystal.cube_tale_magic_lib.spell.ActiveSpellSlots;
import com.xxttcrystal.cube_tale_magic_lib.spell.cast.CastInput;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;

/**
 * Read-only presentation of the selected player's next cast, using synced state and the pipeline's generic rules.
 * Only invokes the read-only preview target hook; cast hooks, server selectors and events are never run.
 * The server still decides whether an actual cast succeeds.
 */
public final class SpellPreviewClient {
    public record Preview(Spell spell, SpellTarget target, int formIndex, List<SpellIndicator.Placed> areas) {
        public Preview { areas = List.copyOf(areas); }
        public Preview(Spell spell, SpellTarget target, int formIndex) { this(spell, target, formIndex, List.of()); }
        public Preview(Spell spell, SpellTarget target) { this(spell, target, 0); }
    }

    private SpellPreviewClient() {}

    public static Optional<Preview> current() {
        Minecraft minecraft = Minecraft.getInstance();
        var player = minecraft.player;
        if (!SpellClientConfig.showDefaultIndicators() || player == null || minecraft.level == null
                || !player.isAlive() || player.isRemoved() || player.isSpectator() || minecraft.screen != null
                || minecraft.options.hideGui || minecraft.getCameraEntity() != player
                || ActionRestrictions.stunned(player) || ClientSpellState.marker(player).isPresent()) return Optional.empty();
        var slot = ActiveSpellSlots.entry(player, ActiveSpellSlots.selected(player)).orElse(null);
        if (slot == null) return Optional.empty();
        if (!slot.characterSkill() && !ManaBraceletItem.wearing(player)
                && !CastInput.isFocus(player.getMainHandItem())) return Optional.empty();
        var selected = slot.spell();
        Spell spell = Spells.REGISTRY.get(selected);
        if (spell == null) return Optional.empty();
        long now = minecraft.level.getGameTime();
        var pending = ClientSpellState.chainFor(selected).orElse(null);
        SpellChain selectedChain = Spells.CHAIN_REGISTRY.get(selected);
        boolean needsMana = !player.getAbilities().instabuild;
        int chainSegment = 0;

        if (selectedChain != null) {
            if (pending != null && !selected.equals(pending.id()) && !pending.casting()) {
                var other = Spells.CHAIN_REGISTRY.get(pending.id());
                if (other != null && (spell.sharesCharacterChainWindow(other.head().spell().value())
                        || other.head().spell().value().sharesCharacterChainWindow(spell))) pending = null;
            }
            if (pending != null) {
                if (!selected.equals(pending.id()) || slot.fromForm() != pending.fromForm() || pending.casting()
                        || pending.node() < 0 || pending.node() >= selectedChain.nodes().size()) return Optional.empty();
                var node = selectedChain.node(pending.node());
                long deadline = ClientSpellState.chainReceivedAt() + pending.remaining();
                long earliest = pending.earliest(ClientSpellState.chainReceivedAt(), node);
                if (node.advance() != SpellChain.Advance.MANUAL || now < earliest || now > deadline)
                    return Optional.empty();
                spell = node.spell().value();
                chainSegment = pending.segments();
                // Existing chains do not recheck learning, head cooldowns or the charge already spent at the head.
                if (selectedChain.upfrontMana() && pending.segments() > 0) needsMana = false;
            } else {
                spell = selectedChain.head().spell().value();
                if (!slot.canCast(player, spell)
                        || ClientSpellState.chainCooldown(selected).filter(c -> c.remainingAt(now) > 0).isPresent()
                        || ClientSpellState.cooldown(spell.id()).isPresent()) return Optional.empty();
            }
        } else {
            if (pending != null) {
                var other = Spells.CHAIN_REGISTRY.get(pending.id());
                if (pending.casting() || other == null || !other.allowOtherSpells()
                        || pending.node() < 0 || pending.node() >= other.nodes().size()
                        || other.node(pending.node()).advance() != SpellChain.Advance.MANUAL) return Optional.empty();
            }
            if (!slot.canCast(player, spell) || ClientSpellState.cooldown(selected).isPresent())
                return Optional.empty();
        }

        int formIndex = ClientSpellState.currentForm(spell);
        var rule = spell.targetRule(player, formIndex);
        if (rule.indicators().isEmpty() && !(spell instanceof SpellIndicator.Layout)) return Optional.empty();
        int spellLevel = slot.level(player, spell);
        if (needsMana) {
            double cost = spell.manaCost(player, spellLevel, chainSegment)
                    * SpellPipeline.multiplier(player, "mana_cost_multiplier");
            if (Mana.get(player) + 1e-9 < cost) return Optional.empty();
        }
        // Like generic readiness, leave arbitrary custom selector logic to the server's actual start.
        if (rule.selector() == null) {
            SpellTarget target = TargetSelector.acquire(player, rule.targeting());
            if (TargetSelector.validate(player, rule.targeting(), target, false).isPresent()) return Optional.empty();
        }
        var aim = spell.previewTarget(player, spellLevel, chainSegment, formIndex);
        if (TargetSelector.lockBlocked(player, aim)) return Optional.empty();
        List<SpellIndicator.Placed> areas = spell instanceof SpellIndicator.Layout layout
                ? layout.previewAreas(player, aim, formIndex) : List.of();
        if (rule.indicators().isEmpty() && areas.isEmpty()) return Optional.empty();
        return Optional.of(new Preview(spell, aim, formIndex, areas));
    }
}
