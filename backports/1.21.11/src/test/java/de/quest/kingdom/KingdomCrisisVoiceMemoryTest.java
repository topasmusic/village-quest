package de.quest.kingdom;

import de.quest.data.PlayerQuestData;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class KingdomCrisisVoiceMemoryTest {
    @Test void onlyDeliveredRolesOfTheCurrentCaseAreRememberedPersonally() {
        var first=new PlayerQuestData(); var second=new PlayerQuestData(); var id=UUID.randomUUID();
        assertEquals(0,KingdomCrisisVoiceMemory.heard(first,id));
        KingdomCrisisVoiceMemory.delivered(first,id,1); KingdomCrisisVoiceMemory.delivered(first,id,32);
        assertEquals(33,KingdomCrisisVoiceMemory.heard(first,id));
        assertEquals(0,KingdomCrisisVoiceMemory.heard(second,id));
        KingdomCrisisVoiceMemory.delivered(first,UUID.randomUUID(),2);
        assertEquals(0,KingdomCrisisVoiceMemory.heard(first,id));
        assertEquals(1,first.getTradeRouteStringState().size());
    }
}
