package com.xxttcrystal.cube_tale_magic_lib.block;

import com.mojang.serialization.MapCodec;
import com.xxttcrystal.cube_tale_magic_lib.item.SpellCodexItem;
import com.xxttcrystal.cube_tale_magic_lib.registry.ModItems;
import com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellKnowledge;
import com.xxttcrystal.cube_tale_magic_lib.spell.knowledge.SpellStudy;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.LecternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Blocks for learning spells: the creative study table, the golden lectern and the observatory. */
public final class SpellStudyBlocks {
    private SpellStudyBlocks() {}

    /** Server: teach the spell a codex carries; shared by the creative table and the lectern. */
    static boolean teach(ServerPlayer player, ItemStack codex, SpellKnowledge.LearnSource source, BlockPos pos) {
        var spell = ModItems.spellOf(codex).orElse(null);
        if (spell == null) return false;
        var id = spell.key().location();
        boolean upgrading = SpellKnowledge.get(player).learned().contains(id);
        if (!SpellKnowledge.learn(player, id, ModItems.spellLevel(codex), source)) {
            player.displayClientMessage(Component.translatable("spell.cube_tale_magic_lib.study.already",
                    spell.value().displayName()).withStyle(ChatFormatting.GRAY), true);
            return false;
        }
        player.displayClientMessage(Component.translatable(upgrading ? "spell.cube_tale_magic_lib.study.upgraded"
                        : "spell.cube_tale_magic_lib.study.learned", spell.value().displayName())
                .withStyle(ChatFormatting.LIGHT_PURPLE), true);
        ServerLevel level = player.serverLevel();
        level.playSound(null, pos, SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.BLOCKS, 1f, 1.1f);
        level.sendParticles(ParticleTypes.ENCHANT, pos.getX() + 0.5, pos.getY() + 1.2, pos.getZ() + 0.5, 40, 0.4, 0.4, 0.4, 0.6);
        return true;
    }

    // ---------------------------------------------------------------- creative spell study

    /** Bookshelf-shaped table, creative tab only: hold a codex to learn it, empty hand opens the study screen. */
    public static class CreativeStudy extends Block {
        public static final MapCodec<CreativeStudy> CODEC = simpleCodec(CreativeStudy::new);

        public CreativeStudy(Properties properties) { super(properties); }

        @Override
        protected MapCodec<? extends Block> codec() { return CODEC; }

        @Override
        protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                                  InteractionHand hand, BlockHitResult hit) {
            if (!(stack.getItem() instanceof SpellCodexItem)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (player instanceof ServerPlayer server) teach(server, stack, SpellKnowledge.LearnSource.CREATIVE_STUDY, pos);
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (level.isClientSide) StudyScreens.openCreativeStudy(pos);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    // ---------------------------------------------------------------- golden lectern

    /** Study altar with the vanilla lectern shape: an unlearned codex is learned once its study conditions are met. */
    public static class GoldenLectern extends HorizontalDirectionalBlock {
        public static final MapCodec<GoldenLectern> CODEC = simpleCodec(GoldenLectern::new);

        public GoldenLectern(Properties properties) {
            super(properties);
            registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
        }

        @Override
        protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING); }

        @Nullable
        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
        }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return switch (state.getValue(FACING)) {
                case EAST -> LecternBlock.SHAPE_EAST;
                case SOUTH -> LecternBlock.SHAPE_SOUTH;
                case WEST -> LecternBlock.SHAPE_WEST;
                default -> LecternBlock.SHAPE_NORTH;
            };
        }

        @Override
        protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return LecternBlock.SHAPE_COLLISION;
        }

        @Override
        protected boolean useShapeForLightOcclusion(BlockState state) { return true; }

        @Override
        protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                                  InteractionHand hand, BlockHitResult hit) {
            if (!(stack.getItem() instanceof SpellCodexItem)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            var spell = ModItems.spellOf(stack).orElse(null);
            if (spell == null) return ItemInteractionResult.FAIL;
            // A learned book just opens, as anywhere else.
            if (SpellKnowledge.knows(player, spell.value())) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
            if (player instanceof ServerPlayer server) {
                if (SpellStudy.canLearn(server, spell.key().location())) {
                    teach(server, stack, SpellKnowledge.LearnSource.LECTERN, pos);
                } else {
                    server.displayClientMessage(Component.translatable("spell.cube_tale_magic_lib.study.not_met")
                            .withStyle(ChatFormatting.RED), true);
                    level.playSound(null, pos, SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 1f, 0.6f);
                }
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    // ---------------------------------------------------------------- observatory

    /** Opens the study tree; the server sends the player's progress along. */
    public static class Observatory extends HorizontalDirectionalBlock {
        public static final MapCodec<Observatory> CODEC = simpleCodec(Observatory::new);
        private static final VoxelShape SHAPE = Shapes.or(Block.box(1, 0, 1, 15, 2, 15), Block.box(2, 2, 2, 14, 8, 14),
                Block.box(5, 8, 5, 11, 16, 11));

        public Observatory(Properties properties) {
            super(properties);
            registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
        }

        @Override
        protected MapCodec<? extends HorizontalDirectionalBlock> codec() { return CODEC; }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING); }

        @Nullable
        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
        }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) { return SHAPE; }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer server) SpellStudy.sendProgress(server);
            else StudyScreens.openObservatory(pos);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }
}
