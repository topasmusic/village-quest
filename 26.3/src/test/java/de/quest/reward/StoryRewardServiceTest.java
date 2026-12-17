package de.quest.reward;

import static org.junit.jupiter.api.Assertions.*;
import de.quest.data.PlayerQuestData;
import java.util.HashSet;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

final class StoryRewardServiceTest {
    @Test void stableRewardIdsAreDistinctAndStoreAFirstVerifiedProofAcrossPersonalReset() {
        var ids = new HashSet<String>();
        for (var reward : StoryReward.values()) assertTrue(ids.add(reward.id()));
        var data = new PlayerQuestData();
        var realm = UUID.randomUUID().toString();
        assertTrue(StoryRewardService.earn(data, StoryReward.COMPACT_CROWN, realm));
        assertFalse(StoryRewardService.earn(data, StoryReward.COMPACT_CROWN, UUID.randomUUID().toString()));
        assertEquals(realm, StoryRewardService.proof(data.personalRestart(), StoryReward.COMPACT_CROWN));
        assertEquals("", StoryRewardService.proof(data, StoryReward.PEACE_BANNER));
    }

    @Test void oneTimeDeliveryAndCooldownAreSeparateAndRetainedByThePlayerDocument() {
        var document = new CompoundTag();
        var before = StoryRewardService.delivered(document, StoryReward.THREE_SHORES_SEAL);
        var after = StoryRewardService.markDelivered(document, StoryReward.THREE_SHORES_SEAL);
        assertFalse(before);
        assertFalse(StoryRewardService.delivered(document, StoryReward.THREE_SHORES_SEAL));
        assertTrue(StoryRewardService.delivered(after.copy(), StoryReward.THREE_SHORES_SEAL));
        assertFalse(StoryRewardService.delivered(after, StoryReward.HISTORICAL_SHORE_MAP));
        var used = StoryRewardService.startCooldown(after, StoryReward.THREE_SHORES_SEAL, 1_000, 12_000);
        assertEquals(12_000, StoryRewardService.remaining(used.copy(), StoryReward.THREE_SHORES_SEAL, 1_000));
        assertEquals(1, StoryRewardService.remaining(used, StoryReward.THREE_SHORES_SEAL, 12_999));
        assertEquals(0, StoryRewardService.remaining(used, StoryReward.THREE_SHORES_SEAL, 13_000));
        assertEquals(0, StoryRewardService.remaining(used, StoryReward.RECEPTION_BELL, 1_000));
    }

    @Test void aFullInventoryKeepsTheWholePackagePendingAndAnExactPaperCanBeExchangedInPlace() {
        assertTrue(StoryRewardService.deliverySlots(2, -1, slot -> slot == 9).isEmpty());
        assertEquals(java.util.List.of(9, 13),
                StoryRewardService.deliverySlots(2, -1, slot -> slot == 9 || slot == 13));
        assertTrue(StoryRewardService.deliverySlots(1, -1, slot -> false).isEmpty());
        assertEquals(java.util.List.of(8), StoryRewardService.deliverySlots(1, 8, slot -> false));
    }

    @Test void coinBonusesUseTheirOwnCompletionProofAndOldProvisionsRemainDelivered() {
        var data=new PlayerQuestData();
        assertTrue(StoryRewardService.earn(data,StoryReward.MASTERPIECE,"existing quest completion"));
        assertFalse(StoryRewardService.entitled(data,StoryReward.MASTER_WORK_PAY));
        StoryRewardService.recordCompletionBonus(data,StoryReward.MASTER_WORK_PAY);
        StoryRewardService.recordCompletionBonus(data,StoryReward.MASTER_WORK_PAY);
        assertTrue(StoryRewardService.entitled(data.personalRestart(),StoryReward.MASTER_WORK_PAY));
        var partial=new CompoundTag();
        partial.putInt("rain_provisions_0",4);
        assertEquals(4,StoryRewardService.provisionsDelivered(partial.copy(),0,6));
        assertEquals(0,StoryRewardService.provisionsDelivered(partial.copy(),1,3));
        assertEquals(6,StoryRewardService.provisionsDelivered(StoryRewardService.markDelivered(
                new CompoundTag(),StoryReward.RAIN_PROVISIONS),0,6));
    }

    @Test void personalRestartPreservesTheCurrentHammerIssueAndItsCooldown() {
        var data=new PlayerQuestData();
        assertEquals(0,data.personalRestart().getTradeRouteInt("archive.gen.master_builder_hammer"));
        data.setTradeRouteInt("archive.gen.master_builder_hammer",3);
        data.setTradeRouteInt("archive.reissues.master_builder_hammer",2);
        data.setTradeRouteInt("archive.next_day.master_builder_hammer",19);
        var reset=data.personalRestart();
        assertEquals(3,reset.getTradeRouteInt("archive.gen.master_builder_hammer"));
        assertEquals(2,reset.getTradeRouteInt("archive.reissues.master_builder_hammer"));
        assertEquals(19,reset.getTradeRouteInt("archive.next_day.master_builder_hammer"));
    }
}
