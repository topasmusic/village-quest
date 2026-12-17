package de.quest.kingdom;

import static org.junit.jupiter.api.Assertions.*;

import de.quest.data.QuestState;
import de.quest.village.LivingVillageNetworkState;
import de.quest.village.VillageNeed;
import de.quest.village.VillageSupplyProof;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.Arrays;
import java.util.Random;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.Test;

/** Offline SavedData measurement with fixed input, no world or entity ticks. */
final class KingdomProjectStorageMeasureTest {
    @Test
    void measuresOneAndTenThousandCompletedSupplyProjects() throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        for (int count : new int[]{1_000, 10_000}) {
            var fixture = fixture(count);
            measure("quest", count, fixture.quest(), data -> {
                var state = QuestState.TYPE.codec().parse(NbtOps.INSTANCE, data).getOrThrow();
                assertFalse(state.kingdomProjects().readOnly());
                assertEquals(count, state.kingdomProjects().completionCount(fixture.realm()));
                assertEquals(48, state.kingdomProjects().history(fixture.realm()).size());
            });
            measure("village_network", count, fixture.network(), data -> {
                var state = LivingVillageNetworkState.TYPE.codec().parse(NbtOps.INSTANCE, data).getOrThrow();
                assertTrue(state.hasSupplyContract(fixture.firstContract()));
                assertTrue(state.hasSupplyContract(fixture.lastContract()));
            });
        }
    }

    private record Fixture(UUID realm, CompoundTag quest, CompoundTag network, UUID firstContract, UUID lastContract) {}

    private static Fixture fixture(int count) {
        var random = new Random(2714);
        var realm = next(random);
        var pair = KingdomProjects.Pair.of(next(random), next(random));
        var route = next(random);
        var carrier = next(random);
        var owner = next(random);
        var completions = new ListTag();
        var support = new ListTag();
        UUID first = null, last = null;
        for (int cycle = 0; cycle < count; cycle++) {
            var proof = new VillageSupplyProof(next(random), next(random), route, carrier, pair.first(), pair.second(),
                    owner, 0, 500, 0, VillageNeed.GRANARY_PANTRY, cycle, cycle, 12, 32, cycle + 1);
            if (first == null) first = proof.contract();
            last = proof.contract();
            var completion = new CompoundTag();
            completion.putString("id", proof.project().toString());
            completion.putString("kind", "SUPPLY");
            completion.putString("first", pair.first().toString());
            completion.putString("second", pair.second().toString());
            completion.put("delivery", proof.toNbt());
            completions.add(completion);
            support.add(proof.toNbt());
        }
        var board = new CompoundTag();
        board.putString("realm", realm.toString());
        board.putLong("revision", 3L * count);
        board.put("completions", completions);
        var boards = new ListTag();
        boards.add(board);
        var projects = new CompoundTag();
        projects.putInt("schema", 2);
        projects.put("boards", boards);
        var quest = (CompoundTag) QuestState.TYPE.codec().encodeStart(NbtOps.INSTANCE, QuestState.TYPE.constructor().get()).getOrThrow();
        quest.put("kingdomProjects", projects);
        var supportProofs = new CompoundTag();
        supportProofs.putInt("schema", 1);
        supportProofs.put("records", support);
        var network = (CompoundTag) LivingVillageNetworkState.TYPE.codec().encodeStart(
                NbtOps.INSTANCE, LivingVillageNetworkState.TYPE.constructor().get()).getOrThrow();
        network.put("projectSupport", supportProofs);
        return new Fixture(realm, quest, network, first, last);
    }

    private static UUID next(Random random) { return new UUID(random.nextLong(), random.nextLong()); }

    private static void measure(String name, int count, CompoundTag data, java.util.function.Consumer<CompoundTag> decode)
            throws Exception {
        var root = new CompoundTag();
        root.put("data", data);
        root.putInt("DataVersion", SharedConstants.getCurrentVersion().dataVersion().version());
        var compressed = new ByteArrayOutputStream();
        NbtIo.writeCompressed(root, compressed);
        byte[] bytes = compressed.toByteArray();
        long[] elapsed = new long[7];
        for (int i = -2; i < elapsed.length; i++) {
            long start = System.nanoTime();
            var loaded = NbtIo.readCompressed(new ByteArrayInputStream(bytes), NbtAccounter.unlimitedHeap());
            decode.accept(loaded.getCompoundOrEmpty("data"));
            if (i >= 0) elapsed[i] = System.nanoTime() - start;
        }
        Arrays.sort(elapsed);
        System.out.printf(java.util.Locale.ROOT,
                "PROJECT_SAVE_MEASURE %s records=%d gzip_bytes=%d median_load_ms=%.3f%n",
                name, count, bytes.length, elapsed[elapsed.length / 2] / 1_000_000.0);
    }
}
