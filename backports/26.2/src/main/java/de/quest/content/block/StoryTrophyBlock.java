package de.quest.content.block;

import de.quest.kingdom.StoryRewardViews;
import de.quest.registry.ModBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class StoryTrophyBlock extends WallPlaqueBlock implements EntityBlock {
    private static final IntegerProperty CREST = IntegerProperty.create("crest", 0, 6);
    private static final java.util.List<String> CRESTS = java.util.List.of("OAK", "RIVER", "HILL", "STAR", "SHEAF", "BRIDGE");
    private final boolean standing;
    private final VoxelShape silhouette;

    public StoryTrophyBlock(Properties properties, boolean standing, VoxelShape silhouette) {
        super(properties);
        this.standing = standing;
        this.silhouette = silhouette;
        registerDefaultState(defaultBlockState().setValue(CREST, 0));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(CREST);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var state = standing ? defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite())
                : super.getStateForPlacement(context);
        if (state == null || !state.canSurvive(context.getLevel(), context.getClickedPos())) return null;
        var emblem = context.getItemInHand().getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)
                .copyTag().getStringOr("compactEmblem", "");
        return state.setValue(CREST, CRESTS.indexOf(emblem) + 1);
    }

    @Override protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        if (!standing) return super.getShape(state, world, pos, context);
        if (state.getValue(FACING).getAxis() == Direction.Axis.Z) return silhouette;
        final VoxelShape[] rotated = {net.minecraft.world.phys.shapes.Shapes.empty()};
        silhouette.forAllBoxes((x1, y1, z1, x2, y2, z2) -> rotated[0] = net.minecraft.world.phys.shapes.Shapes.or(rotated[0],
                net.minecraft.world.phys.shapes.Shapes.box(1 - z2, y1, x1, 1 - z1, y2, x2)));
        return rotated[0];
    }

    @Override protected boolean canSurvive(BlockState state, LevelReader world, BlockPos pos) {
        if (!standing) return super.canSurvive(state, world, pos);
        return world.getBlockState(pos.below()).isFaceSturdy(world, pos.below(), Direction.UP);
    }

    @Override protected BlockState updateShape(BlockState state, LevelReader world, ScheduledTickAccess ticks,
                                                BlockPos pos, Direction direction, BlockPos neighbor, BlockState neighborState,
                                                RandomSource random) {
        if (!standing) return super.updateShape(state, world, ticks, pos, direction, neighbor, neighborState, random);
        return direction == Direction.DOWN && !state.canSurvive(world, pos)
                ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState() : state;
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new Memory(pos, state);
    }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos, Player actor, BlockHitResult hit) {
        if (actor instanceof net.minecraft.server.level.ServerPlayer player && world.getBlockEntity(pos) instanceof Memory memory) {
            var realm = memory.components().getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY)
                    .copyTag().getStringOr("compactRealm", "");
            StoryRewardViews.inspectTrophy(player, realm);
        }
        return InteractionResult.SUCCESS;
    }

    public static final class Memory extends BlockEntity {
        public Memory(BlockPos pos, BlockState state) {
            super(ModBlockEntities.STORY_TROPHY, pos, state);
        }
    }
}
