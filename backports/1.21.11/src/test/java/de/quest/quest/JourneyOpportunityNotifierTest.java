package de.quest.quest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import de.quest.data.PlayerQuestData;
import java.util.List;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.Test;

class JourneyOpportunityNotifierTest {
    private static JourneyOpportunityNotifier.Offer offer(String id, boolean unlocked, boolean available) {
        return new JourneyOpportunityNotifier.Offer(id, Component.literal(id), Component.empty(), unlocked, available);
    }

    @Test void baselineSuppressesOldUnlocksAndAFreeSlotDoesNotRepeatTheMessage() {
        var player = new PlayerQuestData();
        var old = offer("old", true, false);
        assertTrue(JourneyOpportunityNotifier.remember(player, List.of(old), true).notices().isEmpty());
        var historical = offer("old", true, true);
        assertFalse(JourneyOpportunityNotifier.remember(player, List.of(historical), true).changed());
        var locked = offer("next", true, false);
        assertFalse(JourneyOpportunityNotifier.remember(player, List.of(locked), true).changed());
        var unlocked = offer("next", true, true);
        assertEquals(List.of(unlocked), JourneyOpportunityNotifier.remember(player, List.of(unlocked), true).notices());
        assertTrue(JourneyOpportunityNotifier.remember(player, List.of(unlocked), true).notices().isEmpty());
    }

    @Test void mutedUnlocksAreRememberedPerPlayer() {
        var first = new PlayerQuestData();
        var second = new PlayerQuestData();
        JourneyOpportunityNotifier.remember(first, List.of(), true);
        JourneyOpportunityNotifier.remember(second, List.of(), true);
        var expedition = offer("expedition.watch", true, true);
        var hall = offer("hall.relics", true, true);
        var unlocked = List.of(expedition, hall);
        var muted = JourneyOpportunityNotifier.remember(first, unlocked, false);
        assertTrue(muted.changed());
        assertTrue(muted.notices().isEmpty());
        assertTrue(JourneyOpportunityNotifier.remember(first, unlocked, true).notices().isEmpty());
        assertEquals(unlocked, JourneyOpportunityNotifier.remember(second, unlocked, true).notices());
    }
}
