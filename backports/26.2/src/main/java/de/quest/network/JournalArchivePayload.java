package de.quest.network;

import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record JournalArchivePayload(boolean append,List<Entry> entries) implements CustomPacketPayload {
    public static final int PAGE_SIZE=256;
    public static final Type<JournalArchivePayload> ID = new Type<>(
            Identifier.fromNamespaceAndPath("village-quest","journal_archive_v3"));
    public static final StreamCodec<RegistryFriendlyByteBuf,JournalArchivePayload> CODEC=StreamCodec.composite(
            ByteBufCodecs.BOOL,JournalArchivePayload::append,Entry.CODEC.apply(ByteBufCodecs.list(PAGE_SIZE)),
            JournalArchivePayload::entries,JournalArchivePayload::new);

    public JournalArchivePayload(List<Entry> entries) { this(false,entries); }
    public JournalArchivePayload {
        entries=List.copyOf(entries);
        if (entries.size()>PAGE_SIZE || append && entries.isEmpty()) throw new IllegalArgumentException("Invalid archive page");
    }
    @Override public Type<JournalArchivePayload> type() { return ID; }

    public record Entry(String id,Component title,int completions) {
        public Entry(String id,Component title) { this(id,title,0); }
        public Entry {
            if (completions<0) throw new IllegalArgumentException("Negative completion count");
        }
        private static final StreamCodec<RegistryFriendlyByteBuf,Entry> CODEC=StreamCodec.composite(
                ByteBufCodecs.stringUtf8(160),Entry::id,ComponentSerialization.TRUSTED_STREAM_CODEC,Entry::title,
                ByteBufCodecs.VAR_INT,Entry::completions,Entry::new);
    }
}
