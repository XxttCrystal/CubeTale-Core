package com.xxttcrystal.cube_tale_magic_lib.registry;

import com.xxttcrystal.cube_tale_magic_lib.CubeTaleMagicLib;
import com.xxttcrystal.cube_tale_magic_lib.block.MagicMirrorBlock;
import com.xxttcrystal.cube_tale_magic_lib.block.SpellStudyBlocks;
import java.util.function.Function;
import java.util.function.Supplier;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.DoubleHighBlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * Spell learning and loadout blocks. The creative spell study is creative-only (no recipe); the golden lectern,
 * magic mirror and observatory have recipes. These, their handheld forms and the bracelet share a creative tab.
 */
public final class ModBlocks {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(CubeTaleMagicLib.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(CubeTaleMagicLib.MOD_ID);
    private static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, CubeTaleMagicLib.MOD_ID);

    public static final DeferredBlock<SpellStudyBlocks.CreativeStudy> CREATIVE_SPELL_STUDY = block("creative_spell_study",
            SpellStudyBlocks.CreativeStudy::new, () -> BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_PURPLE)
                    .strength(-1f, 3_600_000f).noLootTable().sound(SoundType.WOOD).lightLevel(s -> 7), Rarity.EPIC);
    public static final DeferredBlock<SpellStudyBlocks.GoldenLectern> GOLDEN_LECTERN = block("golden_lectern",
            SpellStudyBlocks.GoldenLectern::new, () -> BlockBehaviour.Properties.of().mapColor(MapColor.GOLD)
                    .strength(3f, 6f).requiresCorrectToolForDrops().sound(SoundType.METAL).noOcclusion(), Rarity.UNCOMMON);
    public static final DeferredBlock<MagicMirrorBlock> MAGIC_MIRROR = BLOCKS.register("magic_mirror",
            () -> new MagicMirrorBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(2.5f, 6f)
                    .requiresCorrectToolForDrops().sound(SoundType.AMETHYST).noOcclusion().lightLevel(s -> 5)
                    .pushReaction(PushReaction.DESTROY)));
    public static final DeferredItem<DoubleHighBlockItem> MAGIC_MIRROR_ITEM = ITEMS.register("magic_mirror",
            () -> new DoubleHighBlockItem(MAGIC_MIRROR.get(), new Item.Properties().rarity(Rarity.UNCOMMON)));
    public static final DeferredBlock<SpellStudyBlocks.Observatory> OBSERVATORY = block("observatory",
            SpellStudyBlocks.Observatory::new, () -> BlockBehaviour.Properties.of().mapColor(MapColor.STONE)
                    .strength(2.5f, 6f).requiresCorrectToolForDrops().sound(SoundType.COPPER).noOcclusion(), Rarity.UNCOMMON);

    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> TAB = TABS.register("magic_blocks", () ->
            CreativeModeTab.builder()
                    .title(Component.translatable("itemGroup.cube_tale_magic_lib.magic_blocks"))
                    .icon(() -> new ItemStack(ModItems.MANA_BRACELET.get()))
                    .withTabsBefore(ModItems.SPELL_TAB.getKey())
                    .displayItems((parameters, output) -> {
                        output.accept(ModItems.MANA_BRACELET.get());
                        output.accept(GOLDEN_LECTERN.get());
                        output.accept(MAGIC_MIRROR_ITEM.get());
                        output.accept(ModItems.HANDHELD_MAGIC_MIRROR.get());
                        output.accept(OBSERVATORY.get());
                        output.accept(ModItems.HANDHELD_OBSERVATORY.get());
                        output.accept(CREATIVE_SPELL_STUDY.get());
                    })
                    .build());

    private ModBlocks() {}

    private static <B extends Block> DeferredBlock<B> block(String name, Function<BlockBehaviour.Properties, B> factory,
                                                           Supplier<BlockBehaviour.Properties> properties, Rarity rarity) {
        DeferredBlock<B> block = BLOCKS.register(name, () -> factory.apply(properties.get()));
        ITEMS.register(name, () -> new BlockItem(block.get(), new Item.Properties().rarity(rarity)));
        return block;
    }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        TABS.register(modBus);
    }
}
