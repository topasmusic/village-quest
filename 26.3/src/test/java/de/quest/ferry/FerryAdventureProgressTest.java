package de.quest.ferry;

import static org.junit.jupiter.api.Assertions.*;

import de.quest.data.PlayerQuestData;
import de.quest.ferry.FerryAdventureProgress.Finding;
import java.util.List;
import org.junit.jupiter.api.Test;

final class FerryAdventureProgressTest {
    @Test void aSavedShardObservationCanBeReplayedAndAWizardResetKeepsTheExpedition() {
        var data = new PlayerQuestData();
        var initial = new FerryAdventureProgress(data);
        assertFalse(initial.awaitsLessonAnswer());
        assertTrue(initial.study(0, 1));
        assertTrue(initial.study(1, 2));

        // The quest reloads with player data, even when the old wizard and trial are gone.
        var resumed = new FerryAdventureProgress(data);
        assertTrue(resumed.awaitsLessonAnswer());
        assertFalse(resumed.study(1, 2));
        assertTrue(resumed.awaitsLessonAnswer());
        assertTrue(resumed.study(2, 3));
        assertFalse(resumed.awaitsLessonAnswer());
        assertTrue(resumed.attach(74));
        assertTrue(resumed.observe(Finding.FLOOD_MARK));

        resumed.resetLesson();
        assertEquals(0, resumed.lesson());
        assertFalse(resumed.awaitsLessonAnswer());
        assertEquals(74L, resumed.route());
        assertTrue(resumed.has(Finding.FLOOD_MARK));
        assertEquals(0, FerryRuneAdventure.verifiedStep(data));
    }

    @Test void sharingAWorldDestinationDoesNotShareFindingsOrTheTreasure() {
        var data = new PlayerQuestData();
        var first = readyLearner(data, 74);
        var second = readyLearner(new PlayerQuestData(), 74);
        assertFalse(first.claim());
        assertFalse(first.observe(Finding.THIRD_TURN));
        assertFalse(first.observe(Finding.FERRY_ROUTE));
        assertTrue(first.observe(Finding.FLOOD_MARK));
        assertTrue(first.observe(Finding.EVACUATION));
        assertFalse(first.answerRoute(1));
        assertFalse(new FerryAdventureProgress(data).answerRoute(3));
        assertTrue(first.observe(Finding.FLOOD_MARK));
        assertTrue(first.answerRoute(3));
        for (var finding : List.of(Finding.WAVE, Finding.KEY, Finding.EYE))
            assertTrue(first.observe(finding));
        assertTrue(first.answerLanguage(1));
        for (var finding : List.of(Finding.FIRST_TURN, Finding.SECOND_TURN, Finding.THIRD_TURN,
                Finding.MAP_WATER, Finding.MAP_GATE, Finding.MAP_STAIRS))
            assertTrue(first.observe(finding));
        assertFalse(first.assembleMap(List.of(1, 0, 2), List.of(0, 0, 0)));
        assertFalse(first.assembleMap(List.of(1, 0, 2), List.of(1, 0, 3)));
        assertTrue(first.observe(Finding.MAP_WATER));
        assertTrue(first.assembleMap(List.of(1, 0, 2), List.of(1, 0, 3)));
        assertTrue(first.claim());
        assertTrue(FerryRuneAdventure.earnedTreasure(data));
        assertFalse(FerryRuneAdventure.earnedCountermap(data));
        assertFalse(first.claim());
        assertTrue(first.recordPayout());
        assertFalse(first.recordPayout());
        assertTrue(de.quest.data.PersonalResetReceipts.has(data.personalRestart(), "ferry.adventure.treasure"));
        assertTrue(FerryRuneAdventure.earnedTreasure(data.personalRestart()));
        assertFalse(FerryRuneAdventure.earnedCountermap(data.personalRestart()));
        assertFalse(second.has(Finding.FLOOD_MARK));
        assertFalse(second.claim());
        assertFalse(first.attach(75));
    }

