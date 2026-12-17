package de.quest.hall;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public class HallFixtureBlock extends Block {
    public enum Fixture { CRATE, PLINTH, STONE }
    public static final IntegerProperty LIGHT = IntegerProperty.create("light", 0, 4);
    public static final int CRYSTAL_CELLS = 3;
    private final Fixture fixture;

    public HallFixtureBlock(Properties properties, Fixture fixture) {
        super(properties);
        this.fixture = fixture;
        registerDefaultState(defaultBlockState().setValue(LIGHT, 0));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(LIGHT); }

    public static boolean blocksCrystalPlacement(BlockGetter level, BlockPos target) {
        for (int dy = 1; dy <= CRYSTAL_CELLS; dy++) {
            if (level.getBlockState(target.below(dy)).getBlock() instanceof HallFixtureBlock hall
                    && hall.fixture == Fixture.STONE) return true;
        }
        return false;
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos here, CollisionContext context) {
        return switch (fixture) {
            case CRATE -> box(1, 0, 1, 15, 12, 15);
            case PLINTH -> Shapes.or(box(1, 0, 1, 15, 3, 15), box(4, 3, 4, 12, 10, 12),
                    box(2, 10, 2, 14, 13, 14));
            case STONE -> Shapes.or(box(1, 0, 1, 15, 3, 15), box(3, 3, 3, 13, 13, 13),
                    box(5, 13, 5, 11, 16, 11));
        };
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer actor) HallService.fixture(actor, pos, fixture, player.getMainHandItem());
        return InteractionResult.SUCCESS;
    }

    @Override protected InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (player instanceof ServerPlayer actor && hand == InteractionHand.MAIN_HAND) HallService.fixture(actor, pos, fixture, stack);
        return InteractionResult.SUCCESS;
    }
}
