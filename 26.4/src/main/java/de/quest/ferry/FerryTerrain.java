package de.quest.ferry;

import de.quest.ferry.FerryExpeditions.Layout;
import de.quest.ferry.FerryExpeditions.Stop;
import de.quest.ferry.FerryTrialStructure.Surface;
import de.quest.ferry.FerryTrialStructure.Terrain;
import java.util.HashMap;
import java.util.concurrent.CompletableFuture;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Util;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.block.Rotation;

final class FerryTerrain {
    private static final int DIRECTIONS = 24;
    private static final int CASTLE_INITIAL_TIERS=3;
    private static final int[] BANK_OFFSETS = {31, -30, 48, -47};

    private FerryTerrain() {}

    static BlockPos candidate(BlockPos origin, Stop stop, int cursor) {
        int ring=cursor/DIRECTIONS;
        if (stop==Stop.CASTLE) {
            // Each outer survey covers a new annulus. Its first rings get a pass per biome tier.
            int tierPass=FerryPlacement.MAX_CANDIDATES;
            int region=cursor/FerryPlacement.RECOVERY_LIMIT;
            int local=cursor%FerryPlacement.RECOVERY_LIMIT;
            int repeated=(CASTLE_INITIAL_TIERS-1)*tierPass;
            ring=region*(FerryPlacement.RECOVERY_LIMIT-repeated)/DIRECTIONS
                    +(local<tierPass*CASTLE_INITIAL_TIERS?local%tierPass:local-repeated)/DIRECTIONS;
        }
        int radius = switch (stop) {
            case CROSSING -> 610 + ring * 200;
            case VAULT -> 350 + ring * 85;
            case FORGE -> 675 + ring * 145;
            case CASTLE -> 430 + ring * 95;
            case CRYPT -> 175 + ring * 36;
            case WATCHTOWER -> 330 + ring * 97;
            case CARGO, MASTERWORK -> 310 + ring * 87;
        };
        double angle = (cursor * 11 % DIRECTIONS) * Math.TAU / DIRECTIONS;
        return origin.offset((int) Math.round(Math.cos(angle) * radius), 0, (int) Math.round(Math.sin(angle) * radius));
    }

    record Plan(Layout layout,long nanos,int attempts) {}

    static CompletableFuture<Plan> plan(ServerLevel world,BlockPos centre,Stop stop,int first,int count) {
        // Snapshot the border on the server thread. Stop at the first viable candidate
        // so an interrupted turn never skips an unexamined position.
        var points = new BlockPos[count];
        for (int i=0;i<count;i++) {
            var point=candidate(centre,stop,first+i);
            if (world.getWorldBorder().isWithinBounds(point)) points[i]=point;
        }
        var cache = world.getChunkSource();
        var generator=cache.getGenerator();
        var noise=cache.randomState();
        var biomes=stop==Stop.CASTLE?generator.getBiomeSource().createUncachedResolver(noise):null;
        var height=LevelHeightAccessor.create(world.getMinY(),world.getHeight());
        // The worker samples vanilla base columns only. It never acquires chunks or accesses level storage.
        return CompletableFuture.supplyAsync(() -> {
            long start=System.nanoTime();
            Terrain sampler=pos -> FerryTrialStructure.surface(
                    generator.getBaseColumn(pos.getX(),pos.getZ(),height,noise),height);
            for (int index=0;index<count;index++) {
                var point=points[index];
                if (point==null) continue;
                int cursor=first+index;
                Layout layout=null;
                if (biomes==null) layout=plan(point,stop,sampler,height.getMinY(),height.getMaxY());
                else {
                    var entrance=sampler.sample(point);
                    int level=entrance.height();
                    int preference=castleBiome(biomes.getNoiseBiome(QuartPos.fromBlock(point.getX()),
                            QuartPos.fromBlock(level),QuartPos.fromBlock(point.getZ())));
                    if (!entrance.wet() && preferredCastleBiome(cursor,preference)
                            && castleLandscape(point,level,preference,sampler))
                        layout=plan(point,stop,sampler,height.getMinY(),height.getMaxY());
                }
                long elapsed=System.nanoTime()-start;
                if (layout!=null || elapsed>=100_000_000L) return new Plan(layout,elapsed,index+1);
            }
            return new Plan(null,System.nanoTime()-start,count);
        },Util.backgroundExecutor().forName("VQ expedition terrain"));
    }

