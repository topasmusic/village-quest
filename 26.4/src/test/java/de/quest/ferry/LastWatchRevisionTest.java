package de.quest.ferry;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Objects;
import net.minecraft.SharedConstants;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Rotation;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

final class LastWatchRevisionTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void savedTowerReservationsKeepTheirTemplate() {
        var origin = new BlockPos(-133, 64, 271);
        var old = new FerryExpeditions.Layout(origin, origin, Rotation.CLOCKWISE_90);
        var stop = FerryExpeditions.Stop.WATCHTOWER;
        assertEquals("forgotten_kingdom/last_watch_unreleased_51",
                FerryPlacement.authoredTemplate(stop, FerryExpeditions.Layout.read(old.write())));
        var fresh = old.write();
        fresh.putInt("structureRevision", 1);
        assertEquals("forgotten_kingdom/last_watch",
                FerryPlacement.authoredTemplate(stop, FerryExpeditions.Layout.read(fresh)));
    }
    @ParameterizedTest
    @EnumSource(Rotation.class)
    void continuousLadderHasAlignedRungsAndStoneSupport(Rotation turn) throws Exception {
        StructureTemplate template;
        try (var in = Objects.requireNonNull(getClass().getResourceAsStream(
                "/data/village-quest/structure/forgotten_kingdom/last_watch.nbt"))) {
            var tag = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
            for (var entry : tag.getListOrEmpty("palette")) {
                var row = (CompoundTag) entry;
                var id = Identifier.parse(row.getStringOr("id", ""));
                assertTrue(BuiltInRegistries.BLOCK.containsKey(id), id.toString());
                var encoded = NbtUtils.writeBlockState(NbtUtils.readBlockState(BuiltInRegistries.BLOCK, row));
                row.getCompoundOrEmpty("properties").forEach((name, value) ->
                        assertEquals(value, encoded.getCompoundOrEmpty("properties").get(name), id + " " + name));
            }
            template = StructureTemplate.load(BuiltInRegistries.BLOCK, tag);
        }
        var origin = new BlockPos(-133, 64, 271);
        var settings = new StructurePlaceSettings().setRotation(turn);
        var rungs = template.filterBlocks(origin, settings, Blocks.LADDER);
        var stone = template.filterBlocks(origin, settings, Blocks.STONE_BRICKS);
        assertEquals(22, rungs.size());
        for (int y = 3; y <= 24; y++) {
            var pos = origin.offset(new BlockPos(11, y, 12).rotate(turn));
            assertTrue(rungs.stream().anyMatch(block -> block.pos().equals(pos)
                    && block.state().getValue(LadderBlock.FACING) == turn.rotate(Direction.WEST)), pos.toString());
            assertTrue(stone.stream().anyMatch(block -> block.pos().equals(pos.relative(turn.rotate(Direction.EAST)))));
        }
    }
}
