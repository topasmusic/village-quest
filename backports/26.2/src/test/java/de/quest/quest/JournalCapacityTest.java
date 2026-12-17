package de.quest.quest;

import java.util.*;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class JournalCapacityTest {
    private static JournalActiveQuest entry(int id) {
        return new JournalActiveQuest(new TrackerEntry("special:test_"+id,"special",Component.literal("Task"),Component.literal("Objective")),List.of(),-1);
    }
    @Test void fullSnapshotsKeepEveryQuestAndSplitOnlyTheNetworkMessages() {
        var entries=new ArrayList<JournalActiveQuest>();
        for(int i=0;i<TrackerEntry.MAX_ENTRIES*2+13;i++) entries.add(entry(i));
        assertEquals(entries,JournalActiveQuest.checkedSnapshot(entries));
        assertThrows(IllegalArgumentException.class,()->JournalActiveQuest.checked(entries));
        var pages=de.quest.network.ActiveQuestOverflowPayload.overflow(false,entries);
        assertEquals(List.of(TrackerEntry.MAX_ENTRIES,TrackerEntry.MAX_ENTRIES*2),
                pages.stream().map(de.quest.network.ActiveQuestOverflowPayload::offset).toList());
        var combined=new ArrayList<>(entries.subList(0,TrackerEntry.MAX_ENTRIES));
        for (var page:pages) combined.addAll(page.quests());
        assertEquals(entries,combined);
    }
}
