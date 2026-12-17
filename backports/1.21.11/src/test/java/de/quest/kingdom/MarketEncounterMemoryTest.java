package de.quest.kingdom;

import de.quest.data.PlayerQuestData;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

final class MarketEncounterMemoryTest {
    @Test void legacyArrivalAndStorekeeperReactionHaveIndependentPersonalProof() {
        var listener = new PlayerQuestData();
        var visitor = UUID.randomUUID();
        var visit = UUID.randomUUID();
        var host = UUID.randomUUID();
        listener.setTradeRouteString(MarketEncounterMemory.KEY, visitor + "/" + visit + "/" + host + "/100");

        assertFalse(MarketEncounterMemory.ready(listener, visitor, visit, 200));
        assertTrue(MarketEncounterMemory.ready(listener, visitor, visit, 200, KingdomPersonRegistry.Role.STOREKEEPER));
        MarketEncounterMemory.delivered(listener, visitor, visit, host, 200, KingdomPersonRegistry.Role.STOREKEEPER);
        assertFalse(MarketEncounterMemory.ready(listener, visitor, visit, 201, KingdomPersonRegistry.Role.STOREKEEPER));
        assertEquals(100, MarketEncounterMemory.read(listener).getFirst().tick());
        assertTrue(MarketEncounterMemory.ready(new PlayerQuestData(), visitor, visit, 201, KingdomPersonRegistry.Role.STOREKEEPER));
    }

    @Test void listenersVisitsAndReplacementBodiesDoNotShareOrLoseTheMarker() {
        var first=new PlayerQuestData(); var second=new PlayerQuestData();
        var person=UUID.randomUUID(); var visit=UUID.randomUUID(); var host=UUID.randomUUID();
        assertTrue(MarketEncounterMemory.ready(first,person,visit,100));
        assertTrue(MarketEncounterMemory.read(first).isEmpty());
        MarketEncounterMemory.delivered(first,person,visit,host,100);
        var loaded=new PlayerQuestData(); loaded.setTradeRouteString(MarketEncounterMemory.KEY,first.getTradeRouteString(MarketEncounterMemory.KEY));
        assertFalse(MarketEncounterMemory.ready(loaded,person,visit,99999));
        assertTrue(MarketEncounterMemory.ready(second,person,visit,101));
        assertFalse(MarketEncounterMemory.ready(loaded,person,UUID.randomUUID(),24099));
        assertTrue(MarketEncounterMemory.ready(loaded,person,UUID.randomUUID(),24100));
        assertEquals(host,MarketEncounterMemory.read(loaded).getFirst().host());
    }
    @Test void boundedMemoryRejectsMalformedEvidenceAndReplacesOnlyThatPersonsOccasion() {
        var data=new PlayerQuestData();
        data.setTradeRouteString(MarketEncounterMemory.KEY,"broken/old/data");
        assertTrue(MarketEncounterMemory.read(data).isEmpty());
        UUID last=null;
        for(int i=0;i<100;i++) { last=UUID.randomUUID(); MarketEncounterMemory.delivered(data,last,UUID.randomUUID(),UUID.randomUUID(),i); }
        assertEquals(16,MarketEncounterMemory.read(data).size());
        var visit=UUID.randomUUID(); MarketEncounterMemory.delivered(data,last,visit,UUID.randomUUID(),1000);
        assertEquals(16,MarketEncounterMemory.read(data).size());
        assertEquals(visit,MarketEncounterMemory.read(data).getFirst().visit());
        assertTrue(data.getTradeRouteString(MarketEncounterMemory.KEY).length()<4096);
    }
}
