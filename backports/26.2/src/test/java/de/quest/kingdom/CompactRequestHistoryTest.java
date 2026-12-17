package de.quest.kingdom;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;
import org.junit.jupiter.api.Test;

final class CompactRequestHistoryTest {
    @Test
    void unlimitedNewRequestsUseBoundedResponsesAndCannotReplayEvictedMutations() {
        var history = new CompactRequestHistory<Integer>();
        for (int i = 1; i <= 350; i++) {
            var request = new UUID(7, i);
            assertTrue(history.accepts(request));
            history.remember(request, i);
            assertFalse(history.accepts(request));
        }
        assertNull(history.cached(new UUID(7, 1)));
        assertFalse(history.accepts(new UUID(7, 1)));
        assertFalse(history.accepts(new UUID(8, 350)));
        assertEquals(350, history.cached(new UUID(7, 350)));
        assertTrue(new CompactRequestHistory<Integer>().accepts(new UUID(9, 1)));
    }
}
