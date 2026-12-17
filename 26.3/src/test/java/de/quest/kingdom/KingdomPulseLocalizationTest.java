package de.quest.kingdom;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

final class KingdomPulseLocalizationTest {
    @ParameterizedTest
    @ValueSource(strings = {"de_de", "en_us", "es_es", "fr_fr"})
    void everyProjectSpeakerHasALocalizedSentenceWithTheProjectName(String locale) throws Exception {
        var path = "/assets/village-quest/lang/" + locale + ".json";
        try (var stream = getClass().getResourceAsStream(path)) {
            assertNotNull(stream, path);
            var catalog = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            for (var role : KingdomPersonRegistry.Role.values()) {
                var key = KingdomProjectReactions.completionKey(role);
                assertTrue(catalog.has(key), key);
                var sentence = catalog.get(key).getAsString();
                assertEquals(1, sentence.split("%s", -1).length - 1, key);
                assertNotEquals(key, sentence);
            }
        }
    }
}
