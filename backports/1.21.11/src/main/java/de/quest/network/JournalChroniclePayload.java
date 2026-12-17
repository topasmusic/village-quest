package de.quest.network;

import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record JournalChroniclePayload(int page, int pages, int total, List<Component> entries)
        implements CustomPacketPayload {
    public static final Type<JournalChroniclePayload> ID = new Type<>(
            Identifier.parse("village-quest:journal_chronicle"));
    public static final int PAGE_SIZE = 12;

    public static final StreamCodec<RegistryFriendlyByteBuf, JournalChroniclePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, JournalChroniclePayload::page,
            ByteBufCodecs.VAR_INT, JournalChroniclePayload::pages,
            ByteBufCodecs.VAR_INT, JournalChroniclePayload::total,
            ComponentSerialization.TRUSTED_STREAM_CODEC.apply(ByteBufCodecs.list(PAGE_SIZE)),
            JournalChroniclePayload::entries, JournalChroniclePayload::new);

    @Override public Type<JournalChroniclePayload> type() { return ID; }
}
