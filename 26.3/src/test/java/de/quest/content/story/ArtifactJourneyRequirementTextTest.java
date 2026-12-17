package de.quest.content.story;

import de.quest.archive.GuildArchiveService;
import de.quest.archive.GuildArchiveService.ArchiveItem;
import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

class ArtifactJourneyRequirementTextTest {
    @BeforeAll
    static void bootstrapRegistries() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void journalAndQuestmasterCanTellWhichPersonalPrerequisiteIsMissing() {
        var playerId = UUID.randomUUID();
        var data = new PlayerQuestData();
        var world = mock(ServerLevel.class);
        var server = mock(MinecraftServer.class);
        var players = mock(PlayerList.class);
        var player = mock(ServerPlayer.class);
        var state = mock(QuestState.class);
        when(world.getServer()).thenReturn(server);
        when(server.getPlayerList()).thenReturn(players);
        when(players.getPlayer(playerId)).thenReturn(player);
        when(state.getPlayerData(playerId)).thenReturn(data);

        try (var states = mockStatic(QuestState.class);
             var archive = mockStatic(GuildArchiveService.class)) {
            states.when(() -> QuestState.get(server)).thenReturn(state);
            for (var item : ArchiveItem.values()) {
                archive.when(() -> GuildArchiveService.item(item)).thenReturn(net.minecraft.world.item.Items.PAPER);
            }
            var arc = new ArtifactJourneyStoryArc();
            var noArtifacts = arc.lockedEntryBody(world, playerId);
            archive.when(() -> GuildArchiveService.eligible(world, player, ArchiveItem.STARREACH_RING)).thenReturn(true);
            var oneArtifact = arc.lockedEntryBody(world, playerId);

            assertNotEquals(noArtifacts, oneArtifact);
            assertTrue(oneArtifact.getSiblings().size() >= 3);
        }
    }
}
