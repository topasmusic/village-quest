package de.quest.compat;

import de.quest.data.QuestState;
import de.quest.quest.daily.DailyQuestService;
import de.quest.reputation.ReputationDamageAdapter;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntConsumer;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Display;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.DimensionDataStorage;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

class TimberTalesFellingTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void queuedFellingCreditsOnlyRemovedLogsToThePlayerWhoFinishedCutting() {
        ServerLevel world = worldWithTerrain(QuestState.TYPE.constructor().get());
        ServerPlayer cutter = mock(ServerPlayer.class);
        ServerPlayer otherPlayer = mock(ServerPlayer.class);
        BlockState log = mock(BlockState.class);
        when(log.is(BlockTags.LOGS)).thenReturn(true);
        BlockState cutVisual = mock(BlockState.class);
        BlockState leaves = mock(BlockState.class);
        AtomicInteger cutterProgress = new AtomicInteger();
        AtomicInteger otherProgress = new AtomicInteger();
        Object queuedTree = new Object();
        Object otherTree = new Object();

        try (var daily = mockStatic(DailyQuestService.class)) {
            daily.<IntConsumer>when(() -> DailyQuestService.captureWoodcuttingProgress(world, cutter))
                    .thenReturn(cutterProgress::addAndGet);
            daily.<IntConsumer>when(() -> DailyQuestService.captureWoodcuttingProgress(world, otherPlayer))
                    .thenReturn(otherProgress::addAndGet);

            TimberTalesFelling.withPlayer(world, cutter, Map.of(BlockPos.ZERO, log),
                    () -> TimberTalesFelling.remember(queuedTree));
            TimberTalesFelling.withPlayer(world, otherPlayer, Map.of(),
                    () -> TimberTalesFelling.remember(otherTree));

            TimberTalesFelling.removed(world, queuedTree, BlockPos.ZERO, cutVisual);
            TimberTalesFelling.removed(world, queuedTree, BlockPos.ZERO.above(), log);
            TimberTalesFelling.removed(world, queuedTree, BlockPos.ZERO.above(2), leaves);
            TimberTalesFelling.finish(queuedTree);
            TimberTalesFelling.finish(queuedTree);
            TimberTalesFelling.finish(otherTree);

            assertEquals(2, cutterProgress.get());
            assertEquals(0, otherProgress.get());
        }
    }

    @Test
    void removedBlocksProtectTerrainEvenWithoutAnActiveWoodQuest() {
        QuestState state = QuestState.TYPE.constructor().get();
        ServerLevel world = worldWithTerrain(state);
        ServerPlayer cutter = mock(ServerPlayer.class);
        BlockState leaves = mock(BlockState.class);
        Object queuedTree = new Object();
        BlockPos removed = new BlockPos(32, 64, 0);

        try (var daily = mockStatic(DailyQuestService.class)) {
            TimberTalesFelling.withPlayer(world, cutter, Map.of(),
                    () -> TimberTalesFelling.remember(queuedTree));
            assertFalse(state.isTerrainModified(removed, 0));
            TimberTalesFelling.removed(world, queuedTree, removed, leaves);
            TimberTalesFelling.finish(queuedTree);
            assertTrue(state.isTerrainModified(removed, 0));
            assertFalse(state.isTerrainModified(BlockPos.ZERO, 0));
        }
    }

    @Test
    void nativeBreakRestoresTheOriginalStateOnceAndCancellationDiscardsIt() {
        ServerLevel world = mock(ServerLevel.class);
        ServerPlayer cutter = mock(ServerPlayer.class);
        BlockState visual = mock(BlockState.class);
        BlockState log = mock(BlockState.class);

        TimberTalesFelling.rememberSingleCut(world, cutter, BlockPos.ZERO, visual, log);
        assertSame(log, TimberTalesFelling.finishSingleCut(world, cutter, BlockPos.ZERO, visual));
        assertSame(visual, TimberTalesFelling.finishSingleCut(world, cutter, BlockPos.ZERO, visual));

        TimberTalesFelling.rememberSingleCut(world, cutter, BlockPos.ZERO, visual, log);
        TimberTalesFelling.cancelSingleCut(cutter);
        assertSame(visual, TimberTalesFelling.finishSingleCut(world, cutter, BlockPos.ZERO, visual));
    }

    @Test
    void onlyTheActualFallingTreeDisplayCarriesTheCuttersReputation() {
        ServerLevel world = mock(ServerLevel.class);
        ServerPlayer cutter = mock(ServerPlayer.class);
        UUID playerId = UUID.randomUUID();
        when(cutter.getUUID()).thenReturn(playerId);
        Display.BlockDisplay treeDisplay = mock(Display.BlockDisplay.class);
        Display.BlockDisplay unrelatedDisplay = mock(Display.BlockDisplay.class);
        Object queuedTree = new Object();
        try (var daily = mockStatic(DailyQuestService.class)) {
            TimberTalesFelling.withPlayer(world, cutter, Map.of(),
                    () -> TimberTalesFelling.remember(queuedTree));
            TimberTalesFelling.rememberImpactSource(queuedTree, treeDisplay);
            TimberTalesFelling.finish(queuedTree);
        }
        DamageSource damage = mock(DamageSource.class);
        when(damage.getDirectEntity()).thenReturn(treeDisplay);
        assertNull(ReputationDamageAdapter.attacker(damage));
        when(damage.is(DamageTypes.FALLING_BLOCK)).thenReturn(true);
        assertEquals(playerId, ReputationDamageAdapter.attacker(damage));
        when(damage.getDirectEntity()).thenReturn(unrelatedDisplay);
        assertNull(ReputationDamageAdapter.attacker(damage));
    }

    private static ServerLevel worldWithTerrain(QuestState state) {
        ServerLevel world = mock(ServerLevel.class);
        MinecraftServer server = mock(MinecraftServer.class);
        DimensionDataStorage storage = mock(DimensionDataStorage.class);
        when(world.getServer()).thenReturn(server);
        when(server.overworld()).thenReturn(world);
        when(world.getDataStorage()).thenReturn(storage);
        when(world.dimension()).thenReturn(Level.OVERWORLD);
        when(storage.computeIfAbsent(QuestState.TYPE)).thenReturn(state);
        return world;
    }
}
