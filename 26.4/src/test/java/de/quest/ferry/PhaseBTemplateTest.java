package de.quest.ferry;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.Objects;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

final class PhaseBTemplateTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @org.junit.jupiter.api.Test void cargoDeckConnectsOpenWaterToADryWarehouse() {
        var point = new BlockPos(0, 0, 0);
        var site = FerryTerrain.cargo(point, pos -> pos.getZ() < 6
                ? new FerryTrialStructure.Surface(63, true, true)
                : new FerryTrialStructure.Surface(64, false, false), -64, 320);
        assertNotNull(site);
        assertEquals(64, site.origin().getY() + 2);
        assertEquals(Rotation.NONE, site.rotation());
        for (boolean wet : new boolean[]{true,false}) {
            assertNull(FerryTerrain.cargo(point, pos -> new FerryTrialStructure.Surface(63, wet, wet), -64, 320));
        }
        assertNull(FerryTerrain.cargo(point, pos -> pos.getZ() < 6
                ? new FerryTrialStructure.Surface(63, true, true)
                : new FerryTrialStructure.Surface(71, false, false), -64, 320));
    }

    @ParameterizedTest
    @EnumSource(value = FerryExpeditions.Stop.class, names = {"CROSSING", "VAULT"}, mode = EnumSource.Mode.EXCLUDE)
    void allMandatoryReadingsAreRealBlocksUnderEveryRotation(FerryExpeditions.Stop stop) throws Exception {
        var name = "/data/village-quest/structure/forgotten_kingdom/" + stop.template + ".nbt";
        try (var in = Objects.requireNonNull(getClass().getResourceAsStream(name))) {
            var authored = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
            assertEquals(5023, NbtUtils.getDataVersion(authored));
            var nbt = DataFixTypes.STRUCTURE.updateToCurrentVersion(
                    DataFixers.getDataFixer(), authored, NbtUtils.getDataVersion(authored));
            nbt.getListOrEmpty("palette").forEach(value -> {
                var row = (net.minecraft.nbt.CompoundTag) value;
                assertTrue(BuiltInRegistries.BLOCK.containsKey(Identifier.parse(row.getStringOr("id", ""))), row.toString());
            });
            assertTrue(nbt.getListOrEmpty("entities").isEmpty());
            var structure = StructureTemplate.load(BuiltInRegistries.BLOCK, nbt);
            var puzzle = PhaseBAdventureDesign.puzzle(stop);
            var anchors = new ArrayList<>(puzzle.anchors());
            if (puzzle.treasure() != null) anchors.add(puzzle.treasure());
            var origin = new BlockPos(-193, 52, 153);
            for (var rotation : Rotation.values()) {
                var settings = new StructurePlaceSettings().setRotation(rotation);
                assertTrue(structure.getBoundingBox(settings, origin).isInside(origin.offset(puzzle.entry().rotate(rotation))));
                for (var anchor : anchors) {
                    var block = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(anchor.block()));
                    var expected = origin.offset(anchor.position().rotate(rotation));
                    assertTrue(structure.filterBlocks(origin, settings, block).stream().anyMatch(found -> found.pos().equals(expected)),
                            stop.name() + " " + rotation + " " + anchor);
                }
            }
        }
    }

    @ParameterizedTest
    @EnumSource(Rotation.class)
    void castleKeepsAllLadderPositionsAndStatesInTheNativeRotation(Rotation rotation) throws Exception {
        var oldCastle = loadCastle("royal_castle_unreleased_47");
        var newCastle = loadCastle("royal_castle");
        var origin = new BlockPos(-193, 52, 153);
        var settings = new StructurePlaceSettings().setRotation(rotation);
        var oldLadders = oldCastle.filterBlocks(origin, settings, net.minecraft.world.level.block.Blocks.LADDER);
        var newLadders = newCastle.filterBlocks(origin, settings, net.minecraft.world.level.block.Blocks.LADDER);
        assertEquals(new net.minecraft.core.Vec3i(61, 31, 51), newCastle.getSize());
        assertEquals(81, oldLadders.size());
        assertEquals(new java.util.HashSet<>(oldLadders), new java.util.HashSet<>(newLadders));
    }

    private StructureTemplate loadCastle(String name) throws Exception {
        var path = "/data/village-quest/structure/forgotten_kingdom/" + name + ".nbt";
        try (var in = Objects.requireNonNull(getClass().getResourceAsStream(path))) {
            var structure = StructureTemplate.load(BuiltInRegistries.BLOCK, NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap()));
            return structure;
        }
    }
}
