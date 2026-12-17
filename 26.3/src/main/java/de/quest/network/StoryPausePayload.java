package de.quest.network;

import de.quest.quest.story.StoryArcType;
import de.quest.quest.story.StoryLane;
import java.util.Locale;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record StoryPausePayload(String questId, int chapter, boolean pause) implements CustomPacketPayload {
    private static final int FIRST = 96, LIMIT = 128;
    public static final Type<StoryPausePayload> ID = new Type<>(Identifier.parse("village-quest:story_pause"));
    public static final StreamCodec<RegistryFriendlyByteBuf, StoryPausePayload> CODEC = StreamCodec.of(
            (out, request) -> {
                out.writeUtf(request.questId, 64);
                out.writeVarInt(request.chapter);
                out.writeBoolean(request.pause);
            }, in -> new StoryPausePayload(in.readUtf(64), in.readVarInt(), in.readBoolean()));

    public static int action(int chapter, boolean paused) {
        return FIRST + chapter * 2 + (paused ? 1 : 0);
    }

    public static boolean isAction(int action) {
        return action >= FIRST && action < LIMIT;
    }

    public static StoryPausePayload fromAction(String questId, int action) {
        boolean requestPause = (action - FIRST) % 2 == 0;
        return new StoryPausePayload(questId, (action - FIRST) / 2, requestPause);
    }

    public StoryArcType arc() {
        int delimiter = questId.lastIndexOf(':');
        if (delimiter < 0) return null;
        var arc = StoryArcType.fromId(questId.substring(delimiter + 1));
        if (arc == null) return null;
        return questId.equals("story:" + StoryLane.forArc(arc).name().toLowerCase(Locale.ROOT) + ":" + arc.id())
                ? arc : null;
    }

    @Override public Type<StoryPausePayload> type() { return ID; }
}
