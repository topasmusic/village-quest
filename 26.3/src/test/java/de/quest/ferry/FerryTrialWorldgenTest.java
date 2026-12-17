package de.quest.ferry;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashSet;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.RandomState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeAll;

final class FerryTrialWorldgenTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test void newWorldsHaveNoNativeFerrySetAndOldGridPositionsStayReadable() {
        assertNull(getClass().getResource("/data/village-quest/worldgen/structure_set/ferry_road/v2.json"));
        assertNotNull(getClass().getResource("/data/village-quest/worldgen/structure/ferry_road/v2.json"));
        var village = new BlockPos(-514, 72, 249);
        ChunkPos origin = FerryTrial.candidate(village, 0);
        var checked = new HashSet<ChunkPos>();
        for (int i = 0; i < 441; i++) {
            var candidate = FerryTrial.candidate(village, i);
            assertTrue(checked.add(candidate));
            int ring = ((int) Math.sqrt(i) + 1) / 2;
            assertEquals(ring * FerryTrialStructure.SPACING, Math.max(Math.abs(candidate.x() - origin.x()),
                    Math.abs(candidate.z() - origin.z())));
        }
    }

    @Test void routeFitsALevelCrossingAndRefusesDryFloodedOrAbruptSites() {
        FerryTrialStructure.Terrain crossing = pos -> pos.getX() >= -24 && pos.getX() <= 17
                ? new FerryTrialStructure.Surface(62, true, true) : new FerryTrialStructure.Surface(64, false, false);
        var plan = FerryTrialStructure.plan(BlockPos.ZERO, -64, 319, crossing);
        assertEquals(4, plan.size());
        assertEquals(FerryTrialStructure.APPROACH, plan.getFirst().template());
        assertEquals(64, plan.get(1).origin().getY());
        assertEquals(60, plan.get(2).origin().getY());
        assertEquals(40, plan.getLast().origin().getY());
        assertTrue(FerryTrialStructure.plan(BlockPos.ZERO, -64, 319,
                pos -> new FerryTrialStructure.Surface(64, false, false)).isEmpty());
        assertTrue(FerryTrialStructure.plan(BlockPos.ZERO, -64, 319,
                pos -> new FerryTrialStructure.Surface(62, true, true)).isEmpty());
        assertTrue(FerryTrialStructure.plan(BlockPos.ZERO, -64, 319, pos -> {
            var shore = crossing.sample(pos);
            return shore.wet() ? shore : new FerryTrialStructure.Surface(64 + 2 * Math.abs(pos.getZ()), false, false);
        }).isEmpty());
    }

    @Test void theTopBlockDistinguishesDryBanksWaterAndLavaEvenWithoutBoundBiomeTags() {
        var height = LevelHeightAccessor.create(60, 4);
        var air = Blocks.AIR.defaultBlockState();
        var stone = Blocks.STONE.defaultBlockState();
        var water = Blocks.WATER.defaultBlockState();
        var lava = Blocks.LAVA.defaultBlockState();
        assertEquals(new FerryTrialStructure.Surface(62, false, false),
                FerryTrialStructure.surface(new NoiseColumn(60, new BlockState[]{stone, stone, stone, air}), height));
        assertEquals(new FerryTrialStructure.Surface(62, true, true),
                FerryTrialStructure.surface(new NoiseColumn(60, new BlockState[]{stone, water, water, air}), height));
        assertEquals(new FerryTrialStructure.Surface(62, true, false),
                FerryTrialStructure.surface(new NoiseColumn(60, new BlockState[]{stone, lava, lava, air}), height));
    }

    @Test void terrainPlanningMeasuresVanillaBaseColumnsWithoutCreatingChunks() {
        var lookup=VanillaRegistries.createWorldLookup();
        var settings=lookup.lookupOrThrow(Registries.NOISE_SETTINGS).getOrThrow(NoiseGeneratorSettings.OVERWORLD);
        var biome=lookup.lookupOrThrow(Registries.BIOME).getOrThrow(Biomes.PLAINS);
        var noise=RandomState.create(lookup.lookupOrThrow(Registries.NOISE),224198L,settings.value());
        var generator=new NoiseBasedChunkGenerator(new FixedBiomeSource(biome),settings);
        var height=LevelHeightAccessor.create(settings.value().noiseSettings().minY(),settings.value().noiseSettings().height());
        var sampled=new HashSet<Long>();
        FerryTrialStructure.Terrain sampler=pos -> {
            assertTrue(sampled.add(pos.asLong()),"a candidate must not resample the same column");
            return FerryTrialStructure.surface(generator.getBaseColumn(pos.getX(),pos.getZ(),height,noise),height);
        };
        for(var stop:FerryExpeditions.Stop.values()) {
            int columns=0,accepted=0;
            long[] times=new long[24];
            for(int i=0;i<times.length;i++) {
                sampled.clear();
                var point=FerryTerrain.candidate(BlockPos.ZERO,stop,i);
                long start=System.nanoTime();
                var layout=FerryTerrain.plan(point,stop,sampler,height.getMinY(),height.getMaxY());
                times[i]=System.nanoTime()-start;
                columns+=sampled.size();
                if(layout!=null) accepted++;
            }
            java.util.Arrays.sort(times);
            assertTrue(columns>0);
            System.out.printf(java.util.Locale.ROOT,"Expedition base columns %s: %d candidates, %d layouts, %d columns, p95 %.2f ms%n",
                    stop,times.length,accepted,columns,times[22]/1_000_000.0);
        }
    }
}
