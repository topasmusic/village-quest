package de.quest.caravan;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.levelgen.Heightmap;

/** Bounded, session-only observations of dry footing and clearance in visited columns. */
final class TradeRouteSurveyTerrain implements TradeRouteSurveyValidation.Terrain {
    static final byte UNKNOWN = -1;
    static final byte SAFE = 1;
    static final byte CLEAR = 2;
    static final byte LAND = 0;
    static final byte INLAND = 1;
    static final byte OCEAN = 2;
    private static final int BAND_HEIGHT = 8;
    private static final int OBSERVATION_RADIUS = 9;
    private static final int MAX_BANDS = 98_304;
    private static final int MAX_WATER_COLUMNS = 32_768;

    interface LoadedTerrain {
        boolean accessible(int x, int z);
        byte measureCell(BlockPos feet);
        int measureSurface(int x, int z);
    }

    private final LoadedTerrain source;
    private final Long2ObjectLinkedOpenHashMap<byte[]> bands = new Long2ObjectLinkedOpenHashMap<>();
    private final it.unimi.dsi.fastutil.longs.Long2IntLinkedOpenHashMap surfaces =
            new it.unimi.dsi.fastutil.longs.Long2IntLinkedOpenHashMap();

    TradeRouteSurveyTerrain(ServerLevel world) {
        this(new NativeTerrain(world));
    }

    TradeRouteSurveyTerrain(LoadedTerrain source) {
        this.source = source;
        surfaces.defaultReturnValue(Integer.MIN_VALUE);
    }

    /** Cells and defects are kept separately from route verdicts; geometry is always solved on install. */
    @Override
    public byte cell(int x, int y, int z) {
        int baseY = bandBase(y);
        long key = BlockPos.asLong(x, baseY, z);
        byte[] band = bands.getAndMoveToLast(key);
        if (band == null) {
            if (!source.accessible(x, z)) return UNKNOWN;
            band = observeBand(x, baseY, z, key);
        }
        return band[y - baseY];
    }

    @Override
    public byte water(int x, int z) {
        Integer surface = surface(x, z);
        return surface == null ? UNKNOWN : (byte) (surface & 3);
    }

    Integer surfaceY(int x, int z) {
        Integer surface = surface(x, z);
        return surface == null ? null : surface >> 2;
    }

    private Integer surface(int x, int z) {
        long key = columnKey(x, z);
        int known = surfaces.getAndMoveToLast(key);
        if (known != Integer.MIN_VALUE) return known;
        return source.accessible(x, z) ? observeSurface(x, z, key) : null;
    }

    void observeAround(BlockPos position, int budget) {
        for (int ring = 0; ring <= OBSERVATION_RADIUS; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dz = -ring; dz <= ring; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != ring) continue;
                    int x = position.getX() + dx;
                    int z = position.getZ() + dz;
                    for (int y = bandBase(position.getY() - 4); y <= position.getY() + 4; y += BAND_HEIGHT) {
                        long key = BlockPos.asLong(x, y, z);
                        if (!bands.containsKey(key) && source.accessible(x, z)) {
                            observeBand(x, y, z, key);
                            if (--budget == 0) return;
                        }
                    }
                    if (!surfaces.containsKey(columnKey(x, z)) && source.accessible(x, z)) {
                        observeSurface(x, z, columnKey(x, z));
                        if (--budget == 0) return;
                    }
                }
            }
        }
    }

    void invalidate(BlockPos pos) {
        // Collision shapes can depend on adjacent blocks. Feet probes include the floor and two high cells.
        for (int x = pos.getX() - 1; x <= pos.getX() + 1; x++) {
            for (int z = pos.getZ() - 1; z <= pos.getZ() + 1; z++) {
                surfaces.remove(columnKey(x, z));
                for (int y = bandBase(pos.getY() - 2); y <= pos.getY() + 2; y += BAND_HEIGHT) {
                    bands.remove(BlockPos.asLong(x, y, z));
                }
            }
        }
    }

    private byte[] observeBand(int x, int baseY, int z, long key) {
        byte[] result = new byte[BAND_HEIGHT];
        for (int i = 0; i < BAND_HEIGHT; i++) result[i] = source.measureCell(new BlockPos(x, baseY + i, z));
        if (bands.size() >= MAX_BANDS) bands.removeFirst();
        bands.put(key, result);
        return result;
    }

    private int observeSurface(int x, int z, long key) {
        int observed = source.measureSurface(x, z);
        if (surfaces.size() >= MAX_WATER_COLUMNS) surfaces.removeFirstInt();
        surfaces.put(key, observed);
        return observed;
    }

    private record NativeTerrain(ServerLevel world) implements LoadedTerrain {
        @Override public boolean accessible(int x, int z) {
            // Include adjacent chunks when collision-shape queries can cross a chunk edge.
            return world.hasChunk((x - 1) >> 4, (z - 1) >> 4)
                    && world.hasChunk((x + 1) >> 4, (z - 1) >> 4)
                    && world.hasChunk((x - 1) >> 4, (z + 1) >> 4)
                    && world.hasChunk((x + 1) >> 4, (z + 1) >> 4);
        }

        @Override public byte measureCell(BlockPos feet) {
            var problem = TradeRouteSurfaceResolver.footingProblem(world, feet);
            return problem == null ? SAFE | CLEAR
                    : (byte) ((problem.ordinal() + 1) << 2
                    | (TradeRouteSurfaceResolver.clearPassage(world, feet) ? CLEAR : 0));
        }

        @Override public int measureSurface(int x, int z) {
            int topY = world.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            BlockPos surface = new BlockPos(x, topY - 1, z);
            var state = world.getBlockState(surface);
            byte result = LAND;
            if (!state.getFluidState().isEmpty() || state.getCollisionShape(world, surface).isEmpty()) {
                for (int dy = 0; dy <= 2; dy++) {
                    BlockPos candidate = new BlockPos(x, topY - dy, z);
                    if (world.getFluidState(candidate).is(FluidTags.WATER)) {
                        result = world.getBiome(candidate).is(BiomeTags.IS_OCEAN) ? OCEAN : INLAND;
                        break;
                    }
                }
            }
            return (topY << 2) | result;
        }
    }

    static long columnKey(int x, int z) {
        return BlockPos.asLong(x, 0, z);
    }

    static boolean has(byte cell, byte flag) {
        return cell != UNKNOWN && (cell & flag) != 0;
    }

    static String problem(byte cell) {
        if (cell == UNKNOWN) return "unloaded";
        int category = cell >>> 2;
        return category == 0 ? "connection"
                : TradeRouteSurfaceResolver.FootingProblem.values()[category - 1].name().toLowerCase(java.util.Locale.ROOT);
    }

    private static int bandBase(int y) {
        return y & -BAND_HEIGHT;
    }
}
