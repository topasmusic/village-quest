package de.quest.kingdom;

import static org.junit.jupiter.api.Assertions.*;

import de.quest.data.PlayerQuestData;
import de.quest.village.VillageNeed;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

final class StoryRewardEvidenceTest {
    @Test void onlyTheFinalPersonalRegionalStagesQualifyForMigration() {
        var player = new PlayerQuestData();
        var first = UUID.randomUUID();
        var second = UUID.randomUUID();
        var route = UUID.randomUUID();
        var drawing = UUID.randomUUID();
        var need = VillageNeed.GRANARY_PANTRY;

        NoticePostStory.save(player, new NoticePostStory.Case(first, Direction.NORTH, false, false));
        RegionalRoadStory.save(player, new RegionalRoadStory.Case(route, first, second, need, 2, RegionalRoadStory.Stage.REPORT));
        RegionalSupplyStory.save(player, new RegionalSupplyStory.Case(route, first, second, need, 2, RegionalSupplyStory.Outcome.OPEN));
        RegionalMasonsStory.save(player, new RegionalMasonsStory.Case(first, second, 2, RegionalMasonsStory.Stage.STONE));
        InnDrawingProgress.save(player, new InnDrawingProgress.Entry(drawing, second, first, "Willow", new BlockPos(0, 80, 0),
                3, InnDrawingProgress.Stage.INVESTIGATING, false));
        assertEquals("", StoryRewardEvidence.noticeProof(player));
        assertEquals("", StoryRewardEvidence.roadProof(player));
        assertEquals("", StoryRewardEvidence.supplyProof(player));
        assertEquals("", StoryRewardEvidence.masonsProof(player));
        assertEquals("", StoryRewardEvidence.drawingProof(player));

        NoticePostStory.save(player, new NoticePostStory.Case(first, Direction.NORTH, true, false));
        RegionalRoadStory.save(player, new RegionalRoadStory.Case(route, first, second, need, 2, RegionalRoadStory.Stage.DONE_REPORT));
        RegionalSupplyStory.save(player, new RegionalSupplyStory.Case(route, first, second, need, 2, RegionalSupplyStory.Outcome.NOTICE));
        RegionalMasonsStory.save(player, new RegionalMasonsStory.Case(first, second, 2, RegionalMasonsStory.Stage.HEARD));
        InnDrawingProgress.save(player, new InnDrawingProgress.Entry(drawing, second, first, "Willow", new BlockPos(0, 80, 0),
                3, InnDrawingProgress.Stage.COMPLETE, false));
        assertEquals(first.toString(), StoryRewardEvidence.noticeProof(player));
        assertEquals(route.toString(), StoryRewardEvidence.roadProof(player));
        assertEquals(route.toString(), StoryRewardEvidence.supplyProof(player));
        assertEquals(second.toString(), StoryRewardEvidence.masonsProof(player));
        assertEquals(drawing.toString(), StoryRewardEvidence.drawingProof(player));
    }

    @Test void anOldCharterMustMatchThePersonalKeepsakeTheRealmAndTheFoundingEvent() {
        var owner = UUID.randomUUID();
        var realm = UUID.randomUUID();
        var event = UUID.randomUUID();
        var tag = new CompoundTag();
        tag.putString("compactRealm", realm.toString());
        tag.putString("foundingEvent", event.toString());
        tag.putString("villageQuestKeepsake", owner + "/compacts." + realm + ".charter");
        assertTrue(StoryRewardEvidence.matchesOldCharter(tag, owner, realm, event));
        assertFalse(StoryRewardEvidence.matchesOldCharter(tag, UUID.randomUUID(), realm, event));
        assertFalse(StoryRewardEvidence.matchesOldCharter(tag, owner, UUID.randomUUID(), event));
        assertFalse(StoryRewardEvidence.matchesOldCharter(tag, owner, realm, UUID.randomUUID()));
    }
}
