package de.quest.client.config;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class JournalPreferencesPersistenceTest {
    @TempDir Path directory;
    @Test void savingPersonalOptionsPreservesCustomScaleCacheAndUnknownKeys() throws Exception {
        Path path = directory.resolve("client.properties");
        Files.writeString(path, "quest_tracker_style_version=1\nquest_tracker_scale=1.4\nmap_cache_max_size_mb=512\nfuture_option=keep\nspeech_bubbles_enabled=true\n");
        var choices = new VillageQuestClientConfig.Presentation(false, true, false, false, false, false);
        var saved = VillageQuestClientConfig.savePresentation(path, choices);
        assertEquals(choices, saved.presentation());
        var reloaded = VillageQuestClientConfig.load(path);
        assertEquals(choices, reloaded.presentation());
        assertEquals(1.4f, reloaded.questTrackerScale());
        assertEquals(512, reloaded.mapCacheMaxSizeMb());
        assertTrue(Files.readString(path).contains("future_option=keep"));
    }

    @Test void profileTogglesMigrateTheLegacySettingsAndPersistIndependently() throws Exception {
        var path = directory.resolve("chat.properties");
        Files.writeString(path,"quest_tracker_style_version=1\nquest_available_chat_notifications=false\ncaravan_event_notifications=false\n");
        var first = java.util.UUID.randomUUID();
        var second = java.util.UUID.randomUUID();
        int migration = de.quest.config.ChatNotice.legacy(false,false);
        assertEquals(migration,VillageQuestClientConfig.load(path).chatNoticeMask(first));
        int mask=migration;
        for (var category : de.quest.config.ChatNotice.values()) {
            mask^=category.bit();
            var updated=VillageQuestClientConfig.saveChatNotices(path,first,mask);
            assertEquals(mask,updated.chatNoticeMask(first),category.name());
            assertEquals(migration,updated.chatNoticeMask(second),category.name());
        }
        assertEquals(mask,VillageQuestClientConfig.load(path).chatNoticeMask(first));
    }
}
