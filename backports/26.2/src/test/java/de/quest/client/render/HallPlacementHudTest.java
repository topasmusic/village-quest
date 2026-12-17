package de.quest.client.render;

import static org.junit.jupiter.api.Assertions.*;

import de.quest.client.render.HallRenderer.HintRect;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

final class HallPlacementHudTest {
    @Test void bothHintsAvoidChatAndAMovedTracker() {
        for (var tracker : List.of(new HintRect(8,8,209,60),new HintRect(448,8,226,60),
                new HintRect(444,187,231,120))) {
            var reserved = new ArrayList<>(List.of(new HintRect(0,208,334,156),tracker));
            var status = HallRenderer.findHint(683,364,246,38,false,reserved);
            assertNotNull(status);
            assertTrue(reserved.stream().noneMatch(status::intersects));
            reserved.add(status);
            var keys = HallRenderer.findHint(683,364,245,28,true,reserved);
            assertNotNull(keys);
            assertTrue(reserved.stream().noneMatch(keys::intersects));
            assertTrue(keys.y()+keys.height()<364-20);
        }
    }
}