    static boolean preferredCastleBiome(int cursor,int tier) {
        int pass=(cursor%FerryPlacement.RECOVERY_LIMIT)/FerryPlacement.MAX_CANDIDATES;
        return pass<CASTLE_INITIAL_TIERS?tier==pass:tier<CASTLE_INITIAL_TIERS;
    }

    static int castleBiome(Holder<Biome> biome) {
        if (biome.is(Biomes.SNOWY_SLOPES) || biome.is(Biomes.FROZEN_PEAKS) || biome.is(Biomes.JAGGED_PEAKS)) return 0;
        if (biome.is(Biomes.GROVE) || biome.is(Biomes.SNOWY_TAIGA) || biome.is(Biomes.TAIGA)
                || biome.is(Biomes.WINDSWEPT_HILLS) || biome.is(Biomes.WINDSWEPT_GRAVELLY_HILLS)
                || biome.is(Biomes.STONY_SHORE) || biome.is(Biomes.SNOWY_BEACH)
                || biome.is(Biomes.STONY_PEAKS)) return 1;
        if (biome.is(Biomes.JUNGLE) || biome.is(Biomes.SPARSE_JUNGLE) || biome.is(Biomes.BAMBOO_JUNGLE)
                || biome.is(Biomes.MANGROVE_SWAMP) || biome.is(Biomes.DESERT)
                || biome.is(Biomes.SAVANNA) || biome.is(Biomes.SAVANNA_PLATEAU)
                || biome.is(Biomes.WINDSWEPT_SAVANNA) || biome.is(Biomes.BADLANDS)
                || biome.is(Biomes.ERODED_BADLANDS) || biome.is(Biomes.WOODED_BADLANDS)
                || biome.is(Biomes.OCEAN) || biome.is(Biomes.WARM_OCEAN)
                || biome.is(Biomes.LUKEWARM_OCEAN) || biome.is(Biomes.DEEP_LUKEWARM_OCEAN)) return 3;
        return 2;
    }

    static boolean castleLandscape(BlockPos entrance,int level,int tier,Terrain terrain) {
        int ridge=level;
        int valley=level;
        int dry=0;
        for (int dx=-1;dx<=1;dx++) for (int dz=-1;dz<=1;dz++) {
            if (dx==0 && dz==0) continue;
            var sample=terrain.sample(entrance.offset(dx*96,0,dz*96));
            if (sample.wet()) continue;
            dry++;
            ridge=Math.max(ridge,sample.height());
            valley=Math.min(valley,sample.height());
        }
        // Keep enough dry surroundings for a hillside or headland. A level plain has no relief.
        return dry>=3 && ridge-valley>=(tier==0?10:14)
                && (level>=78 || level-valley>=8 || ridge-level>=18);
    }

    static Layout plan(BlockPos point,Stop stop,Terrain sampler,int minY,int maxY) {
        var heightSamples = new HashMap<Long, Surface>();
        Terrain terrain=pos -> heightSamples.computeIfAbsent(pos.asLong(),ignored -> sampler.sample(pos));
        return switch (stop) {
            case CROSSING -> crossing(point,terrain,minY,maxY);
            case VAULT -> vault(point,terrain,minY,maxY);
            case CARGO -> cargo(point,terrain,minY,maxY);
            case CRYPT -> crypt(point,terrain,minY,maxY);
            default -> authored(point,stop,terrain,minY,maxY);
        };
    }

