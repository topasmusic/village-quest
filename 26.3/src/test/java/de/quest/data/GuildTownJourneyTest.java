package de.quest.data;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import de.quest.guildtown.GuildTownProgress;
import de.quest.guildtown.GuildTownService;
import de.quest.guildtown.GuildTownStory;
import de.quest.guildtown.GuildTownCommission;
import de.quest.network.JourneyPayload;
import de.quest.quest.JournalActiveQuest;
import de.quest.shrine.VillageBondType;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class GuildTownJourneyTest {
    private static final GuildTownStory STORY = GuildTownStory.SHARED_TABLE;
    private static final String ID = "story:local:" + STORY.key();

    @BeforeAll static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test void onePersonalMilestoneSurvivesClaimAndReloadWithoutTheActiveSnapshot() {
        var state = QuestState.fromNbt(new CompoundTag());
        var owner = UUID.randomUUID();
        var data = state.getPlayerData(owner);
        var world = mock(ServerLevel.class);
        when(world.getServer()).thenReturn(mock(net.minecraft.server.MinecraftServer.class));
        var player = mock(ServerPlayer.class);
        assertEquals(JourneyPayload.Status.LOCKED, row(world, player, data, Map.of()).status());
        assertTrue(GuildTownProgress.beginStory(data, STORY, 17, GuildTownProgress.PREVENTIVE));

        var journal = GuildTownService.journalEntries(data).stream()
                .collect(Collectors.toMap(quest -> quest.entry().id(), Function.identity()));
        assertEquals(JourneyPayload.Status.ACTIVE, row(world, player, data, journal).status());
        assertEquals("story:local:17:" + STORY.key(), row(world, player, data, journal).questId());
        assertTrue(GuildTownProgress.markStoryReady(data, STORY));
        assertEquals(JourneyPayload.Status.READY, row(world, player, data, journal).status());
        assertTrue(GuildTownProgress.completeStory(data, STORY));
        assertEquals(JourneyPayload.ARCHIVE + ID, row(world, player, data, journal).questId());

        var restored = QuestState.fromNbt(QuestState.toNbt(state));
        assertEquals(JourneyPayload.Status.COMPLETED, row(world, player, restored.getPlayerData(owner), Map.of()).status());
        assertTrue(GuildTownProgress.storyCompletedAt(restored.getPlayerData(owner), GuildTownStory.forVillage(VillageBondType.GRANARY), 17));
        assertEquals(JourneyPayload.Status.LOCKED, row(world, player, restored.getPlayerData(UUID.randomUUID()), Map.of()).status());
    }

    private static JourneyPayload.Node row(ServerLevel world, ServerPlayer player, de.quest.data.PlayerQuestData data,
                                           Map<String, JournalActiveQuest> journal) {
        var rows = GuildTownService.journey(world, player, data, journal);
        assertEquals(GuildTownStory.values().length + GuildTownCommission.values().length, rows.size());
        return rows.stream().filter(row -> row.id().equals(ID)).findFirst().orElseThrow();
    }
}
