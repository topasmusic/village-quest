package de.quest.kingdom;

import static org.junit.jupiter.api.Assertions.*;

import de.quest.data.PlayerQuestData;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

final class VillageReturnMemoryTest {
    @Test void firstVisitCannotHearAComparisonAndProjectsWinOverRepeatingChanges() {
        var village = UUID.randomUUID();
        var old = new VillageReturnMemory.Visit(village, 1, null, 1, 1);
        var now = new VillageReturnMemory.Visit(village, 4000, UUID.randomUUID(), 2, 3);
        assertNull(VillageReturnMemory.contrast(null, now));
        assertNull(VillageReturnMemory.contrast(new VillageReturnMemory.Visit(village, 2000, null, 1, 1), now));
        assertEquals(Component.translatable("message.village-quest.village_return.project"), VillageReturnMemory.contrast(old, now));
        var improved = new VillageReturnMemory.Visit(village, 4000, null, 1, 3);
        assertEquals(Component.translatable("message.village-quest.village_return.better"), VillageReturnMemory.contrast(old, improved));
    }

    @Test void savesOnlySixteenPersonalObservationsAndReplacesThePreviousVisit() {
        var player = new PlayerQuestData();
        UUID last = null;
        for (int i = 0; i < 20; i++) {
            last = UUID.randomUUID();
            new VillageReturnMemory.Update(new VillageReturnMemory.Visit(last, i, null, 0, 0), null).remember(player);
        }
        assertEquals(16, VillageReturnMemory.read(player).size());
        var fresh = new PlayerQuestData();
        assertTrue(VillageReturnMemory.read(fresh).isEmpty());
        var revisit = new VillageReturnMemory.Visit(last, 4000, null, 1, 3);
        new VillageReturnMemory.Update(revisit, null).remember(player);
        var restored = new PlayerQuestData();
        player.getTradeRouteStringState().forEach(restored::setTradeRouteString);
        assertEquals(16, VillageReturnMemory.read(restored).size());
        assertEquals(revisit, VillageReturnMemory.read(restored).getFirst());
    }
}
