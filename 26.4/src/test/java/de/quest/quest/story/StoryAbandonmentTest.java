package de.quest.quest.story;

import static de.quest.quest.story.StoryQuestKeys.*;
import static org.junit.jupiter.api.Assertions.*;

import de.quest.content.story.EmptyCaravanStoryService;
import de.quest.data.PersonalResetReceipts;
import de.quest.data.PlayerQuestData;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

final class StoryAbandonmentTest {
    @ParameterizedTest
    @CsvSource({
            "FAILING_HARVEST, 2, failing_harvest_bread_baseline, failing_harvest_wheat",
            "SILENT_FORGE, 2, silent_forge_shears_crafted, silent_forge_iron_ore",
            "MARKET_ROAD_TROUBLES, 3, market_road_bell, market_road_trades",
            "RESTLESS_PENS, 2, restless_pens_ride_baseline, restless_pens_breeds",
            "NIGHT_BELLS, 2, night_bells_creepers, night_bells_zombies",
            "SHADOWS_ON_THE_TRADE_ROAD, 3, shadows_holding_wins, shadows_first_signal_wins",
            "THE_EMPTY_CARAVAN, 1, empty_caravan_clues, empty_caravan_site_found",
            "SHRINES_BETWEEN_ROADS, 2, shrines_craftspeople, shrines_villages_inspected"
    })
    void resetsOnlyCountersOfTheNamedChapter(StoryArcType arc, int chapter, String attempt, String previousChapter) {
        var data = new PlayerQuestData();
        data.setStoryChapterProgress(arc.id(), chapter);
        data.setStoryInt(attempt, 3);
        data.setStoryInt(previousChapter, 5);
        data.setStoryInt("guild_town.active_story", 4);
        PersonalResetReceipts.storyPaidThrough(data, arc, chapter);

        StoryChapterEvidence.clearAttempt(data, arc, chapter);

        assertEquals(0, data.getStoryInt(attempt));
        assertEquals(5, data.getStoryInt(previousChapter));
        assertEquals(4, data.getStoryInt("guild_town.active_story"));
        assertEquals(chapter, data.getStoryChapterProgress(arc.id()));
        assertTrue(PersonalResetReceipts.storyPaid(data, arc, chapter - 1));
    }

    @Test void chapterFlagsAndTheirDeduplicationKeysHaveTheSameScope() {
        var data = new PlayerQuestData();
        data.setStoryFlag("market_road_profession_minecraft:cartographer", true);
        data.setStoryFlag(MARKET_ROAD_GATHERED_PREFIX + "known_villager", true);
        data.setStoryInt(SHADOWS_REMOTE_VILLAGE_TALKS_PREFIX + "other_village", 2);
        data.setStoryFlag(SHADOWS_REMOTE_VILLAGER_PREFIX + "other_village_guide", true);
        data.setStoryInt(SHADOWS_LETTER_RECEIVED, 1);

        StoryChapterEvidence.clearAttempt(data, StoryArcType.MARKET_ROAD_TROUBLES, 2);
        StoryChapterEvidence.clearAttempt(data, StoryArcType.SHADOWS_ON_THE_TRADE_ROAD, 0);

        assertFalse(data.hasStoryFlag("market_road_profession_minecraft:cartographer"));
        assertTrue(data.hasStoryFlag(MARKET_ROAD_GATHERED_PREFIX + "known_villager"));
        assertEquals(0, data.getStoryInt(SHADOWS_REMOTE_VILLAGE_TALKS_PREFIX + "other_village"));
        assertFalse(data.hasStoryFlag(SHADOWS_REMOTE_VILLAGER_PREFIX + "other_village_guide"));
        assertEquals(1, data.getStoryInt(SHADOWS_LETTER_RECEIVED));
    }

    @Test void paidEscortKeepsItsSuppliesAndChoiceAcrossARetryAndTheNextChapter() {
        var data = new PlayerQuestData();
        data.setStoryFlag(EMPTY_CARAVAN_CHOICE_AMNESTY, true);
        data.setStoryFlag(EMPTY_CARAVAN_PEACEFUL_SUPPLIES, true);
        data.setStoryInt(EMPTY_CARAVAN_PEACEFUL_CHECKPOINTS, 2);
        data.setStoryInt(EMPTY_CARAVAN_TARGET_X, 51);

        StoryChapterEvidence.clearAttempt(data, StoryArcType.THE_EMPTY_CARAVAN, 4);

        assertTrue(data.hasStoryFlag(EMPTY_CARAVAN_PEACEFUL_SUPPLIES));
        assertTrue(data.hasStoryFlag(EMPTY_CARAVAN_CHOICE_AMNESTY));
        assertEquals(EmptyCaravanStoryService.BAIT_SCHEDULED, data.getStoryInt(EMPTY_CARAVAN_BAIT_STATE));
        assertEquals(0, data.getStoryInt(EMPTY_CARAVAN_PEACEFUL_CHECKPOINTS));
        assertEquals(0, data.getStoryInt(EMPTY_CARAVAN_TARGET_X));

        data.setStoryInt(EMPTY_CARAVAN_BAIT_STATE, EmptyCaravanStoryService.BAIT_WON);
        StoryChapterEvidence.clearAttempt(data, StoryArcType.THE_EMPTY_CARAVAN, 5);
        assertEquals(EmptyCaravanStoryService.BAIT_WON, data.getStoryInt(EMPTY_CARAVAN_BAIT_STATE));
        assertTrue(data.hasStoryFlag(EMPTY_CARAVAN_CHOICE_AMNESTY));
    }
}
