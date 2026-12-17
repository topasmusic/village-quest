package de.quest.ferry;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HashMap;
import java.util.Objects;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.server.Bootstrap;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

final class RoyalForgeRevisionTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void oldAndFreshReservationsResolveDifferentTemplatesAfterReload() {
        var origin = new BlockPos(-133, 64, 271);
        var old = new FerryExpeditions.Layout(origin, origin, Rotation.CLOCKWISE_90);
        assertEquals("forgotten_kingdom/royal_forge_unreleased_50", resolve(old.write()));

        var fresh = old.write();
        fresh.putInt("structureRevision", 1);
        assertEquals("forgotten_kingdom/royal_forge", resolve(fresh));
        fresh.putInt("structureRevision", -1);
        assertNull(FerryExpeditions.Layout.read(fresh));
    }

    @ParameterizedTest
    @EnumSource(Rotation.class)
    void entryAndWorkstationsStayUsableWhileShelterMustBeRepaired(Rotation turn) throws Exception {
        var states = new HashMap<BlockPos, BlockState>();
        try (var in = Objects.requireNonNull(getClass().getResourceAsStream(
                "/data/village-quest/structure/forgotten_kingdom/royal_forge.nbt"))) {
            var tag = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
            var palette = tag.getListOrEmpty("palette");
            for (var entry : palette) {
                var row = (CompoundTag) entry;
                var id = Identifier.parse(row.getStringOr("Name", ""));
                assertTrue(BuiltInRegistries.BLOCK.containsKey(id), id.toString());
                var state = NbtUtils.readBlockState(BuiltInRegistries.BLOCK, row);
                var encoded = NbtUtils.writeBlockState(state).getCompoundOrEmpty("Properties");
                row.getCompoundOrEmpty("Properties").forEach((name, value) ->
                        assertEquals(value, encoded.get(name), id + " " + name));
            }
            for (var value : tag.getListOrEmpty("blocks")) {
                var row = (CompoundTag) value;
                var coordinates = row.getListOrEmpty("pos");
                var pos = new BlockPos(coordinates.getIntOr(0, -1), coordinates.getIntOr(1, -1),
                        coordinates.getIntOr(2, -1)).rotate(turn);
                var block = (CompoundTag) palette.get(row.getIntOr("state", -1));
                states.put(pos, NbtUtils.readBlockState(BuiltInRegistries.BLOCK, block).rotate(turn));
            }
        }

        var world = EmptyBlockGetter.INSTANCE;
        assertTrue(states.get(new BlockPos(16, 4, 18).rotate(turn)).is(Blocks.FURNACE));
        assertTrue(states.get(new BlockPos(13, 3, 10).rotate(turn)).is(Blocks.ANVIL));
        assertTrue(states.get(new BlockPos(28, 3, 20).rotate(turn)).is(Blocks.CRAFTING_TABLE));
        for (int z = 2; z <= 6; z++) {
            var feet = new BlockPos(17, 3, z).rotate(turn);
            assertTrue(states.get(feet).getCollisionShape(world, feet).isEmpty());
            assertTrue(states.get(feet.above()).getCollisionShape(world, feet.above()).isEmpty());
            assertTrue(states.get(feet.below()).isFaceSturdy(world, feet.below(), Direction.UP));
        }
        for (int x = 22; x <= 25; x++) {
            for (int z = 17; z <= 19; z++) {
                for (int y = 11; y <= 17; y++) {
                    var pos = new BlockPos(x, y, z).rotate(turn);
                    assertFalse(states.getOrDefault(pos, Blocks.AIR.defaultBlockState())
                            .isFaceSturdy(world, pos, Direction.UP), pos.toString());
                }
            }
        }
    }

    private static String resolve(CompoundTag saved) {
        var layout = Objects.requireNonNull(FerryExpeditions.Layout.read(saved));
        var name = FerryPlacement.authoredTemplate(FerryExpeditions.Stop.FORGE, layout);
        assertNotNull(RoyalForgeRevisionTest.class.getResource("/data/village-quest/structure/" + name + ".nbt"));
        return name;
    }
}
