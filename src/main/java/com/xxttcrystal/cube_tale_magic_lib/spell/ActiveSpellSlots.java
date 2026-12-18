package com.xxttcrystal.cube_tale_magic_lib.spell;

import com.xxttcrystal.cube_tale_magic_lib.api.form.PlayerForms;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CastSource;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.CharacterSkills;
import com.xxttcrystal.cube_tale_magic_lib.api.spell.Spell;
import com.xxttcrystal.cube_tale_magic_lib.registry.Spells;
import com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

public final class ActiveSpellSlots {
    public static final int CHARACTER_START = 65536;

    private ActiveSpellSlots() {}

    public record Entry(ResourceLocation spell, int formLevel, boolean characterSkill) {
        public Entry(ResourceLocation spell, int formLevel) { this(spell, formLevel, false); }
        public boolean fromForm() { return formLevel > 0; }
        public CastSource source() { return fromForm() ? CastSource.FORM : CastSource.PLAYER; }
        public int level(Player player, Spell value) {
            return characterSkill ? value.properties().level()
                    : fromForm() ? Math.clamp(formLevel, value.properties().level(), value.properties().maxLevel())
                    : SpellKnowledge.level(player, value);
        }
        public boolean canCast(Player player, Spell value) { return characterSkill ? CharacterSkills.canUse(player, value) : fromForm() || SpellKnowledge.knows(player, value); }
    }

    public static Optional<Entry> entry(Player player, int slot) {
        if (slot >= CHARACTER_START) {
            var skills = CharacterSkills.available(player);
            int index = slot - CHARACTER_START;
            return index < skills.size() ? Optional.of(new Entry(skills.get(index).id(), 0, true)) : Optional.empty();
        }
        if (slot >= SpellSlots.MAX_STORED) {
            int index = slot - SpellSlots.MAX_STORED;
            return PlayerForms.current(player).filter(form -> index < form.skills().size())
                    .map(form -> form.skills().get(index)).map(skill -> new Entry(skill.spell(), skill.level(), false)).filter(ActiveSpellSlots::publicSlot);
        }
        if (slot < 0 || slot >= SpellSlots.count(player)) return Optional.empty();
        return SpellSlots.get(player).spell(slot).map(id -> new Entry(id, 0, false)).filter(ActiveSpellSlots::publicSlot);
    }

    private static boolean publicSlot(Entry entry) {
        Spell spell = Spells.REGISTRY.get(entry.spell());
        return spell == null || !spell.characterSkill();
    }

    public static int selected(Player player) {
        int stored = SpellSlots.get(player).selected();
        if (stored >= CHARACTER_START && entry(player, stored).isPresent()) return stored;
        int extra = PlayerForms.selectedSkill(player);
        if (extra >= 0 && extra < CHARACTER_START - SpellSlots.MAX_STORED && entry(player, SpellSlots.MAX_STORED + extra).isPresent()) return SpellSlots.MAX_STORED + extra;
        return stored >= CHARACTER_START ? 0 : SpellSlots.get(player).selected(SpellSlots.count(player));
    }

    public static List<Integer> visible(Player player) {
        List<Integer> slots = new ArrayList<>();
        int count = SpellSlots.count(player);
        for (int slot = 0; slot < count; slot++) {
            if (entry(player, slot).filter(entry -> Spells.REGISTRY.containsKey(entry.spell())).isPresent()) slots.add(slot);
        }
        int extras = Math.min(CHARACTER_START - SpellSlots.MAX_STORED,
                PlayerForms.current(player).map(form -> form.skills().size()).orElse(0));
        for (int index = 0; index < extras; index++) {
            int slot = SpellSlots.MAX_STORED + index;
            if (entry(player, slot).isPresent()) slots.add(slot);
        }
        int characters = CharacterSkills.available(player).size();
        for (int index = 0; index < characters; index++) slots.add(CHARACTER_START + index);
        return slots;
    }
}
