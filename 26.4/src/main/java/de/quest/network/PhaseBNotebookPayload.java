package de.quest.network;

import de.quest.VillageQuest;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

public record PhaseBNotebookPayload(int journey,Component title,List<Component> notes,List<Component> pieces,
                                     int slots,boolean chart,int feedback, Artwork artwork, UUID session) implements CustomPacketPayload {
    public enum Artwork {
        KINGDOM_INTRO, FORGE, CASTLE, CRYPT, KINGDOM_LEGACY, WATCHTOWER, CARGO, MASTERWORK, REBUILD;
        public String id() { return name().toLowerCase(java.util.Locale.ROOT); }
    }
    public static final Type<PhaseBNotebookPayload> ID = new Type<>(id("discoveries_v2"));
    public static final StreamCodec<RegistryFriendlyByteBuf,PhaseBNotebookPayload> CODEC = StreamCodec.of(
            (out,p) -> {
                out.writeByte(p.journey);ComponentSerialization.TRUSTED_STREAM_CODEC.encode(out,p.title);
                write(out,p.notes);write(out,p.pieces);out.writeByte(p.slots);out.writeBoolean(p.chart);out.writeByte(p.feedback);
                out.writeEnum(p.artwork);
                out.writeUUID(p.session);
            },
            in -> new PhaseBNotebookPayload(in.readUnsignedByte(),ComponentSerialization.TRUSTED_STREAM_CODEC.decode(in),
                    read(in,24),read(in,4),in.readUnsignedByte(),in.readBoolean(),in.readUnsignedByte(),in.readEnum(Artwork.class),in.readUUID()));

    public PhaseBNotebookPayload {
        notes=List.copyOf(notes);pieces=List.copyOf(pieces);
        java.util.Objects.requireNonNull(artwork);
        if(journey<0||journey>3||notes.size()>24||pieces.size()>4||slots<0||slots>pieces.size()||feedback<0||feedback>10)
            throw new IllegalArgumentException("Invalid notebook");
    }

    private static void write(RegistryFriendlyByteBuf out,List<Component> rows) {
        out.writeVarInt(rows.size());
        for(var row:rows) ComponentSerialization.TRUSTED_STREAM_CODEC.encode(out,row);
    }

    private static List<Component> read(RegistryFriendlyByteBuf in,int limit) {
        int count=in.readVarInt();
        if(count<0||count>limit) throw new IllegalArgumentException("Too many notebook notes");
        var rows=new ArrayList<Component>(count);
        for(int i=0;i<count;i++) rows.add(ComponentSerialization.TRUSTED_STREAM_CODEC.decode(in));
        return rows;
    }

    private static Identifier id(String path) { return Identifier.fromNamespaceAndPath(VillageQuest.MOD_ID,path); }
    @Override public Type<PhaseBNotebookPayload> type() { return ID; }

    public record Action(int journey,int operation,List<Integer> order,UUID session) implements CustomPacketPayload {
        public static final int OPEN=0, MAP=1, SOLVE=2, TRACE=3;
        public static final Type<Action> ID = new Type<>(id("discoveries_action_v2"));
        public static final StreamCodec<RegistryFriendlyByteBuf,Action> CODEC = StreamCodec.of(
                (out,p) -> {
                    out.writeByte(p.journey);out.writeByte(p.operation);out.writeByte(p.order.size());
                    for(int n:p.order) out.writeByte(n);
                    out.writeUUID(p.session);
                },
                in -> {
                    int journey=in.readUnsignedByte(),operation=in.readUnsignedByte(),n=in.readUnsignedByte();
                    if(n>4) throw new IllegalArgumentException("Too many choices");
                    var ordered=new ArrayList<Integer>(n);
                    for(int i=0;i<n;i++) ordered.add((int) in.readUnsignedByte());
                    return new Action(journey,operation,ordered,in.readUUID());
                });
        public Action {
            order=List.copyOf(order);
            if(journey<0||journey>3||operation<0||operation>3||order.size()>4
                    ||order.stream().anyMatch(n->n<0||n>3)) throw new IllegalArgumentException("Invalid notebook answer");
        }
        @Override public Type<Action> type() { return ID; }
    }
}
