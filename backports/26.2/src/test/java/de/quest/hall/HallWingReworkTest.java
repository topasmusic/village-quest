package de.quest.hall;

import static org.junit.jupiter.api.Assertions.*;

import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Rotation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

final class HallWingReworkTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @ParameterizedTest
    @CsvSource({
        "RELICS,725688e42ce92abaa782e2c85c444370a01fb4ba67dcc6b3761eb13656e7737d,9,197,379,213,6",
        "MASTERS,6a21d69e0cb134d737f16711ed01c50f3220502c8cb679e0345529c878321dea,7,220,252,227,17",
        "KINGS,b8ee6d6e207138ff6706274077231155b23af9b3f2180c592423721c9163df28,8,199,626,228,25",
        "STORIES,ab75894ef5806ca1681da45124fef3d8586c97bf736a6a87e172354b79f232eb,5,237,303,250,71",
        "GUILD,bf380413e5e793464711c4f85019da074b39bab4876d94480fc3d3595a4582e0,13,228,254,275,32"
    })
    void newBuildsUseActiveSlotsAndSavedProjectsKeepEarlierBills(
            HallPlan.Kind kind, String oldVersion, int slots, int ground, int walls, int roof, int fittings) {
        var active = HallPlan.get(kind);
        var prior = HallPlan.forVersion(kind, oldVersion);
        assertNotNull(prior);
        assertNotEquals(oldVersion, active.version());
        assertEquals(slots, active.exhibits().size());
        for (var slot : active.exhibits())
            assertTrue(active.exhibits().contains(new BlockPos(active.size().getX()-1-slot.getX(),slot.getY(),slot.getZ())));
        assertEquals(prior.size(), active.size());
        assertEquals(prior.entrance(), active.entrance());
        assertEquals(List.of(ground, walls, roof, fittings),
                prior.costs().stream().map(cost -> cost.values().stream().mapToInt(Integer::intValue).sum()).toList());
        var ledger = new HallProjects();
        var job = new HallProjects.Project(UUID.randomUUID(), UUID.randomUUID(), kind, oldVersion,
                new BlockPos(15, 70, 45), Rotation.CLOCKWISE_90);
        var stone = prior.cost(0).entrySet().stream().filter(row -> row.getValue() >= 5).findFirst().orElseThrow().getKey();
        assertTrue(job.accept(1, stone, 5));
        ledger.add(job);
        var restored = HallProjects.read(ledger.write()).project(job.id);
        assertTrue(restored.current());
        assertEquals(prior.work(), restored.plan().work());
        assertEquals(5, restored.delivered(0, stone));
        assertEquals(job.remaining(stone), restored.remaining(stone));
    }

    @ParameterizedTest
    @CsvSource({
        "RELICS,725688e42ce92abaa782e2c85c444370a01fb4ba67dcc6b3761eb13656e7737d",
        "MASTERS,6a21d69e0cb134d737f16711ed01c50f3220502c8cb679e0345529c878321dea",
        "KINGS,b8ee6d6e207138ff6706274077231155b23af9b3f2180c592423721c9163df28",
        "STORIES,ab75894ef5806ca1681da45124fef3d8586c97bf736a6a87e172354b79f232eb",
        "GUILD,bf380413e5e793464711c4f85019da074b39bab4876d94480fc3d3595a4582e0"
    })
    void everySupportedConnectorKeepsItsEntranceAndCrateAcrossRotations(HallPlan.Kind kind, String oldVersion) throws Exception {
        var active = HallPlan.get(kind);
        var previous = HallPlan.forVersion(kind, oldVersion);
        assertNotNull(previous);
        for (var folder : List.of("", "previous/", "unreleased_31/", "unreleased_32/", "unreleased_33/",
                "unreleased_38/", "unreleased_40/", "unreleased_41/")) {
            String parentVersion;
            try (var stream = Objects.requireNonNull(getClass().getResourceAsStream(
                    "/data/village-quest/construction/" + folder + "great_hall.json"))) {
                parentVersion = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(stream.readAllBytes()));
            }
            for (var turn : Rotation.values()) {
                var main = new HallProjects.Project(UUID.randomUUID(), UUID.randomUUID(), HallPlan.Kind.GREAT_HALL,
                        parentVersion, new BlockPos(-70, 64, 55), turn);
                assertTrue(main.current());
                for (var id : HallExpansionPlanner.sockets(main)) {
                    var wing = HallExpansionPlanner.proposal(main, kind, id);
                    assertEquals(active.version(), wing.version);
                    assertFalse(wing.bounds().overlaps(main.bounds()));
                    assertEquals(previous.bounds(wing.origin, wing.rotation), wing.bounds());
                    assertEquals(previous.chest(wing.origin, wing.rotation, true, wing.mirrorCrate), wing.cratePositions());
                    assertTrue(wing.cratePositions().stream().noneMatch(wing.bounds()::contains));
                    var outlet = HallPlan.approach(wing.origin, wing.rotation);
                    assertTrue(main.bounds().contains(outlet));
                    assertTrue(main.plan().work().stream().noneMatch(work ->
                            main.at(work.pos()).equals(outlet) || main.at(work.pos()).equals(outlet.above())));
                    assertTrue(active.work().stream().noneMatch(work ->
                            work.pos().equals(active.entrance()) || work.pos().equals(active.entrance().above())));
                    main.mode = HallProjects.Mode.COMPLETE;
                    main.blessed = true;
                    var ledger = new HallProjects();
                    ledger.add(main);
                    var otherKind = kind == HallPlan.Kind.RELICS ? HallPlan.Kind.MASTERS : HallPlan.Kind.RELICS;
                    var neighbor = HallExpansionPlanner.proposal(main, otherKind, id);
                    ledger.add(neighbor);
                    // The first main-hall layout can reserve a chest cell also used by a wide east wing.
                    // Only test the neighbor as the blocker if the parent did not already block the site.
                    boolean parentCrateConflict = main.cratePositions().stream().anyMatch(wing.bounds()::contains)
                            || wing.cratePositions().stream().anyMatch(pos ->
                                    main.bounds().contains(pos) || main.cratePositions().contains(pos));
                    if (main.plan().hasChoirConnections()) assertFalse(parentCrateConflict);
                    var overlap = new HallConstruction.Obstacle("overlap", parentCrateConflict ? main.origin : neighbor.origin);
                    assertEquals(overlap, HallConstruction.survey(null, null, ledger, wing));
                    neighbor.mode = HallProjects.Mode.COMPLETE;
                    assertEquals(overlap, HallConstruction.survey(null, null, ledger, wing));
                }
            }
        }
    }

    @ParameterizedTest
    @EnumSource(value = HallPlan.Kind.class, names = {"RELICS", "MASTERS", "KINGS", "STORIES", "GUILD"})
    void blockStatesAndPhaseBillComeFromTheSameGeometry(HallPlan.Kind kind) throws Exception {
        var plan = HallPlan.get(kind);
        try (var stream = Objects.requireNonNull(getClass().getResourceAsStream(
                "/data/village-quest/structure/hall/" + kind.id() + ".nbt"))) {
            var template = NbtIo.readCompressed(stream, NbtAccounter.unlimitedHeap());
            var palette = template.getListOrEmpty("palette");
            var mesh = new java.util.HashMap<BlockPos, CompoundTag>();
            for (var entry : template.getListOrEmpty("blocks")) {
                var row = (CompoundTag) entry;
                var state = palette.getCompoundOrEmpty(row.getIntOr("state", -1));
                if (state.getStringOr("Name", "").equals("minecraft:air")) continue;
                var pos = row.getListOrEmpty("pos");
                assertNull(mesh.put(new BlockPos(pos.getIntOr(0, -1), pos.getIntOr(1, -1), pos.getIntOr(2, -1)), state));
            }
            assertEquals(plan.work().size(), mesh.size());
            for (var work : plan.work()) {
                var state = mesh.get(work.pos());
                assertNotNull(state, work.pos()::toShortString);
                assertEquals(work.block().toString(), state.getStringOr("Name", ""), work.pos()::toShortString);
                var props = state.getCompoundOrEmpty("Properties");
                assertEquals(work.properties().keySet(), props.keySet());
                work.properties().forEach((name, value) -> assertEquals(value, props.getStringOr(name, "")));
            }
        }
        assertEquals(HallExhibits.wing(kind).size(), plan.exhibits().size());
        for (int phase = 0; phase < 4; phase++) {
            var section = phase;
            var tally = new java.util.HashMap<Identifier, Integer>();
            plan.work().stream().filter(w -> w.phase() == section && w.material() != null)
                    .forEach(w -> tally.merge(w.material(), 1, Integer::sum));
            assertEquals(HallPlan.finishedParts(kind).cost(phase), tally);
        }
    }
}
