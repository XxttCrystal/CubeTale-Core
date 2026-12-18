package com.xxttcrystal.cube_tale_magic_lib.api.attribute;

import java.util.List;
import java.util.Objects;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.player.Player;

public final class PlayerAttributeModifiers {
    private PlayerAttributeModifiers() {}

    public record Entry(Holder<Attribute> attribute, double amount, AttributeModifier.Operation operation) {
        public Entry {
            Objects.requireNonNull(attribute);
            Objects.requireNonNull(operation);
            if (!Double.isFinite(amount)) throw new IllegalArgumentException("Non-finite attribute modifier");
        }
    }

    public static boolean supports(Player player, List<Entry> entries) {
        return entries.stream().allMatch(entry -> player.getAttribute(entry.attribute()) != null);
    }

    public static void apply(Player player, ResourceLocation source, List<Entry> entries) {
        for (int index = 0; index < entries.size(); index++) {
            Entry entry = entries.get(index);
            var instance = player.getAttribute(entry.attribute());
            if (instance == null) continue;
            ResourceLocation id = source.withSuffix("/" + index);
            instance.removeModifier(id);
            instance.addTransientModifier(new AttributeModifier(id, entry.amount(), entry.operation()));
        }
    }

    public static void remove(Player player, ResourceLocation source, List<Entry> entries) {
        for (int index = 0; index < entries.size(); index++) {
            var instance = player.getAttribute(entries.get(index).attribute());
            if (instance != null) instance.removeModifier(source.withSuffix("/" + index));
        }
    }
}
