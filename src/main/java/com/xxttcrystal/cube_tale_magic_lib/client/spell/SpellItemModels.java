package com.xxttcrystal.cube_tale_magic_lib.client.spell;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModItems;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

/** Codex and core models pick the cover/crystal colour of the carried spell's primary element (0 = arcane). */
@EventBusSubscriber(modid = CubeTaleMagicLib.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class SpellItemModels {
    public static final ResourceLocation ELEMENT = ResourceLocation.fromNamespaceAndPath(CubeTaleMagicLib.MOD_ID, "element");

    private SpellItemModels() {}

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            for (Item item : new Item[]{ModItems.SPELL_CODEX.get(), ModItems.SPELL_CORE.get(), ModItems.ENCHANTED_SPELL_CORE.get()})
                ItemProperties.register(item, ELEMENT, (stack, level, entity, seed) ->
                        ModItems.spellOf(stack).map(spell -> (float) ModItems.elementModelIndex(spell.value())).orElse(0f));
        });
    }
}
