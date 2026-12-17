package de.quest.network;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Personal render data carries only visible marks. Quest answers use a separate, bounded request. */
public record RuneSightPayload(Identifier dimension, List<Mark> marks) implements CustomPacketPayload {
    private static final int MAX_MARKS = 1;
    public static final Type<RuneSightPayload> ID = new Type<>(id("rune_sight_v4"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RuneSightPayload> CODEC = StreamCodec.of((out, view) -> {
        out.writeIdentifier(view.dimension);
        out.writeVarInt(view.marks.size());
        for (var mark : view.marks) {
            out.writeBlockPos(mark.point);
            out.writeByte(mark.face.ordinal());
            out.writeByte(mark.symbol | (mark.expedition ? 64 : 0) | (mark.trace ? 128 : 0));
        }
    }, in -> {
        var dimension = in.readIdentifier();
        int length = in.readVarInt();
        if (length < 0 || length > MAX_MARKS) throw new IllegalArgumentException("Rune sight packet too large");
        var marks = new ArrayList<Mark>(length);
        for (int i = 0; i < length; i++) {
            var point = in.readBlockPos();
            int face = in.readUnsignedByte();
            int symbol = in.readUnsignedByte();
            if (face >= Direction.values().length || (symbol & 63) > 11) throw new IllegalArgumentException("Unknown rune mark");
            marks.add(new Mark(point, Direction.values()[face], symbol & 63, (symbol & 128) != 0, (symbol & 64) != 0));
        }
        return new RuneSightPayload(dimension, marks);
    });

    public RuneSightPayload {
        marks = List.copyOf(marks);
        if (marks.size() > MAX_MARKS) throw new IllegalArgumentException("Too many visible runes");
    }

    public record Mark(BlockPos point, Direction face, int symbol, boolean trace, boolean expedition) {
        public Mark(BlockPos point, Direction face, int symbol, boolean trace) { this(point,face,symbol,trace,false); }
        public Mark(BlockPos point, Direction face, int symbol) { this(point, face, symbol, false); }

        public Mark {
            point = point.immutable();
            if (symbol < 0 || symbol > 11) throw new IllegalArgumentException("Unknown rune symbol");
        }
    }

    @Override public Type<RuneSightPayload> type() { return ID; }

    public record Lesson(Identifier dimension, BlockPos stone, boolean visible) implements CustomPacketPayload {
        public static final int DISPLAY_TICKS = 20 * 20;
        public static final int WAVE_SYMBOL = 1;
        public static final int VIEW_DISTANCE = 14;
        public static final Type<Lesson> ID = new Type<>(id("rune_lesson"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Lesson> CODEC = StreamCodec.of((out, lesson) -> {
            out.writeIdentifier(lesson.dimension);
            out.writeBlockPos(lesson.stone);
            out.writeBoolean(lesson.visible);
        }, in -> new Lesson(in.readIdentifier(), in.readBlockPos(), in.readBoolean()));

        public Lesson {
            stone = stone.immutable();
        }

        @Override public Type<Lesson> type() { return ID; }
    }

    public record Journal(int page, int findings, int feedback, UUID session) implements CustomPacketPayload {
        public static final Type<Journal> ID = new Type<>(id("ferry_adventure_journal_v2"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Journal> CODEC = StreamCodec.of((out, view) -> {
            out.writeByte(view.page);
            out.writeVarInt(view.findings);
            out.writeByte(view.feedback);
            out.writeUUID(view.session);
        }, in -> new Journal(in.readUnsignedByte(), in.readVarInt(), in.readUnsignedByte(), in.readUUID()));

        @Override public Type<Journal> type() { return ID; }
    }

    public record Answer(int action, int packed, UUID session) implements CustomPacketPayload {
        public static final int OPEN = 0, ROUTE = 1, LANGUAGE = 2, MAP = 3, COPY = 4;
        public static final Type<Answer> ID = new Type<>(id("ferry_adventure_answer_v2"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Answer> CODEC = StreamCodec.of((out, value) -> {
            out.writeByte(value.action);
            out.writeVarInt(value.packed);
            out.writeUUID(value.session);
        }, in -> new Answer(in.readUnsignedByte(), in.readVarInt(), in.readUUID()));

        public Answer {
            if (action < OPEN || action > COPY || packed < 0 || packed > 4095)
                throw new IllegalArgumentException("Invalid ferry journal answer");
        }

        public Answer(int action, int packed) { this(action, packed, new UUID(0, 0)); }

        @Override public Type<Answer> type() { return ID; }
    }

    private static Identifier id(String path) { return Identifier.fromNamespaceAndPath("village-quest", path); }
}
