package de.quest.caravan;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Chunk-safe surface selection for route surveys, ferries, and physical caravans. */
final class TradeRouteSurfaceResolver {
    private TradeRouteSurfaceResolver() {}

    static BlockPos findNearbyRoadSurface(ServerLevel world, BlockPos center, int radius) {
        if (world == null || center == null || !world.hasChunkAt(center)) {
            return null;
        }
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (int dx = -radius; dx <= radius; dx += 2) {
            for (int dz = -radius; dz <= radius; dz += 2) {
                BlockPos surface = safeSurface(world, center.getX() + dx, center.getZ() + dz);
                if (surface == null
                        || Math.abs(surface.getY() - center.getY()) > 4
                        || !isStableCaravanSurface(world, surface)
                        || !isRoadBlock(world.getBlockState(surface.below()))) {
                    continue;
                }
                double distance = surface.distSqr(center);
                if (distance < bestDistance) {
                    best = surface;
                    bestDistance = distance;
                }
            }
        }
        return best;
    }

    static BlockPos findNearbyRoadSurfaceNearY(ServerLevel world, BlockPos center, int radius,
                                                int verticalTolerance) {
        if (world == null || center == null || !world.hasChunkAt(center)) {
            return null;
        }
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                BlockPos surface = safeSurfaceNearY(world, center.getX() + dx, center.getY(),
                        center.getZ() + dz, verticalTolerance);
                if (surface == null
                        || !isStableCaravanSurfaceNearY(world, surface)
                        || !isRoadBlock(world.getBlockState(surface.below()))) {
                    continue;
                }
                double distance = surface.distSqr(center);
                if (distance < bestDistance) {
                    best = surface;
                    bestDistance = distance;
                }
            }
        }
        return best;
    }

    static BlockPos safeSurface(ServerLevel world, int x, int z) {
        BlockPos probe = new BlockPos(x, 64, z);
        if (!world.hasChunkAt(probe)) {
            return null;
        }
        int topY = world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        BlockPos feet = new BlockPos(x, topY, z);
        if (!world.getBlockState(feet).isAir()) {
            feet = feet.above();
        }
        BlockPos below = feet.below();
        BlockState belowState = world.getBlockState(below);
        if (!world.getBlockState(feet).isAir()
                || !world.getBlockState(feet.above()).isAir()
                || belowState.isAir()
                || !belowState.getFluidState().isEmpty()
                || belowState.is(BlockTags.LEAVES)
                || isDangerousSupport(belowState)
                || !supportsFooting(belowState.getCollisionShape(world, below))) {
            return null;
        }
        return feet;
    }

    static BlockPos safeSurfaceNearY(ServerLevel world, int x, int y, int z, int verticalTolerance) {
        if (world == null) {
            return null;
        }
        BlockPos chunkProbe = new BlockPos(x, y, z);
        if (!world.hasChunkAt(chunkProbe)) {
            return null;
        }
        for (int candidateY : verticalCandidates(y, verticalTolerance)) {
            BlockPos feet = new BlockPos(x, candidateY, z);
            if (isSafeFeetPosition(world, feet)) {
                return feet;
            }
        }
        return null;
    }

    static List<Integer> verticalCandidates(int centerY, int tolerance) {
        int safeTolerance = Math.max(0, tolerance);
        List<Integer> candidates = new ArrayList<>(safeTolerance * 2 + 1);
        candidates.add(centerY);
        for (int offset = 1; offset <= safeTolerance; offset++) {
            candidates.add(centerY + offset);
            candidates.add(centerY - offset);
        }
        return List.copyOf(candidates);
    }

    static BlockPos findCaravanSurface(ServerLevel world, BlockPos center, int radius) {
        if (world == null || center == null) {
            return null;
        }
        BlockPos fallback = null;
        for (int ring = 0; ring <= radius; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    if (ring > 0 && Math.abs(dx) != ring && Math.abs(dz) != ring) {
                        continue;
                    }
                    BlockPos candidate = safeSurface(world, center.getX() + dx, center.getZ() + dz);
                    if (candidate == null || !isStableCaravanSurface(world, candidate)) {
                        continue;
                    }
                    if (isRoadBlock(world.getBlockState(candidate.below()))) {
                        return candidate;
                    }
                    if (fallback == null) {
                        fallback = candidate;
                    }
                }
            }
            if (fallback != null && ring >= 2) {
                return fallback;
            }
        }
        return fallback;
    }

    static BlockPos findCaravanSurfaceNearY(ServerLevel world, BlockPos center, int radius,
                                             int verticalTolerance) {
        if (world == null || center == null) {
            return null;
        }
        BlockPos fallback = null;
        for (int ring = 0; ring <= radius; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    if (ring > 0 && Math.abs(dx) != ring && Math.abs(dz) != ring) {
                        continue;
                    }
                    BlockPos candidate = safeSurfaceNearY(world, center.getX() + dx, center.getY(),
                            center.getZ() + dz, verticalTolerance);
                    if (candidate == null || !isStableCaravanSurfaceNearY(world, candidate)) {
                        continue;
                    }
                    if (isRoadBlock(world.getBlockState(candidate.below()))) {
                        return candidate;
                    }
                    if (fallback == null) {
                        fallback = candidate;
                    }
                }
            }
            if (fallback != null && ring >= 2) {
                return fallback;
            }
        }
        return fallback;
    }

    static boolean isStableCaravanSurface(ServerLevel world, BlockPos center) {
        if (center == null) {
            return false;
        }
        int stableNeighbors = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                BlockPos neighbor = safeSurface(world, center.getX() + dx, center.getZ() + dz);
                if (neighbor != null && Math.abs(neighbor.getY() - center.getY()) <= 1) {
                    stableNeighbors++;
                }
            }
        }
        return stableNeighbors >= 5;
    }

    static boolean isStableCaravanSurfaceNearY(ServerLevel world, BlockPos center) {
        if (center == null) {
            return false;
        }
        int stableNeighbors = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                BlockPos neighbor = safeSurfaceNearY(world, center.getX() + dx, center.getY(),
                        center.getZ() + dz, 1);
                if (neighbor != null && Math.abs(neighbor.getY() - center.getY()) <= 1) {
                    stableNeighbors++;
                }
            }
        }
        return stableNeighbors >= 5;
    }

    static BlockPos findNearbySafeSurface(ServerLevel world, int x, int z, int radius) {
        BlockPos center = safeSurface(world, x, z);
        if (center != null) {
            return center;
        }
        for (int ring = 1; ring <= radius; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    if (Math.abs(dx) != ring && Math.abs(dz) != ring) {
                        continue;
                    }
                    BlockPos candidate = safeSurface(world, x + dx, z + dz);
                    if (candidate != null) {
                        return candidate;
                    }
                }
            }
        }
        return null;
    }

    static BlockPos findNearbySafeSurfaceNearY(ServerLevel world, int x, int y, int z,
                                                int radius, int verticalTolerance) {
        BlockPos center = safeSurfaceNearY(world, x, y, z, verticalTolerance);
        if (center != null) {
            return center;
        }
        for (int ring = 1; ring <= radius; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    if (Math.abs(dx) != ring && Math.abs(dz) != ring) {
                        continue;
                    }
                    BlockPos candidate = safeSurfaceNearY(world, x + dx, y, z + dz, verticalTolerance);
                    if (candidate != null) {
                        return candidate;
                    }
                }
            }
        }
        return null;
    }

    static boolean isRoadBlock(BlockState state) {
        return state.is(Blocks.DIRT_PATH)
                || state.is(Blocks.GRAVEL)
                || state.is(Blocks.COBBLESTONE)
                || state.is(Blocks.STONE_BRICKS)
                || state.is(Blocks.OAK_PLANKS)
                || state.is(Blocks.SPRUCE_PLANKS)
                || state.is(Blocks.STONE_SLAB)
                || state.is(Blocks.COBBLESTONE_SLAB)
                || state.is(Blocks.OAK_SLAB)
                || state.is(Blocks.SPRUCE_SLAB)
                || state.is(BlockTags.STAIRS);
    }

    private static boolean isDangerousSupport(BlockState state) {
        return state.is(Blocks.MAGMA_BLOCK)
                || state.is(Blocks.CACTUS)
                || state.is(Blocks.CAMPFIRE)
                || state.is(Blocks.SOUL_CAMPFIRE)
                || state.is(Blocks.POWDER_SNOW);
    }

    static boolean supportsFooting(VoxelShape shape) {
        return de.quest.village.BlockFootingPolicy.supportsFooting(shape);
    }

    enum FootingProblem { GAP, HEADROOM, WATER, HAZARD }

    private static final VoxelShape MERCHANT_CENTER = Shapes.box(0.20, 0, 0.20, 0.80, 1, 0.80);

    static boolean clearPassage(BlockGetter world, BlockPos feet) {
        return clearCell(world, feet) && clearCell(world, feet.above());
    }

    private static boolean clearCell(BlockGetter world, BlockPos position) {
        BlockState state = world.getBlockState(position);
        if (!state.getFluidState().isEmpty()) return false;
        VoxelShape shape = state.getCollisionShape(world, position);
        if (shape.isEmpty()) return true;
        // The merchant fits beside an open panel. Closed doors still require the player to open them.
        // Pack mules continue to use their wider native body and their own navigation.
        return state.getBlock() instanceof DoorBlock && state.getValue(DoorBlock.OPEN)
                && !Shapes.joinIsNotEmpty(shape, MERCHANT_CENTER, BooleanOp.AND);
    }

    static FootingProblem footingProblem(net.minecraft.world.level.BlockGetter world, BlockPos feet) {
        BlockPos below = feet.below();
        BlockState belowState = world.getBlockState(below);
        if (!world.getBlockState(feet).getFluidState().isEmpty() || !world.getBlockState(feet.above()).getFluidState().isEmpty()
                || !belowState.getFluidState().isEmpty()) return FootingProblem.WATER;
        if (!clearPassage(world, feet)) return FootingProblem.HEADROOM;
        if (belowState.isAir()) return FootingProblem.GAP;
        if (belowState.is(BlockTags.LEAVES) || isDangerousSupport(belowState)) return FootingProblem.HAZARD;
        if (!supportsFooting(belowState.getCollisionShape(world, below))) return FootingProblem.GAP;
        return null;
    }

    private static boolean isSafeFeetPosition(ServerLevel world, BlockPos feet) {
        return footingProblem(world, feet) == null;
    }
}
