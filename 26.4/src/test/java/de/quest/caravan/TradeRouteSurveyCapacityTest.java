package de.quest.caravan;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import de.quest.data.QuestState;
import de.quest.kingdom.LivingKingdomsState;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

final class TradeRouteSurveyCapacityTest {
    @Test void thirtyThirdSurveyDoesNotPauseARouteAndCanRetryAfterDisconnect() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var quests = QuestState.TYPE.codec().parse(NbtOps.INSTANCE, new CompoundTag()).getOrThrow();
        var server = mock(MinecraftServer.class);
        var world = mock(ServerLevel.class);
        when(world.getServer()).thenReturn(server);
        when(world.dimension()).thenReturn(Level.OVERWORLD);
        when(server.overworld()).thenReturn(world);
        TradeRouteService.resetRuntimeState();
        try (var questLookup = mockStatic(QuestState.class); var kingdoms = mockStatic(LivingKingdomsState.class)) {
            questLookup.when(() -> QuestState.get(server)).thenReturn(quests);
            kingdoms.when(() -> LivingKingdomsState.get(server)).thenReturn(new LivingKingdomsState());
            ServerPlayer first = player(world, quests);
            assertTrue(TradeRouteService.startRouteSurvey(world, first, 0));
            for (int i = 1; i < 32; i++) assertTrue(TradeRouteService.startRouteSurvey(world, player(world, quests), 0));

            var next = player(world, quests);
            var data = quests.getPlayerData(next.getUUID());
            assertFalse(TradeRouteService.startRouteSurvey(world, next, 0));
            assertEquals(0, data.getTradeRouteInt("survey_route"));
            assertFalse(data.hasTradeRouteFlag("route_0_stopped"));

            TradeRouteService.handleDisconnect(first.getUUID());
            assertEquals(1, quests.getPlayerData(first.getUUID()).getTradeRouteInt("survey_route"));
            assertTrue(TradeRouteService.startRouteSurvey(world, next, 0));
            assertEquals(1, data.getTradeRouteInt("survey_route"));
        } finally {
            TradeRouteService.resetRuntimeState();
        }
    }

    private static ServerPlayer player(ServerLevel world, QuestState quests) {
        var player = mock(ServerPlayer.class);
        var owner = UUID.randomUUID();
        when(player.getUUID()).thenReturn(owner);
        when(player.level()).thenReturn(world);
        when(player.blockPosition()).thenReturn(new BlockPos(10, 64, 10));
        var data = quests.getPlayerData(owner);
        data.setTradeRouteInt("route_count", 1);
        data.setMilestoneFlag("kingdoms.route_permit.earned", true);
        return player;
    }
}
