package de.quest.ferry;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Objects;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

final class RoyalCryptTemplateTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @ParameterizedTest
    @EnumSource(Rotation.class)
    void newAndLegacyLayoutsResolveTheirOwnTemplatesAndReadings(Rotation rotation) throws Exception {
        var origin = new BlockPos(-109, 59, 168);
        var legacy = new FerryExpeditions.Layout(origin, origin, rotation);
        var previous = new FerryExpeditions.Layout(origin, origin, rotation, 0, 1);
        var modern = new FerryExpeditions.Layout(origin, origin, rotation, 0, FerryExpeditions.Layout.CURRENT_CRYPT_REVISION);
        assertFalse(legacy.write().contains("cryptRevision"));
        var invalid = modern.write();
        invalid.putInt("cryptRevision", FerryExpeditions.Layout.CURRENT_CRYPT_REVISION + 1);
        assertNull(FerryExpeditions.Layout.read(invalid));
        var puzzle = PhaseBAdventureDesign.puzzle(FerryExpeditions.Stop.CRYPT);
        var settings = new StructurePlaceSettings().setRotation(rotation);
        for (var layout : new FerryExpeditions.Layout[]{legacy, previous, modern}) {
            var restored = FerryExpeditions.Layout.read(layout.write());
            assertEquals(layout, restored);
            String template = FerryPlacement.authoredTemplate(FerryExpeditions.Stop.CRYPT, restored);
            assertEquals("forgotten_kingdom/" + switch (layout.cryptRevision()) {
                case 0 -> "royal_crypt_unreleased_48";
                case 1 -> "royal_crypt_unreleased_49";
                default -> "royal_crypt";
            }, template);
            try (var in = Objects.requireNonNull(getClass().getResourceAsStream("/data/village-quest/structure/" + template + ".nbt"))) {
                var tag = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
                var structure = new StructureTemplate();
                structure.load(BuiltInRegistries.BLOCK, tag);
                assertEquals(new Vec3i(41, 24, 45), structure.getSize());
                var readings = new java.util.ArrayList<>(puzzle.anchors());
                readings.add(puzzle.treasure());
                for (var reading : readings) {
                    var block = BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(reading.block()));
                    var pos = origin.offset(reading.position().rotate(rotation));
                    var face = pos.relative(rotation.rotate(reading.face()));
                    assertTrue(structure.filterBlocks(origin, settings, block).stream().anyMatch(info -> info.pos().equals(pos)));
                    assertTrue(structure.filterBlocks(origin, settings, Blocks.AIR).stream().anyMatch(info -> info.pos().equals(face)));
                }
                if (layout.cryptRevision() != 0) {
                    for (int z = 3; z <= 12; z++) {
                        var pos = origin.offset(new BlockPos(20, 13 - z, z).rotate(rotation));
                        assertTrue(structure.filterBlocks(origin, settings, Blocks.STONE_BRICK_STAIRS).stream()
                                .anyMatch(info -> info.pos().equals(pos) && info.state().getValue(StairBlock.FACING)
                                        == rotation.rotate(net.minecraft.core.Direction.NORTH)));
                    }
                }
                if (layout == modern) {
                    for (int z = 36; z <= 37; z++) {
                        var feet = origin.offset(new BlockPos(20, 2, z).rotate(rotation));
                        var air = structure.filterBlocks(origin, settings, Blocks.AIR);
                        assertTrue(air.stream().anyMatch(info -> info.pos().equals(feet)));
                        assertTrue(air.stream().anyMatch(info -> info.pos().equals(feet.above())));
                        assertTrue(structure.filterBlocks(origin, settings, Blocks.DEEPSLATE_TILES).stream()
                                .anyMatch(info -> info.pos().equals(feet.below())));
                    }
                }
            }
        }
    }

    @ParameterizedTest
    @EnumSource(Rotation.class)
    void surveyFollowsTheHillAndRejectsThinCoverAndWetAprons(Rotation rotation) {
        var mouth = new BlockPos(-221, 0, 340);
        var inverse = Rotation.values()[(4 - rotation.ordinal()) % 4];
        FerryTrialStructure.Terrain hillside = point -> {
            int z = point.subtract(mouth).rotate(inverse).getZ();
            return new FerryTrialStructure.Surface(70 + Math.min(8, Math.max(0, (z-4)/2)), false, false);
        };
        var layout = FerryTerrain.crypt(mouth, hillside, -64, 319);
        assertNotNull(layout);
        assertEquals(rotation, layout.rotation());
        assertEquals(FerryExpeditions.Layout.CURRENT_CRYPT_REVISION, layout.cryptRevision());
        assertEquals(mouth.atY(70), layout.origin().offset(new BlockPos(20, 11, 0).rotate(rotation)));
        assertTrue(FerryTerrain.cryptCover(layout, p -> hillside.sample(p).height()));
        var hole = layout.origin().offset(new BlockPos(21, 0, 36).rotate(rotation)).atY(0);
        assertFalse(FerryTerrain.cryptCover(layout, p -> p.equals(hole) ? 70 : hillside.sample(p).height()));
        assertNull(FerryTerrain.crypt(mouth, p -> new FerryTrialStructure.Surface(70, false, false), -64, 319));
        assertNull(FerryTerrain.crypt(mouth, p -> p.equals(mouth) ? hillside.sample(p)
                : new FerryTrialStructure.Surface(70, true, true), -64, 319));
    }
}
