package com.xxttcrystal.cube_tale_magic_lib.api.form;

import com.xxttcrystal.cube_tale_magic_lib.api.attribute.PlayerAttributeModifiers;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

public record FormDefinition(Component name, Component description, @Nullable ResourceLocation icon,
                             List<FormPassive> passives, List<PlayerAttributeModifiers.Entry> modifiers,
                             List<Skill> skills) {
    public static final int MAX_SKILLS = 16;

    public FormDefinition {
        name = Objects.requireNonNull(name).copy();
        description = Objects.requireNonNull(description).copy();
        passives = List.copyOf(passives);
        modifiers = List.copyOf(modifiers);
        skills = List.copyOf(skills);
        if (skills.size() > MAX_SKILLS) throw new IllegalArgumentException("Too many form skills");
        var seen = new HashSet<ResourceLocation>();
        for (Skill skill : skills) {
            if (!seen.add(skill.spell())) throw new IllegalArgumentException("Duplicate form spell " + skill.spell());
        }
    }

    public record Skill(ResourceLocation spell, int level) {
        public Skill {
            Objects.requireNonNull(spell);
            if (level < 1) throw new IllegalArgumentException("A form spell requires a positive level");
        }
    }
}
