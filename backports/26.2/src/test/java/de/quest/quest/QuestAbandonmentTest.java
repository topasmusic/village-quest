package de.quest.quest;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.network.Payloads.JournalActionPayload;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.Test;

final class QuestAbandonmentTest {
    @Test void tokensBelongToOnePlayerQuestSnapshotAndCanBeUsedOnlyOnce() {
        var world = mock(ServerLevel.class);
        var server = mock(MinecraftServer.class);
        var first = mock(ServerPlayer.class);
        var second = mock(ServerPlayer.class);
        var quests = mock(QuestState.class);
        UUID firstId = UUID.randomUUID(), secondId = UUID.randomUUID();
        when(first.getUUID()).thenReturn(firstId);
        when(second.getUUID()).thenReturn(secondId);
        when(world.getServer()).thenReturn(server);
        when(server.overworld()).thenReturn(world);
        when(quests.getPlayerData(firstId)).thenReturn(new PlayerQuestData());
        when(quests.getPlayerData(secondId)).thenReturn(new PlayerQuestData());
        var title = Component.literal("Daily quest");
        var tracker = new TrackerEntry("daily","daily",title,title);
        var original = new JournalActiveQuest(tracker,List.of(title),JournalActionPayload.ACTION_CANCEL_DAILY);
        var progressed = new JournalActiveQuest(tracker,List.of(Component.literal("2 of 6")),original.cancelAction());
        try (var state = mockStatic(QuestState.class)) {
            state.when(() -> QuestState.get(server)).thenReturn(quests);
            var old = QuestAbandonment.snapshot(world,first,List.of(original)).getFirst().abandonToken();
            assertNotNull(old);
            assertEquals(old,QuestAbandonment.snapshot(world,first,List.of(original)).getFirst().abandonToken());
            assertFalse(QuestAbandonment.consume(world,second,original,old));
            assertFalse(QuestAbandonment.consume(world,first,progressed,old));
            var current = QuestAbandonment.snapshot(world,first,List.of(progressed)).getFirst().abandonToken();
            assertNotEquals(old,current);
            assertTrue(QuestAbandonment.consume(world,first,progressed,current));
            assertFalse(QuestAbandonment.consume(world,first,progressed,current));
            var reopened = QuestAbandonment.snapshot(world,first,List.of(progressed)).getFirst().abandonToken();
            QuestAbandonment.closed(firstId);
            assertFalse(QuestAbandonment.consume(world,first,progressed,reopened));
        } finally {
            QuestAbandonment.closed(firstId);
            QuestAbandonment.closed(secondId);
        }
    }
}