    @Test void abandoningTheLanguageStepKeepsTheCrossingAndDiscardsIncompleteClues() {
        var data = new PlayerQuestData();
        var expedition = readyLearner(data, 74);
        assertTrue(expedition.observe(Finding.FLOOD_MARK));
        assertTrue(expedition.observe(Finding.EVACUATION));
        assertTrue(expedition.answerRoute(3));
        assertTrue(expedition.observe(Finding.WAVE));
        assertTrue(expedition.abandonExpedition());
        var reopened = new FerryAdventureProgress(data);
        assertNull(reopened.route());
        assertTrue(reopened.expeditionAbandoned());
        assertFalse(reopened.abandonExpedition());
        assertTrue(reopened.completedLesson());
        assertTrue(reopened.attach(25));
        assertEquals(74L,reopened.route());
        assertTrue(reopened.has(Finding.FERRY_ROUTE));
        assertFalse(reopened.has(Finding.WAVE));
        assertFalse(reopened.expeditionAbandoned());
    }

    @Test void theCurrentRuneAndHintSkipFoundRunesIncludingOutOfOrderSavedFinds() {
        var data = new PlayerQuestData();
        var progress = readyLearner(data, 74);
        int crossing = FerryRuneAdventure.verifiedStep(data);
        assertEquals(Finding.FLOOD_MARK, FerryRuneAdventure.activeRune(crossing, progress::has).finding());
        assertTrue(progress.observe(Finding.FLOOD_MARK));
        assertFalse(progress.observe(Finding.FLOOD_MARK));
        assertEquals("next.evacuation", FerryRuneAdventure.objectiveKey(crossing, progress.findings()));
        assertTrue(progress.observe(Finding.EVACUATION));
        assertNull(FerryRuneAdventure.activeRune(crossing, progress::has));
        assertTrue(progress.answerRoute(3));

        // Existing saves may already contain one of the later finds from this room.
        assertTrue(progress.observe(Finding.KEY));
        int language = FerryRuneAdventure.verifiedStep(data);
        assertEquals("next.wave", FerryRuneAdventure.objectiveKey(language, progress.findings()));
        assertTrue(progress.observe(Finding.WAVE));
        assertEquals(Finding.EYE, FerryRuneAdventure.activeRune(language, progress::has).finding());
        assertTrue(progress.observe(Finding.EYE));
        assertNull(FerryRuneAdventure.activeRune(language, progress::has));
        assertTrue(progress.answerLanguage(1));

        int path = FerryRuneAdventure.verifiedStep(data);
        for (var step : List.of(Finding.FIRST_TURN, Finding.SECOND_TURN, Finding.THIRD_TURN)) {
            assertEquals(step, FerryRuneAdventure.activeRune(path, progress::has).finding());
            assertTrue(progress.observe(step));
        }
        int map = FerryRuneAdventure.verifiedStep(data);
        for (var scrap : List.of(Finding.MAP_WATER, Finding.MAP_GATE, Finding.MAP_STAIRS)) {
            assertEquals(scrap, FerryRuneAdventure.activeRune(map, progress::has).finding());
            assertTrue(progress.observe(scrap));
        }
        assertNull(FerryRuneAdventure.activeRune(map, progress::has));
        assertTrue(progress.assembleMap(List.of(1, 0, 2), List.of(1, 0, 3)));
        assertEquals(FerryRuneAdventure.PAGE_TREASURE, FerryRuneAdventure.verifiedStep(data));
        assertNull(FerryRuneAdventure.activeRune(FerryRuneAdventure.PAGE_TREASURE, progress::has).finding());
        assertTrue(progress.claim());
        assertTrue(FerryRuneAdventure.canReport(data, false));
        assertFalse(FerryRuneAdventure.canReport(data, true));
        assertEquals(Finding.COUNTERMAP, FerryRuneAdventure.activeRune(FerryRuneAdventure.verifiedStep(data), progress::has).finding());
        assertTrue(progress.observe(Finding.COUNTERMAP));
        assertTrue(FerryRuneAdventure.earnedCountermap(data));
        assertTrue(FerryRuneAdventure.canReport(data, true));
        assertNull(FerryRuneAdventure.activeRune(FerryRuneAdventure.PAGE_COUNCIL, progress::has));
    }

    private static FerryAdventureProgress readyLearner(PlayerQuestData data, long route) {
        var progress = new FerryAdventureProgress(data);
        assertFalse(progress.attach(route));
        for (int step = 0; step < 3; step++) assertTrue(progress.study(step, step + 1));
        assertTrue(progress.attach(route));
        return progress;
    }
}
