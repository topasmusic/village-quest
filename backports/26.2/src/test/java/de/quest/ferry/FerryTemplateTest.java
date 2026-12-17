package de.quest.ferry;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Objects;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

final class FerryTemplateTest {
    @BeforeAll static void loadRegistry() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @ParameterizedTest
    @ValueSource(strings = {"ruin", "inn", "vault"})
    void packedTemplatesRoundTripWithEveryAuthoredBlockAndDocument(String kind) throws Exception {
        String resource = "/data/village-quest/structure/ferry_road/v2/" + kind + ".nbt";
        try (var input = Objects.requireNonNull(getClass().getResourceAsStream(resource), resource)) {
            var authored = NbtIo.readCompressed(input, NbtAccounter.unlimitedHeap());
            var template = new StructureTemplate();
            template.load(BuiltInRegistries.BLOCK, authored);
            var saved = template.save(new CompoundTag());
            assertEquals(authored.getListOrEmpty("size"), saved.getListOrEmpty("size"));
            assertEquals(authored.getListOrEmpty("blocks").size(), saved.getListOrEmpty("blocks").size());
            for (var entry : authored.getListOrEmpty("palette")) {
                var palette = (CompoundTag) entry;
                var id = Identifier.parse(palette.getStringOr("Name", ""));
                assertTrue(BuiltInRegistries.BLOCK.containsKey(id), id.toString());
                var state = NbtUtils.readBlockState(BuiltInRegistries.BLOCK, palette);
                var encoded = NbtUtils.writeBlockState(state);
                palette.getCompoundOrEmpty("Properties").forEach((key, value) ->
                        assertEquals(value, encoded.getCompoundOrEmpty("Properties").get(key), id + " " + key));
                var turned = state;
                for (int i = 0; i < 4; i++) turned = turned.rotate(Rotation.CLOCKWISE_90);
                assertSame(state, turned);
            }
            for (var evidence : FerryEvidence.values()) {
                if (!evidence.site.equals(kind)) continue;
                var pos = evidence.anchor;
                var block = authored.getListOrEmpty("blocks").stream().map(CompoundTag.class::cast)
                        .filter(row -> {
                            var list = row.getListOrEmpty("pos");
                            return list.getIntOr(0, -1) == pos.getX() && list.getIntOr(1, -1) == pos.getY()
                                    && list.getIntOr(2, -1) == pos.getZ();
                        }).findFirst().orElseThrow();
                var components = block.getCompoundOrEmpty("nbt").getCompoundOrEmpty("Book").getCompoundOrEmpty("components");
                assertEquals(evidence.key, components.getCompoundOrEmpty("minecraft:custom_data")
                        .getStringOr(FerryEvidence.BOOK_MARKER, ""));
                assertEquals("quest.village-quest.ferry.reading." + evidence.key + ".title",
                        components.getCompoundOrEmpty("minecraft:item_name").getStringOr("translate", ""));
                for (Rotation rotation : Rotation.values()) {
                    var site = new FerrySites.Site("overworld-v2-0_0", kind, new BlockPos(-31, 71, -50), rotation);
                    var hit = site.origin().offset(pos.rotate(rotation));
                    assertTrue(FerrySites.bounds(template, site).isInside(hit));
                }
            }
        }
    }

    @Test void missingAndFutureCertificatesNeverRebindAnExistingRoad() {
        var road = FerrySites.roadId(new ChunkPos(-1, 3));
        assertEquals("overworld-v1--1_3", road);
        assertNotEquals(road, FerrySites.roadId(new ChunkPos(1, -3)));
        var origin = new BlockPos(-211, 63, 200);
        var row = new CompoundTag();
        var loc = new CompoundTag();
        loc.putLong("origin", origin.asLong());
        loc.putString("rotation", "clockwise_90");
        row.put("ruin", loc);
        assertTrue(FerrySites.recordedSite(row, road, "ruin").isEmpty());
        row.putInt("revision", 1);
        assertEquals(new FerrySites.Site(road, "ruin", origin, Rotation.CLOCKWISE_90),
                FerrySites.recordedSite(row.copy(), road, "ruin").orElseThrow());
        assertTrue(FerrySites.recordedSite(row, road, "vault").isEmpty());
        row.putInt("revision", 2);
        assertTrue(FerrySites.recordedSite(row, road, "ruin").isEmpty());
        var production = FerrySites.roadId(new ChunkPos(-1, 3), 2);
        assertEquals(new FerrySites.Site(production, "ruin", origin, Rotation.CLOCKWISE_90),
                FerrySites.recordedSite(row, production, "ruin").orElseThrow());
    }

    @ParameterizedTest
    @ValueSource(strings = {"ruin", "inn", "vault"})
    void theActualExpeditionTemplatesHaveLoadedDistinctWitnessesForRecovery(String kind) throws Exception {
        String resource = "/data/village-quest/structure/ferry_road/v3/" + kind + ".nbt";
        try (var input = Objects.requireNonNull(getClass().getResourceAsStream(resource), resource)) {
            var template = new StructureTemplate();
            template.load(BuiltInRegistries.BLOCK, NbtIo.readCompressed(input, NbtAccounter.unlimitedHeap()));
            for (var facing : Rotation.values()) {
                var origin = new BlockPos(-198, 50, -127);
                var settings = new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings().setRotation(facing);
                var witnesses = FerryPlacement.witnesses(template, origin, settings);
                assertTrue(witnesses.size() >= 12, kind);
                var bounds = template.getBoundingBox(settings, origin);
                assertTrue(witnesses.stream().allMatch(witness -> bounds.isInside(witness.pos())));
                assertTrue(FerryPlacement.allWitnessesLost(witnesses, pos -> true, witness -> false));
                assertFalse(FerryPlacement.allWitnessesLost(witnesses, pos -> true, witness -> witness.equals(witnesses.getLast())));
            }
        }
    }
}
