package de.quest.network;

import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record OdranDialogPayload(UUID session, int state) implements CustomPacketPayload {
    public static final int QUESTION = 0, WRONG = 1, REWARD = 2, PENDING = 3;
    public static final Type<OdranDialogPayload> ID = new Type<>(
            Identifier.fromNamespaceAndPath("village-quest", "odran_dialog"));
    public static final StreamCodec<RegistryFriendlyByteBuf, OdranDialogPayload> CODEC = StreamCodec.of((out, view) -> {
        out.writeUUID(view.session());
        out.writeByte(view.state());
    }, in -> new OdranDialogPayload(in.readUUID(), in.readUnsignedByte()));

    public OdranDialogPayload {
        if (state < QUESTION || state > PENDING) throw new IllegalArgumentException("Unknown Odran dialog state");
    }

    @Override public Type<OdranDialogPayload> type() { return ID; }

    public record Action(UUID session, int choice) implements CustomPacketPayload {
        public static final int REPEAT = 3, CLOSE = 4;
        public static final Type<Action> ID = new Type<>(
                Identifier.fromNamespaceAndPath("village-quest", "odran_dialog_action"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Action> CODEC = StreamCodec.of((out, action) -> {
            out.writeUUID(action.session());
            out.writeByte(action.choice());
        }, in -> new Action(in.readUUID(), in.readUnsignedByte()));

        public Action {
            if (choice < 0 || choice > CLOSE) throw new IllegalArgumentException("Unknown Odran dialog action");
        }

        @Override public Type<Action> type() { return ID; }
    }
}