    private static Layout authored(BlockPos point, Stop stop, Terrain terrain, int minY, int maxY) {
        int width = switch (stop) {
            case FORGE -> 25; case CASTLE -> 61;
            case WATCHTOWER -> 19; case CARGO -> 29; case MASTERWORK -> 25;
            default -> throw new IllegalArgumentException("Legacy expedition");
        };
        int depth = switch (stop) {
            case FORGE -> 21; case CASTLE -> 51;
            case WATCHTOWER -> 21; case CARGO -> 24; case MASTERWORK -> 21;
            default -> throw new IllegalArgumentException("Legacy expedition");
        };
        for (var rotation : Rotation.values()) {
            var origin = offset(point, rotation, -width / 2, 0);
            var entrance = terrain.sample(point);
            int y = entrance.height();
            var approach=terrain.sample(offset(point,rotation,0,-1));
            if (entrance.wet() || y-4<minY || y+32>maxY
                    || approach.wet() || Math.abs(approach.height()-y)>1
                    || !solidSurface(origin,rotation,width-1,depth-1,terrain,y,3,3)) continue;
            var base = origin.atY(y - 2);
            int castleRevision = stop == Stop.CASTLE ? Layout.CURRENT_CASTLE_REVISION : 0;
            return new Layout(base,base,rotation,castleRevision,0,Layout.EARTHWORK_STRUCTURE_REVISION);
        }
        return null;
    }

    // Local x bounds, z bounds and the minimum solid ground height above each roof.
    private static final int[][] CRYPT_COVER = {
            {16, 24, 9, 12, 12}, {13, 27, 13, 29, 11},
            {5, 14, 15, 31, 9}, {26, 35, 19, 37, 9},
            {11, 29, 30, 43, 14}
    };

    static Layout crypt(BlockPos mouth, Terrain terrain, int minY, int maxY) {
        var entrance = terrain.sample(mouth);
        int baseY = entrance.height() - 11;
        if (entrance.wet() || baseY <= minY || baseY + 23 > maxY) return null;
        for (var turn : Rotation.values()) {
            var approach = terrain.sample(offset(mouth, turn, 0, -1));
            var apron = terrain.sample(offset(mouth, turn, 0, -3));
            if (approach.wet() || apron.wet() || Math.abs(approach.height() - entrance.height()) > 1
                    || Math.abs(apron.height() - entrance.height()) > 2) continue;
            var base = offset(mouth, turn, -20, 0).atY(baseY);
            var layout = new Layout(base,base,turn,0,Layout.CURRENT_CRYPT_REVISION,Layout.EARTHWORK_STRUCTURE_REVISION);
            if (cryptCover(layout, pos -> {
                var ground = terrain.sample(pos);
                return ground.wet() ? Integer.MIN_VALUE : ground.height();
            }, 4)) return layout;
        }
        return null;
    }

    static boolean cryptCover(Layout layout, ToIntFunction<BlockPos> solidTop) {
        return cryptCover(layout, solidTop, 1);
    }

    private static boolean cryptCover(Layout layout, ToIntFunction<BlockPos> solidTop, int step) {
        for (var area : CRYPT_COVER) {
            for (int x = area[0]; ; x = Math.min(x + step, area[1])) {
                for (int z = area[2]; ; z = Math.min(z + step, area[3])) {
                    if (solidTop.applyAsInt(offset(layout.origin(), layout.rotation(), x, z).atY(0))
                            < layout.origin().getY() + area[4]) return false;
                    if (z == area[3]) break;
                }
                if (x == area[1]) break;
            }
        }
        return true;
    }

    static Layout cargo(BlockPos point, Terrain terrain, int minY, int maxY) {
        // Search across the bank: the first two pier piles stand in water, the store stands on land.
        for (var turn : Rotation.values()) {
            for (int shift : new int[]{0, -6, 6, -12, 12}) {
                var tip = offset(point, turn, 0, shift);
                var water = terrain.sample(tip);
                if (!water.water() || !terrain.sample(offset(tip, turn, 0, 3)).water()) continue;
                int deck = water.height() + 1;
                if (deck - 2 < minY || deck + 14 > maxY) continue;
                var origin = offset(tip, turn, -14, 0);
                var bank = offset(origin, turn, 4, 13);
                if (!solidSurface(bank, turn, 21, 8, terrain, deck, 1, 1)
                        || !cargoBerth(origin, turn, terrain, deck)) continue;
                var base = origin.atY(deck - 2);
                return new Layout(base,base,turn,0,0,Layout.EARTHWORK_STRUCTURE_REVISION);
            }
        }
        return null;
    }

