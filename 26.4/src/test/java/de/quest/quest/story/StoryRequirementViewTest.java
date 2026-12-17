package de.quest.quest.story;

import static de.quest.quest.story.StoryArcType.SHRINES_BETWEEN_ROADS;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import de.quest.caravan.TradeRouteService;
import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.quest.ProgressionRequirement;
import de.quest.questmaster.QuestMasterProgressionService;
import de.quest.shrine.VillageBondProgression;
import de.quest.shrine.VillageIntroRequestService;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class StoryRequirementViewTest {
    @BeforeAll static void bootstrapMinecraft() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @Test void shrinesKeepsEveryGateVisibleWhileCoreSlotIsOccupied() {
        var owner = UUID.randomUUID();
        var data = new PlayerQuestData();
        data.setActiveStoryArc(StoryLane.CORE, StoryArcType.FAILING_HARVEST);
        var world = mock(ServerLevel.class);
        var server = mock(MinecraftServer.class);
        var player = mock(ServerPlayer.class);
        var state = mock(QuestState.class);
        when(player.getUUID()).thenReturn(owner);
        when(world.getServer()).thenReturn(server);
        when(state.getPlayerData(owner)).thenReturn(data);
        try (var states = mockStatic(QuestState.class);
             var routes = mockStatic(TradeRouteService.class);
             var intro = mockStatic(VillageIntroRequestService.class);
             var category = mockStatic(QuestMasterProgressionService.class)) {
            states.when(() -> QuestState.get(server)).thenReturn(state);
            routes.when(() -> TradeRouteService.routeCount(world, owner)).thenReturn(1);
            routes.when(() -> TradeRouteService.completedGuildContracts(world, owner)).thenReturn(2);
            category.when(() -> QuestMasterProgressionService.isStoryCategoryUnlocked(world, owner)).thenReturn(true);
            var view = StoryQuestService.acceptanceRequirements(world, player, SHRINES_BETWEEN_ROADS);
            assertEquals(StoryQuestService.AcceptanceBlock.SLOT, view.block());
            assertEquals(List.of(true, false, false, false),
                    view.unlocks().stream().map(ProgressionRequirement::satisfied).toList());
            assertTrue(view.details().stream().anyMatch(line -> line.getString().contains(".require.slot")));

            routes.when(() -> TradeRouteService.routeCount(world, owner)).thenReturn(2);
            routes.when(() -> TradeRouteService.completedGuildContracts(world, owner)).thenReturn(3);
            data.setStoryCompleted(StoryArcType.THE_EMPTY_CARAVAN.id(), true);
            view = StoryQuestService.acceptanceRequirements(world, player, SHRINES_BETWEEN_ROADS);
            assertTrue(view.unlocks().stream().allMatch(ProgressionRequirement::satisfied));
            assertEquals(StoryQuestService.AcceptanceBlock.SLOT, view.block());
        }
    }

    @Test void trustOnlyAcceptsEitherCompleteBranch() {
        assertFalse(VillageBondProgression.trustRequirements(0, 4).satisfied());
        assertFalse(VillageBondProgression.trustRequirements(1, 3).satisfied());
        assertTrue(VillageBondProgression.trustRequirements(1, 4).requestAndTrades());
        assertTrue(VillageBondProgression.trustRequirements(2, 0).twoRequests());
    }
}
