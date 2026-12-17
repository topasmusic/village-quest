package de.quest.hall;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A project fixture with the silhouette of a chest and no separate item storage. */
public final class HallBuilderChestBlock extends HallFixtureBlock {
    public HallBuilderChestBlock(Properties properties) {
        super(properties, Fixture.CRATE);
        registerDefaultState(defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH)
                .setValue(ChestBlock.TYPE, ChestType.SINGLE));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(HorizontalDirectionalBlock.FACING, ChestBlock.TYPE);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        var part = state.getValue(ChestBlock.TYPE);
        if (part == ChestType.SINGLE) return box(1, 0, 1, 15, 14, 15);
        var front = state.getValue(HorizontalDirectionalBlock.FACING);
        var seam = part == ChestType.LEFT ? front.getClockWise() : front.getCounterClockWise();
        return switch (seam) {
            case NORTH -> box(1, 0, 0, 15, 14, 15);
            case SOUTH -> box(1, 0, 1, 15, 14, 16);
            case EAST -> box(1, 0, 1, 16, 14, 15);
            case WEST -> box(0, 0, 1, 15, 14, 15);
            default -> throw new IllegalStateException("Nonhorizontal chest seam");
        };
    }
}
