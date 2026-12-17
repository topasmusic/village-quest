package de.quest.quest.special;

import static org.junit.jupiter.api.Assertions.*;

import de.quest.data.PersonalResetReceipts;
import de.quest.data.PlayerQuestData;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.junit.jupiter.api.Test;

final class RaphaelQuestTest {
    @Test
    void allThreeFragmentsAreReadyForTurnInInAnyOrder() {
        var progress = new RaphaelQuestService.Progress(new PlayerQuestData());
        var rhythm = RaphaelQuestService.Fragment.RHYTHM;
        var melody = RaphaelQuestService.Fragment.MELODY;
        var echo = RaphaelQuestService.Fragment.ECHO;
        assertFalse(progress.record(echo));
        assertTrue(progress.accept());
        assertTrue(progress.record(echo));
        assertTrue(progress.record(rhythm));
        assertFalse(progress.record(echo));
        assertFalse(progress.ready());
        assertFalse(progress.finish());
        assertTrue(progress.record(melody));
        assertTrue(progress.ready());
        assertTrue(progress.finish());
        assertFalse(progress.finish());
        assertTrue(progress.earned());
        assertFalse(new RaphaelQuestService.Progress(new PlayerQuestData()).earned());
        assertTrue(new RaphaelQuestService.Progress(progress.data().personalRestart()).earned());
        assertTrue(PersonalResetReceipts.has(progress.data(), "raphael.melody"));
    }

    @Test
    void abandonedFragmentsRestartAndLegacyThreeFragmentsAreImmediatelyReady() {
        var data = new PlayerQuestData();
        data.setTradeRouteInt("raphael.state", 1);
        data.setTradeRouteInt("raphael.fragments", 7);
        data.setTradeRouteInt("raphael.sequence", 1);
        var progress = new RaphaelQuestService.Progress(data);
        assertTrue(progress.ready());
        assertTrue(progress.abandon());
        assertFalse(progress.abandon());
        assertTrue(progress.accept());
        assertEquals(0, progress.fragments());
        assertFalse(progress.ready());
    }

    @Test
    void notebookIdentifiesDistinctReplayActions() {
        var actions = java.util.List.of("replay_rhythm", "replay_melody", "replay_echo");
        var options = actions.stream().map(action -> new de.quest.network.FriendsQuestPayloads.Option(
                action, net.minecraft.network.chat.Component.literal(action), true)).toList();
        var label = net.minecraft.network.chat.Component.literal("Notebook");
        var view = new de.quest.network.FriendsQuestPayloads.View(java.util.UUID.randomUUID(), 1, true, true,
                "ravel", 0, true, label, label, label, java.util.List.of(), label, java.util.List.of(),
                java.util.List.of(), options);
        assertEquals(actions, view.options().stream().map(de.quest.network.FriendsQuestPayloads.Option::action).toList());
        assertThrows(IllegalArgumentException.class, () -> new de.quest.network.FriendsQuestPayloads.View(
                view.session(), 1, true, true, "marius", 0, true, label, label, label, java.util.List.of(),
                label, java.util.List.of(), java.util.List.of(), options));
    }

    @Test
    void jukeboxDurationMatchesTheBundledMonoVorbisRecording() throws Exception {
        var sounds = json("/assets/village-quest/sounds.json");
        var sound = sounds.getAsJsonObject("music_disc.raphael_melody").getAsJsonArray("sounds").get(0).getAsJsonObject();
        assertTrue(sound.get("stream").getAsBoolean());
        String[] resource = sound.get("name").getAsString().split(":", 2);
        byte[] bytes;
        try (var stream = getClass().getResourceAsStream("/assets/" + resource[0] + "/sounds/" + resource[1] + ".ogg")) {
            assertNotNull(stream);
            bytes = stream.readAllBytes();
        }
        var ogg = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        int firstPacket = 27 + Byte.toUnsignedInt(bytes[26]);
        assertEquals(1, bytes[firstPacket]);
        assertEquals("vorbis", new String(bytes, firstPacket + 1, 6, java.nio.charset.StandardCharsets.US_ASCII));
        assertEquals(1, bytes[firstPacket + 11]);
        int sampleRate = ogg.getInt(firstPacket + 12);
        assertEquals(44_100, sampleRate);
        long lastSample = 0;
        for (int page = 0; page < bytes.length; ) {
            assertEquals("OggS", new String(bytes, page, 4, java.nio.charset.StandardCharsets.US_ASCII));
            int segments = Byte.toUnsignedInt(bytes[page + 26]);
            long granule = ogg.getLong(page + 6);
            if (granule >= 0) lastSample = granule;
            int next = page + 27 + segments;
            for (int i = 0; i < segments; i++) next += Byte.toUnsignedInt(bytes[page + 27 + i]);
            page = next;
        }
        var song = json("/data/village-quest/jukebox_song/raphael_melody.json");
        assertEquals("village-quest:music_disc.raphael_melody", song.get("sound_event").getAsString());
        var titleKey = song.getAsJsonObject("description").get("translate").getAsString();
        for (String locale : new String[]{"en_us", "de_de", "es_es", "fr_fr"}) {
            var language = json("/assets/village-quest/lang/" + locale + ".json");
            assertEquals("Topas Music - A Wanderer's Tale", language.get(titleKey).getAsString(), locale);
        }
        assertEquals(2_646_000, lastSample, "Tavern Tribute Demo #02 runs for 60 seconds.");
        assertEquals(song.get("length_in_seconds").getAsDouble(), (double) lastSample / sampleRate, 0.02);
    }

    private com.google.gson.JsonObject json(String resource) throws java.io.IOException {
        try (var stream = getClass().getResourceAsStream(resource)) {
            assertNotNull(stream, resource);
            var reader = new java.io.InputStreamReader(stream, java.nio.charset.StandardCharsets.UTF_8);
            return com.google.gson.JsonParser.parseReader(reader).getAsJsonObject();
        }
    }
}
