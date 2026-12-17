package de.quest.village;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.io.InputStream;
import java.util.List;
import java.util.Optional;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.Bootstrap;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Exercises the data fixing used by Minecraft's structure template manager. */
final class GuildCornerRuntimeTemplateTest {
    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @ParameterizedTest
    @ValueSource(strings = {"generic", "desert"})
    void bundledPresetRemainsValidAfterMinecraftDataFixesIt(String style) throws Exception {
        var template = loadTemplate(style);
        assertEquals(1, template.filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), Blocks.LADDER).size(),
                style + " must load its authored Notice Post into the runtime template palette");
    }

    @Test
    void fullPresetFitsTheSnowCoveredGrassClearingInTheReportedVillage() throws Exception {
        var template = loadTemplate("generic");
        var world = mock(net.minecraft.server.level.ServerLevel.class);
        var server = mock(net.minecraft.server.MinecraftServer.class);
        var chunks = mock(net.minecraft.server.level.ServerChunkCache.class);
        var chunk = mock(net.minecraft.world.level.chunk.LevelChunk.class);
        var border = mock(net.minecraft.world.level.border.WorldBorder.class);
        var storage = mock(net.minecraft.world.level.storage.DimensionDataStorage.class);
        when(world.getServer()).thenReturn(server);
        when(server.overworld()).thenReturn(world);
        when(world.getDataStorage()).thenReturn(storage);
        when(storage.computeIfAbsent(de.quest.data.QuestState.TYPE))
                .thenReturn(de.quest.data.QuestState.TYPE.constructor().get());
        when(world.getChunkSource()).thenReturn(chunks);
        when(chunks.getChunkNow(anyInt(), anyInt())).thenReturn(chunk);
        when(world.getWorldBorder()).thenReturn(border);
        when(border.isWithinBounds(any(BlockPos.class))).thenReturn(true);
        when(world.getMinY()).thenReturn(-64);
        when(world.getMaxY()).thenReturn(320);
        when(world.getEntities(nullable(net.minecraft.world.entity.Entity.class),
                any(net.minecraft.world.phys.AABB.class), any())).thenReturn(List.of());
        when(world.getHeight(any(), anyInt(), anyInt())).thenAnswer(call ->
                snowyGrassHeight(call.getArgument(1), call.getArgument(2)) + 2);
        when(world.getBlockState(any(BlockPos.class))).thenAnswer(call -> {
            BlockPos pos = call.getArgument(0);
            int height = snowyGrassHeight(pos.getX(), pos.getZ());
            if (pos.getY() < height) return Blocks.DIRT.defaultBlockState();
            if (pos.getY() == height) return (pos.getX() <= 22 ? Blocks.DIRT_PATH : Blocks.GRASS_BLOCK).defaultBlockState();
            if (pos.getY() == height + 1 && pos.getX() > 22) return Blocks.SNOW.defaultBlockState();
            return Blocks.AIR.defaultBlockState();
        });

        // The 26.3 dirt tag omits grass. The road and the two height bands match the saved site at X/Z 27/253.
        var road = new GuildCornerCandidateSearch.StructureFootprint(10, 22, 250, 260);
        var house = new GuildCornerCandidateSearch.StructureFootprint(33, 38, 250, 257);
        var marker = new de.quest.content.story.ShadowsTradeRoadEncounterService.VillageMarker(
                "21_259", 21, 259, -56, 99, 191, 328, List.of(road, house), List.of(house), List.of(road));
        var service = GuildCornerPlacementService.class;
        var handleClass = Class.forName(service.getName() + "$TemplateHandle");
        var constructor = handleClass.getDeclaredConstructor(GuildCornerLandmarkState.CornerStyle.class, StructureTemplate.class);
        constructor.setAccessible(true);
        var handle = constructor.newInstance(GuildCornerLandmarkState.CornerStyle.SNOWY, template);
        var find = service.getDeclaredMethod("findBestSite", net.minecraft.server.level.ServerLevel.class,
                handleClass, List.class, marker.getClass(), boolean.class);
        find.setAccessible(true);
        Block previous = de.quest.registry.ModBlocks.GUILD_NOTICE_POST;
        de.quest.registry.ModBlocks.GUILD_NOTICE_POST = Blocks.LADDER;
        try {
            var candidate = new GuildCornerCandidateSearch.Candidate(27, 253,
                    GuildCornerLandmarkState.CornerFacing.EAST);
            assertNotNull(find.invoke(null, world, handle, List.of(candidate), marker, false),
                    "the full structure should fit on the snow-covered grass beside the road");
        } finally {
            de.quest.registry.ModBlocks.GUILD_NOTICE_POST = previous;
        }
    }

    private static int snowyGrassHeight(int x, int z) {
        return x <= 23 && z >= 252 || x == 24 && z >= 253 || x == 25 && z >= 254
                || x <= 27 && z >= 255 ? 89 : 88;
    }

    private StructureTemplate loadTemplate(String style) throws Exception {
        String resource = "/data/village-quest/structure/guild_corner/" + style + ".nbt";
        CompoundTag authored;
        try (InputStream input = getClass().getResourceAsStream(resource)) {
            assertNotNull(input, resource);
            authored = NbtIo.readCompressed(input, NbtAccounter.unlimitedHeap());
        }
        CompoundTag updated = DataFixTypes.STRUCTURE.updateToCurrentVersion(
                DataFixers.getDataFixer(), authored, NbtUtils.getDataVersion(authored));
        assertTrue(GuildCornerTemplateContract.isValid(updated),
                style + " must pass the runtime safety contract after Minecraft data fixing");
        var template = new StructureTemplate();
        template.load(templateBlockLookup(), updated);
        return template;
    }

    @SuppressWarnings("unchecked")
    private static HolderGetter<Block> templateBlockLookup() {
        HolderGetter<Block> lookup = mock(HolderGetter.class);
        when(lookup.get(any(ResourceKey.class))).thenAnswer(call -> {
            ResourceKey<Block> key = call.getArgument(0);
            if (key.identifier().toString().equals("village-quest:guild_notice_post"))
                return Optional.of(Blocks.LADDER.builtInRegistryHolder());
            return BuiltInRegistries.BLOCK.get(key).map(holder -> (Holder.Reference<Block>) holder);
        });
        return lookup;
    }
}
