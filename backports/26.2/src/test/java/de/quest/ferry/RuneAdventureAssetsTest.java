package de.quest.ferry;

import static org.junit.jupiter.api.Assertions.*;

import de.quest.ferry.FerryRuneAdventure.Room;
import de.quest.ferry.FerryRuneAdventure.Surface;
import de.quest.network.RuneSightPayload;
import io.netty.buffer.Unpooled;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

final class RuneAdventureAssetsTest {
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(strings={"v3","v4"})
    void everyPersonalMarkAndItsReplacementHaveTheirAuthoredSupport(String version) throws Exception {
        var templates = new EnumMap<Room, Map<BlockPos, String>>(Room.class);
        for (var room : Room.values()) {
            String name = switch (room) {
                case TOLL -> "ruin";
                case INN -> "inn";
                case VAULT -> "vault";
            };
            var path = "/data/village-quest/structure/ferry_road/"+version+"/" + name + ".nbt";
            try (var input = Objects.requireNonNull(getClass().getResourceAsStream(path), path)) {
                var nbt = NbtIo.readCompressed(input, NbtAccounter.unlimitedHeap());
                var palette = nbt.getListOrEmpty("palette");
                var blocks = new HashMap<BlockPos, String>();
                for (var item : nbt.getListOrEmpty("blocks")) {
                    var row = (CompoundTag) item;
                    var pos = row.getListOrEmpty("pos");
                    var state = (CompoundTag) palette.get(row.getIntOr("state", -1));
                    blocks.put(new BlockPos(pos.getIntOr(0, -1), pos.getIntOr(1, -1), pos.getIntOr(2, -1)),
                            state.getStringOr("Name", ""));
                }
                templates.put(room, blocks);
                assertFalse(blocks.containsValue("minecraft:gold_block"));
                assertFalse(blocks.containsValue("minecraft:raw_gold_block"));
            }
        }
        for (var rune : FerryRuneAdventure.RUNES) {
            assertSurface(templates.get(rune.room()), rune.primary());
            if (rune.backup() != null) assertSurface(templates.get(rune.room()), rune.backup());
        }
    }

    private static void assertSurface(Map<BlockPos, String> blocks, Surface face) {
        assertEquals("minecraft:" + face.block(), blocks.get(face.pos()), face.toString());
        assertEquals("minecraft:air", blocks.getOrDefault(face.pos().relative(face.face()), "minecraft:air"), face.toString());
    }

    @Test void theClientFramePreservesTheRotatedFaceAndDropsWhenOnlyClearIsSent() {
        var mark = new RuneSightPayload.Mark(new BlockPos(-213, 40, 173), Direction.WEST, 5);
        var overworld = Identifier.withDefaultNamespace("overworld");
        var second = new RuneSightPayload.Mark(new BlockPos(-212, 40, 173), Direction.WEST, 6);
        assertThrows(IllegalArgumentException.class, () -> new RuneSightPayload(overworld, List.of(mark, second)));
        for (var value : List.of(new RuneSightPayload(overworld, List.of(mark)), new RuneSightPayload(overworld, List.of()))) {
            var bytes = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
            try {
                RuneSightPayload.CODEC.encode(bytes, value);
                assertEquals(value, RuneSightPayload.CODEC.decode(bytes));
                assertEquals(0, bytes.readableBytes());
            } finally {
                bytes.release();
            }
        }
    }

    @Test void lessonDisplayAndClearTravelSeparatelyFromCircletRunes() {
        var overworld = Identifier.withDefaultNamespace("overworld");
        for (var lesson : List.of(new RuneSightPayload.Lesson(overworld, new BlockPos(-213, 40, 173), true),
                new RuneSightPayload.Lesson(overworld, BlockPos.ZERO, false))) {
            var bytes = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
            try {
                RuneSightPayload.Lesson.CODEC.encode(bytes, lesson);
                assertEquals(lesson, RuneSightPayload.Lesson.CODEC.decode(bytes));
                assertEquals(0, bytes.readableBytes());
            } finally {
                bytes.release();
            }
        }
    }
}
