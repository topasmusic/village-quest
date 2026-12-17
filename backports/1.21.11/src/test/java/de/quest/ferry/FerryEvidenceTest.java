package de.quest.ferry;

import de.quest.data.PlayerQuestData;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Rotation;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FerryEvidenceTest {
    @Test void allFirstFindOrdersRemainPersonalAndRoadBound() {
        var required = List.of(FerryEvidence.TOLL, FerryEvidence.MOVE, FerryEvidence.CHARTER);
        for (var first : required) for (var second : required) {
            if (second == first) continue;
            var reader = new PlayerQuestData();
            var companion = new PlayerQuestData();
            var last = required.stream().filter(e -> e != first && e != second).findFirst().orElseThrow();
            for (var evidence : List.of(first, second, last)) {
                assertTrue(evidence.record(reader, "a"));
                assertFalse(evidence.record(reader, "a"));
                assertFalse(evidence.known(companion, "a"));
                assertFalse(evidence.known(reader, "b"));
            }
            assertEquals("a", FerryDiscovery.road(reader));
            assertFalse(FerryEvidence.MAP.known(reader, "a"));
            assertNull(reader.getActiveStoryArc());
        }
    }

    @Test void evidenceResolvesOnlyAtTheRotatedAnchorInItsOwnTemplate() {
        var origin = new BlockPos(-53, 70, 81);
        for (var evidence : FerryEvidence.values()) for (var rotation : Rotation.values()) {
            var site = new FerrySites.Site("overworld-v2-0_0", evidence.site, origin, rotation);
            var hit = origin.offset(evidence.anchor.rotate(rotation));
            assertEquals(evidence, FerryEvidence.at(site, hit).orElseThrow());
            assertTrue(FerryEvidence.at(site, hit.above()).isEmpty());
            var unrelated = new FerrySites.Site(site.road(), "other", origin, rotation);
            assertTrue(FerryEvidence.at(unrelated, hit).isEmpty());
        }
    }
}
