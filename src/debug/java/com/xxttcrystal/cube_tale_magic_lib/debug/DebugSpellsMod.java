package com.xxttcrystal.cube_tale_magic_lib.debug;

import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Debug mod: test spells for every cast mode, a test chain and the debug wand carrier. Development only. */
@Mod(DebugSpellsMod.ID)
public final class DebugSpellsMod {
    public static final String ID = "cube_tale_magic_lib_debug_spells";
    private static final DeferredRegister<Item> ITEMS = DeferredRegister.create(Registries.ITEM, ID);
    public static final DeferredHolder<Item, DebugWandItem> WAND = ITEMS.register("wand",
            () -> new DebugWandItem(new Item.Properties().stacksTo(1)));
    /** Plain item in the spell_foci tag: right click casts the selected spell-bar spell without a bracelet. */
    public static final DeferredHolder<Item, Item> FOCUS = ITEMS.register("focus", () -> new Item(new Item.Properties().stacksTo(1)));

    public DebugSpellsMod(IEventBus modBus) {
        DebugSpells.register(modBus);
        DebugEntitySpells.register(modBus);
        DebugChargeSpells.register(modBus);
        DebugChantSpells.register(modBus);
        DebugIndicatorSpells.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener(DebugSpellsMod::creativeTab);
    }

    private static void creativeTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
            event.accept(WAND.get());
            event.accept(FOCUS.get());
        }
    }
}
