package de.quest.kingdom;

import static org.junit.jupiter.api.Assertions.*;

import de.quest.data.PlayerQuestData;
import de.quest.village.VillageLifeState.VillageKey;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.Locale;
import java.util.Random;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import org.junit.jupiter.api.Test;

final class LivingWorldStorageTest {
    @Test void villagePeopleRelationshipsAndRecentSpeechStayBoundedAcrossRepeatedReloads() throws Exception {
        for (int count : new int[]{1, 2500}) {
            var random = new Random(217);
            var state = new LivingKingdomsState();
            var owner = new UUID(random.nextLong(), random.nextLong());
            var listener = new PlayerQuestData();
            UUID previous = null;
            UUID lastPerson = null;
            for (int i = 0; i < count; i++) {
                int x = i * 256;
                var village = state.registerGenerated(VillageKey.overworld(x, 0), new BlockPos(x, 64, 0), "Village " + i).orElseThrow().id();
                lastPerson = state.people().ensure(village, KingdomPersonRegistry.Role.LEADER, 0).orElseThrow().id();
                assertTrue(state.marketStory().start(village));
                if (previous != null)
                    assertTrue(state.relations().delivered(previous, village, owner, new UUID(random.nextLong(), random.nextLong()), i));
                previous = village;
                VillagePulse.rememberSupply(listener, village + "/0/stable");
            }
            assertTrue(listener.getTradeRouteString("kingdoms.pulse.supply").split(";").length <= 16);
            var gzip = new ByteArrayOutputStream();
            NbtIo.writeCompressed(LivingKingdomsState.toNbt(state), gzip);
            byte[] bytes = gzip.toByteArray();
            long[] elapsed = new long[5];
            for (int i = -2; i < elapsed.length; i++) {
                long start = System.nanoTime();
                var read = LivingKingdomsState.fromNbt(NbtIo.readCompressed(new ByteArrayInputStream(bytes), NbtAccounter.unlimitedHeap()));
                if (i >= 0) elapsed[i] = System.nanoTime() - start;
                assertFalse(read.readOnly());
                assertTrue(read.people().person(lastPerson).isPresent());
                assertTrue(read.marketStory().open(previous));
            }
            Arrays.sort(elapsed);
            System.out.printf(Locale.ROOT, "LIVING_WORLD_SAVE_MEASURE villages=%d gzip_bytes=%d median_load_ms=%.3f%n",
                    count, bytes.length, elapsed[elapsed.length / 2] / 1_000_000.0);
        }
    }
}
