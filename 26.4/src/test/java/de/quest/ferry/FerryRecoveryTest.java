package de.quest.ferry;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.*;

import de.quest.data.PlayerQuestData;
import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.entity.LecternBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.storage.CommandStorage;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.LevelChunk;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

final class FerryRecoveryTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        Items.WRITTEN_BOOK.builtInRegistryHolder().bindComponents(DataComponentMap.builder()
                .set(DataComponents.MAX_STACK_SIZE, 1).build());
    }

    @Test void theRotatedLocalClueSurvivesLossBeforeTheFirstDiscovery() {
        var world = mock(ServerLevel.class);
        var cache = mock(ServerChunkCache.class);
        var chunk = mock(LevelChunk.class);
        when(world.getChunkSource()).thenReturn(cache);
        when(cache.getChunkNow(anyInt(), anyInt())).thenReturn(chunk);

        for (var rotation : Rotation.values()) {
            var site = new FerrySites.Site("overworld-v2-0_0", "ruin", new BlockPos(32, 70, 32), rotation);
            var clue = site.origin().offset(new BlockPos(4, 2, 13).rotate(rotation));
            var support = site.origin().offset(new BlockPos(6, 0, 13).rotate(rotation));
            when(chunk.getBlockState(clue)).thenReturn(Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState());
            when(chunk.getBlockState(support)).thenReturn(Blocks.MOSSY_STONE_BRICKS.defaultBlockState());
            var document = site.origin().offset(new BlockPos(11, 1, 15).rotate(rotation));
            var stand = mock(LecternBlockEntity.class);
            var book = new ItemStack(Items.WRITTEN_BOOK);
            book.set(DataComponents.WRITTEN_BOOK_CONTENT, WrittenBookContent.EMPTY);
            when(stand.getBook()).thenReturn(book);
            when(world.getBlockEntity(document)).thenReturn(stand);
            assertFalse(FerryEvidence.TOLL.present(world, site));
            CustomData.update(DataComponents.CUSTOM_DATA, book, tag -> tag.putString(FerryEvidence.BOOK_MARKER, "move"));
            assertFalse(FerryEvidence.TOLL.present(world, site));
            CustomData.update(DataComponents.CUSTOM_DATA, book, tag -> tag.putString(FerryEvidence.BOOK_MARKER, "toll"));
            assertTrue(FerryEvidence.TOLL.present(world, site));
            assertTrue(FerrySites.missingAtAlternate(world, site, clue).isEmpty());

            when(world.getBlockEntity(document)).thenReturn(null);
            assertEquals(FerryEvidence.TOLL, FerrySites.missingAtAlternate(world, site, clue).orElseThrow());
            assertTrue(FerrySites.missingAtAlternate(world, site, clue.above()).isEmpty());
            when(chunk.getBlockState(support)).thenReturn(Blocks.AIR.defaultBlockState());
            assertTrue(FerrySites.missingAtAlternate(world, site, clue).isEmpty());
        }
    }

    @Test void aPersonalVisitCannotBeBorrowedFromAnotherRoadSiteOrPlayer() {
        var reader = new PlayerQuestData();
        var companion = new PlayerQuestData();
        assertTrue(FerryEvidence.REGISTER.record(reader, "a"));
        assertTrue(FerryEvidence.visited(reader, "a", "vault"));
        assertFalse(FerryEvidence.CHARTER.known(reader, "a"));
        assertFalse(FerryEvidence.visited(reader, "b", "vault"));
        assertFalse(FerryEvidence.visited(reader, "a", "inn"));
        assertFalse(FerryEvidence.visited(companion, "a", "vault"));
    }

    @Test void rumourCanLocateACertifiedTollWithNoLoadedChunks() {
        var world = mock(ServerLevel.class);
        var server = mock(MinecraftServer.class);
        var storage = mock(CommandStorage.class);
        var cache = mock(ServerChunkCache.class);
        when(world.dimension()).thenReturn(Level.OVERWORLD);
        when(world.registryAccess()).thenReturn(mock(RegistryAccess.class));
        when(world.getServer()).thenReturn(server);
        when(server.getCommandStorage()).thenReturn(storage);
        when(world.getChunkSource()).thenReturn(cache);
        var certificates = new CompoundTag();
        when(storage.get(FerrySites.CERTIFICATES)).thenReturn(certificates);
        var road = "overworld-v2-14_0";
        var toll = new BlockPos(230, 68, 12);
        var row = new CompoundTag();
        row.putInt("revision", 2);
        row.putString("dimension", Level.OVERWORLD.identifier().toString());
        for (var kind : FerrySites.KINDS) {
            var site = new CompoundTag();
            site.putLong("origin", toll.asLong());
            site.putString("rotation", "none");
            row.put(kind, site);
        }
        certificates.put(road, row);

        var lead = FerryDiscovery.rumour(world, BlockPos.ZERO, "").orElseThrow();
        assertEquals(road, lead.road());
        assertEquals(225, lead.distance());
        assertTrue(FerryDiscovery.rumour(world, BlockPos.ZERO, road).isEmpty());

        var damaged = mock(LevelChunk.class);
        when(damaged.getBlockState(any(BlockPos.class))).thenReturn(Blocks.AIR.defaultBlockState());
        when(cache.getChunkNow(14, 1)).thenReturn(damaged);
        assertTrue(FerryDiscovery.rumour(world, BlockPos.ZERO, "").isEmpty());
    }

    @Test void switchingToAnotherCertifiedRoadKeepsBothSetsOfEvidenceAndCannotRepeatAnEnding() {
        var world = mock(ServerLevel.class);
        var server = mock(MinecraftServer.class);
        var storage = mock(CommandStorage.class);
        when(world.getServer()).thenReturn(server);
        when(server.getCommandStorage()).thenReturn(storage);
        var certificates = new CompoundTag();
        when(storage.get(FerrySites.CERTIFICATES)).thenReturn(certificates);
        var original = "trial-overworld-v1-0_0";
        var different = "overworld-v2-14_0";
        var data = new PlayerQuestData();
        assertTrue(FerryEvidence.TOLL.record(data, original));
        assertTrue(FerryEvidence.CHARTER.record(data, different));
        data.setTradeRouteString("ferry.v1.alternative", different);
        assertFalse(FerryDiscovery.changeRoad(world, data, different));
        assertEquals(original, FerryDiscovery.road(data));

        var row = new CompoundTag();
        row.putInt("revision", 2);
        row.putString("dimension", Level.OVERWORLD.identifier().toString());
        for (String kind : FerrySites.KINDS) {
            var site = new CompoundTag();
            site.putLong("origin", new BlockPos(230, 68, 12).asLong());
            site.putString("rotation", "clockwise_90");
            row.put(kind, site);
        }
        certificates.put(different, row);
        assertTrue(FerryDiscovery.changeRoad(world, data, different));
        assertEquals(different, FerryDiscovery.road(data));
        assertTrue(FerryEvidence.TOLL.known(data, original));
        assertTrue(FerryEvidence.CHARTER.known(data, different));
        assertFalse(FerryStory.ready(data));
        assertFalse(FerryEvidence.TOLL.known(data, different));

        data.setTradeRouteString("ferry.v1." + different + ".testimony", "charter");
        assertFalse(FerryDiscovery.changeRoad(world, data, original));
        assertEquals("charter", FerryStory.decision(data));
    }

    @Test void theArchiveCanRequestAnUnloadedVisitedDocumentWithoutAwardingEvidence() {
        var world = mock(ServerLevel.class);
        var server = mock(MinecraftServer.class);
        var storage = mock(CommandStorage.class);
        var cache = mock(ServerChunkCache.class);
        when(world.dimension()).thenReturn(Level.OVERWORLD);
        when(world.getServer()).thenReturn(server);
        when(server.getCommandStorage()).thenReturn(storage);
        when(server.getLevel(any(ResourceKey.class))).thenReturn(world);
        when(world.getChunkSource()).thenReturn(cache);
        var certificates = new CompoundTag();
        when(storage.get(FerrySites.CERTIFICATES)).thenReturn(certificates);
        String road = "overworld-v2-0_0";
        var row = new CompoundTag();
        row.putInt("revision", 2);
        row.putString("dimension", Level.OVERWORLD.identifier().toString());
        var vault = new CompoundTag();
        vault.putLong("origin", new BlockPos(200, 30, 50).asLong());
        vault.putString("rotation", "none");
        row.put("vault", vault);
        certificates.put(road, row);
        var reader = new PlayerQuestData();
        FerryEvidence.REGISTER.record(reader, road);
        var otherPlayer = new PlayerQuestData();
        FerryEvidence.TOLL.record(otherPlayer, road);

        assertTrue(FerryDiscovery.canRecover(world, reader));
        assertFalse(FerryDiscovery.recover(world, reader));
        assertFalse(FerryEvidence.CHARTER.known(reader, road));
        assertFalse(FerryDiscovery.canRecover(world, otherPlayer));
    }

    @Test void aSavedChunkMustProveTheAbsenceAtTheExactDocumentPosition() {
        var site = new FerrySites.Site("overworld-v2-0_0", "vault", new BlockPos(200, 30, 50), Rotation.NONE);
        var claim = new FerryArchive.Claim(mock(ServerLevel.class), site, FerryEvidence.CHARTER);
        var pos = new ChunkPos(14, 6);
        var stored = new CompoundTag();
        stored.putInt("xPos", 14);
        stored.putInt("zPos", 6);
        stored.putString("Status", "minecraft:full");
        assertFalse(FerryArchive.missingFromSavedChunk(claim, pos, stored));

        var entries = new ListTag();
        stored.put("block_entities", entries);
        assertFalse(FerryArchive.missingFromSavedChunk(claim, new ChunkPos(13, 6), stored));
        assertTrue(FerryArchive.missingFromSavedChunk(claim, pos, stored));

        // A 26.4 status always takes precedence over the legacy spelling.
        stored.putString("status", "minecraft:features");
        assertFalse(FerryArchive.missingFromSavedChunk(claim, pos, stored));

        stored.remove("Status");
        stored.putString("status", "minecraft:full");
        assertTrue(FerryArchive.missingFromSavedChunk(claim, pos, stored));
    }

    @Test void aRotatedLegacyTollSignKeepsItsOriginalDiscoveryAnchor() {
        var world = mock(ServerLevel.class);
        var cache = mock(ServerChunkCache.class);
        var chunk = mock(LevelChunk.class);
        when(world.getChunkSource()).thenReturn(cache);
        when(cache.getChunkNow(anyInt(), anyInt())).thenReturn(chunk);
        var site = new FerrySites.Site("trial-overworld-v1-0_0", "ruin", new BlockPos(32, 70, 32), Rotation.CLOCKWISE_90);
        var signPos = new BlockPos(17, 71, 43);
        var sign = mock(SignBlockEntity.class);
        List<Component> authored = List.of(Component.literal("Alte Furt"), Component.literal("I – zu Fuß"),
                Component.literal("II – am Seil"), Component.literal("III – gesperrt"));
        when(sign.getText(SignTextSlot.FRONT)).thenReturn(new SignText(authored, authored, DyeColor.WHITE, false));
        when(world.getBlockEntity(signPos)).thenReturn(sign);
        when(chunk.getBlockState(new BlockPos(19, 72, 36))).thenReturn(Blocks.CHISELED_POLISHED_BLACKSTONE.defaultBlockState());
        when(chunk.getBlockState(new BlockPos(19, 70, 38))).thenReturn(Blocks.MOSSY_STONE_BRICKS.defaultBlockState());

        assertEquals(FerryEvidence.TOLL, FerryEvidence.at(site, signPos).orElseThrow());
        assertTrue(FerryEvidence.TOLL.present(world, site));
        when(sign.getText(SignTextSlot.FRONT)).thenReturn(SignText.EMPTY);
        assertFalse(FerryEvidence.TOLL.present(world, site));
    }
}
