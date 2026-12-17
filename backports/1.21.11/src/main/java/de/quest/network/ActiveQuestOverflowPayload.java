package de.quest.network;

import de.quest.quest.JournalActiveQuest;
import de.quest.quest.TrackerEntry;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

/** Extra pages precede their journal or tracker snapshot on the same ordered connection. */
public record ActiveQuestOverflowPayload(boolean tracker,int offset,List<JournalActiveQuest> quests) implements CustomPacketPayload {
    public static final Type<ActiveQuestOverflowPayload> ID=new Type<>(Identifier.parse("village-quest:active_quest_overflow"));
    public static final StreamCodec<RegistryFriendlyByteBuf,ActiveQuestOverflowPayload> CODEC=StreamCodec.of((out,page)-> {
        out.writeBoolean(page.tracker);
        out.writeVarInt(page.offset);
        JournalActiveQuest.writeList(out,page.quests);
    },in->new ActiveQuestOverflowPayload(in.readBoolean(),in.readVarInt(),JournalActiveQuest.readList(in)));

    public ActiveQuestOverflowPayload {
        quests=JournalActiveQuest.checked(quests);
        if (offset<TrackerEntry.MAX_ENTRIES || offset%TrackerEntry.MAX_ENTRIES!=0 || quests.isEmpty()
                || offset>TrackerEntry.MAX_SNAPSHOT-quests.size()) throw new IllegalArgumentException("Invalid quest page");
    }

    public static List<ActiveQuestOverflowPayload> overflow(boolean tracker,List<JournalActiveQuest> snapshot) {
        var pages=new ArrayList<ActiveQuestOverflowPayload>();
        for(int offset=TrackerEntry.MAX_ENTRIES;offset<snapshot.size();offset+=TrackerEntry.MAX_ENTRIES) {
            int end=Math.min(snapshot.size(),offset+TrackerEntry.MAX_ENTRIES);
            pages.add(new ActiveQuestOverflowPayload(tracker,offset,snapshot.subList(offset,end)));
        }
        return List.copyOf(pages);
    }

    public static void send(ServerPlayer player,boolean tracker,List<JournalActiveQuest> snapshot) {
        for(var page:overflow(tracker,snapshot)) ServerPlayNetworking.send(player,page);
    }

    @Override public Type<ActiveQuestOverflowPayload> type() { return ID; }
}
