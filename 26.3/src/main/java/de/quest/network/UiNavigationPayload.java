package de.quest.network;

import de.quest.VillageQuest;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Correlates a UI transition without changing the existing view payloads. */
public final class UiNavigationPayload {
    private UiNavigationPayload() {}

    public enum Target {
        JOURNAL, JOURNAL_QUESTS, SETTINGS, PROSPERITY, CARAVAN_MAP, CARAVAN_ROUTE, CARAVAN_RENAME, PLANNING_MAP, QUEST_MASTER,
        JOURNAL_DETAIL, WORKSHOP, HALL_PLAN, HALL_COLLECTION, HALL_RESTORATION,
        HALL_MOVE, HALL_VISITORS, HALL_DRAFT_RESUME, HALL_DRAFT_CLEAR, HALL_ATTACH, HALL_SITE_ACTION,
        HALL_EXPANSION, HALL_EXPANSION_CONFIRM, HALL_PLACEMENT_CONFIRM,
        BOARD_TRUST, BOARD_DISPATCH, BOARD_STORY, TRUST_DISPATCH, QUESTMASTER_TRUST, CHRONICLE_PAGE, COUNCIL, DIALOG
    }

    public record Open(UUID requestId, Target target, int selection, BlockPos position, String context)
            implements CustomPacketPayload {
        public static final Type<Open> ID = new Type<>(Identifier.fromNamespaceAndPath(VillageQuest.MOD_ID, "ui_open"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Open> CODEC = StreamCodec.of(
                (out, value) -> {
                    out.writeUUID(value.requestId());
                    out.writeEnum(value.target());
                    out.writeVarInt(value.selection());
                    out.writeBlockPos(value.position());
                    out.writeUtf(value.context(), 96);
                },
                in -> new Open(in.readUUID(), in.readEnum(Target.class), in.readVarInt(), in.readBlockPos(), in.readUtf(96)));

        @Override public Type<Open> type() { return ID; }
    }

    public record Reply(UUID requestId, boolean begin, boolean close, Component feedback) implements CustomPacketPayload {
        public static final Type<Reply> ID = new Type<>(Identifier.fromNamespaceAndPath(VillageQuest.MOD_ID, "ui_reply_v2"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Reply> CODEC = StreamCodec.of(
                (out, value) -> {
                    out.writeUUID(value.requestId());
                    out.writeBoolean(value.begin());
                    out.writeBoolean(value.close());
                    ComponentSerialization.TRUSTED_STREAM_CODEC.encode(out, value.feedback());
                },
                in -> new Reply(in.readUUID(), in.readBoolean(), in.readBoolean(),
                        ComponentSerialization.TRUSTED_STREAM_CODEC.decode(in)));

        public Reply(UUID requestId, boolean begin) {
            this(requestId, begin, false, Component.empty());
        }

        @Override public Type<Reply> type() { return ID; }
    }
}