    private static boolean cargoBerth(BlockPos origin, Rotation turn, Terrain terrain, int deck) {
        // Match the four exposed outer piles in the current landing template.
        for (int x : new int[]{10, 18}) for (int z : new int[]{0, 4}) {
            var sample = terrain.sample(offset(origin, turn, x, z));
            if (!sample.water() || sample.height() != deck - 1) return false;
        }
        // The rear lane may meet a shallow grade, but at least one column must be level with the deck.
        boolean levelApproach = false;
        for (int x : new int[]{15, 16}) {
            var sample = terrain.sample(offset(origin, turn, x, 22));
            if (sample.wet() || Math.abs(sample.height() - deck) > 1) return false;
            levelApproach |= sample.height() == deck;
        }
        return levelApproach;
    }

    static Layout crossing(BlockPos centre, Terrain terrain, int minY, int maxY) {
        for (var turn : Rotation.values()) {
            for (int side = -16; side <= 16; side += 16) {
                int bankX = 0;
                Surface shore = null;
                Surface water = null;
                for (int x = -48; x <= 48; x += 8) {
                    var current = terrain.sample(offset(centre, turn, x, side));
                    if (current.water()) {
                        water = current;
                        continue;
                    }
                    if (shore != null && water != null && !current.wet() && x - bankX <= 54
                            && Math.abs(shore.height() - water.height()) <= 8
                            && Math.abs(current.height() - water.height()) <= 8) {
                        var layout = placeOnBank(centre, turn, bankX, side, shore, terrain, minY, maxY);
                        if (layout != null) return layout;
                    }
                    shore = current.wet() ? null : current;
                    bankX = x;
                    water = null;
                }
            }
        }
        return null;
    }

    private static Layout placeOnBank(BlockPos centre, Rotation turn, int bankX, int side, Surface shore,
                                      Terrain terrain, int minY, int maxY) {
        int level = shore.height();
        var toll = offset(centre, turn, bankX - 25, side - 14);
        if (level < minY + 4 || level + 24 > maxY
                || !solidSurface(toll, turn, 24, 24, terrain, level, 5, 4)) return null;
        for (int shift : BANK_OFFSETS) {
            var inn = offset(centre, turn, bankX - 36, side - 14 + shift);
            int ground = terrain.sample(offset(inn, turn, 8, 1)).height();
            if (Math.abs(ground - level) <= 6 && ground >= minY + 4 && ground + 24 <= maxY
                    && solidSurface(inn, turn, 31, 27, terrain, ground, 4, 5))
                return new Layout(toll.atY(level),inn.atY(ground-4),turn,0,0,Layout.EARTHWORK_STRUCTURE_REVISION);
        }
        return null;
    }

    static Layout vault(BlockPos centre, Terrain terrain, int minY, int maxY) {
        for (var turn : Rotation.values()) {
            var origin = offset(centre, turn, -30, -10);
            var portal = offset(origin, turn, 30, -26);
            var entry = terrain.sample(portal);
            int level = entry.height();
            var outside=terrain.sample(offset(origin,turn,30,-28));
            if (entry.wet() || outside.wet() || Math.abs(outside.height()-level)>2
                    || level-25<=minY || level+12>=maxY
                    || !solidSurface(origin, turn, 60, 61, terrain, level, 5, 18)
                    || !solidSurface(offset(origin, turn, 11, -25), turn, 38, 20, terrain, level, 7, 8)) continue;
            var basement = origin.atY(level - 24);
            return new Layout(basement,offset(basement,turn,11,-25),turn,0,0,Layout.EARTHWORK_STRUCTURE_REVISION);
        }
        return null;
    }

    private static boolean solidSurface(BlockPos origin, Rotation turn, int width, int depth, Terrain terrain,
                                        int height, int down, int up) {
        for (int row = 0; row <= 3; row++) {
            for (int col = 0; col <= 3; col++) {
                var sample = terrain.sample(offset(origin, turn, width * row / 3, depth * col / 3));
                if (sample.wet() || sample.height() < height - down || sample.height() > height + up) return false;
            }
        }
        return true;
    }

    private static BlockPos offset(BlockPos point, Rotation turn, int x, int z) {
        return FerryTrialStructure.offset(point, turn, x, z);
    }
}
