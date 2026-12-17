package de.quest.ferry;

import static org.junit.jupiter.api.Assertions.*;

import de.quest.data.PlayerQuestData;
import de.quest.ferry.PhaseBAdventureDesign.Journey;
import de.quest.reward.StoryReward;
import java.util.List;
import org.junit.jupiter.api.Test;

final class PhaseBProgressTest {
    @Test void sharedDestinationsDoNotShareEvidenceOrTreasureAndTheCrownNeedsEverySolution() {
        var one=new PlayerQuestData();
        var reader=new PhaseBProgress(one,Journey.KINGDOM);
        var companion=new PhaseBProgress(new PlayerQuestData(),Journey.KINGDOM);
        assertTrue(reader.start(42)); assertTrue(companion.start(42));
        for(var stop:Journey.KINGDOM.stops) {
            assertEquals(stop,reader.stop());
            var puzzle=PhaseBAdventureDesign.puzzle(stop);
            assertFalse(reader.answer(puzzle.solution()));
            for(int i=0;i<puzzle.anchors().size();i++) assertTrue(reader.observe(i));
            assertFalse(reader.answer(List.of(99)));
            assertFalse(reader.treasure());
            assertFalse(reader.answer(puzzle.solution().reversed()));
            assertTrue(new PhaseBProgress(one,Journey.KINGDOM).needsRecheck());
            assertFalse(reader.answer(puzzle.solution()));
            assertFalse(reader.observe(1));
            assertTrue(reader.observe(0));
            assertTrue(reader.answer(puzzle.solution()));
            assertEquals("", PhaseBAdventure.reward(one, StoryReward.LAST_KINGS_CREST));
        }
        assertFalse(companion.treasure());
        assertEquals(0,companion.notes());
        assertTrue(reader.treasure());
        assertFalse(PhaseBAdventure.royalReportFiled(one));
        assertEquals("last_oath", PhaseBAdventure.reward(one, StoryReward.LAST_KINGS_CREST));
        assertEquals("last_oath", PhaseBAdventure.reward(one.personalRestart(), StoryReward.ROYAL_RECORD));
        assertFalse(reader.treasure());
        assertTrue(reader.decide("renewal"));
        assertTrue(PhaseBAdventure.royalReportFiled(one));
        assertFalse(reader.decide("vigilance"));
        var reset=new PhaseBProgress(one.personalRestart(),Journey.KINGDOM);
        assertEquals("renewal",reset.ruling());
        assertTrue(reset.completed());
    }

    @Test void abandonResetsOnlyTheCurrentLegAndPreservesEarlierDestinations() {
        var data = new PlayerQuestData();
        var adventure = new PhaseBProgress(data, Journey.KINGDOM);
        assertTrue(adventure.start(42));
        var forge = PhaseBAdventureDesign.puzzle(adventure.stop());
        for (int i = 0; i < forge.anchors().size(); i++) assertTrue(adventure.observe(i));
        assertTrue(adventure.answer(forge.solution()));
        assertTrue(adventure.observe(0));
        assertTrue(adventure.abandon());
        var reloaded = new PhaseBProgress(data, Journey.KINGDOM);
        assertNull(reloaded.route());
        assertFalse(reloaded.abandon());
        assertTrue(reloaded.start(19));
        assertEquals(42L, reloaded.route());
        assertEquals(1, reloaded.step());
        assertEquals(0, reloaded.notes());
        assertFalse(reloaded.solved());
    }

    @Test void shortStoriesHaveIndependentProofAndTheCargoNeedsItsPhysicalCache() {
        var data=new PlayerQuestData();
        var cargo=new PhaseBProgress(data,Journey.CARGO);
        var watch=new PhaseBProgress(data,Journey.WATCH);
        assertTrue(cargo.start(21)); assertTrue(watch.start(21));
        assertTrue(cargo.observe(1)); assertTrue(cargo.observe(0));
        assertTrue(cargo.answer(List.of(1)));
        assertFalse(cargo.completed());
        assertEquals("", PhaseBAdventure.reward(data, StoryReward.CARGO_PAY));
        assertTrue(cargo.treasure());
        assertTrue(cargo.completed());
        assertEquals("lost_cargo", PhaseBAdventure.reward(data.personalRestart(), StoryReward.CARGO_PAY));
        assertEquals("", PhaseBAdventure.reward(data, StoryReward.LAST_WATCH_LANTERN));
        assertFalse(watch.completed());
        assertEquals(0,watch.notes());
    }
}
