package de.quest.network;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

public record InnQuestChoicesPayload(Component heading, Component dialogue, Identifier portrait, List<Choice> choices,
                                    boolean conversation, boolean idleOnly, Destination destination, Component identity)
        implements CustomPacketPayload {
    public static final int MAX_CHOICES = 24;
    public static final Identifier NO_PORTRAIT = Identifier.fromNamespaceAndPath("village-quest", "none");
    public static final Type<InnQuestChoicesPayload> ID = new Type<>(
            Identifier.fromNamespaceAndPath("village-quest", "quest_dialog_v6"));
    public static final StreamCodec<RegistryFriendlyByteBuf, InnQuestChoicesPayload> CODEC = StreamCodec.of((out, menu) -> {
        ComponentSerialization.TRUSTED_STREAM_CODEC.encode(out,menu.heading);
        ComponentSerialization.TRUSTED_STREAM_CODEC.encode(out,menu.dialogue);
        out.writeIdentifier(menu.portrait);
        out.writeBoolean(menu.conversation);
        out.writeBoolean(menu.idleOnly);
        out.writeEnum(menu.destination);
        ComponentSerialization.TRUSTED_STREAM_CODEC.encode(out, menu.identity);
        out.writeVarInt(menu.choices.size());
        for (var choice : menu.choices) {
            ComponentSerialization.TRUSTED_STREAM_CODEC.encode(out, choice.label());
            out.writeUtf(choice.command(), 256);
            out.writeBoolean(choice.mapIcon());
            out.writeEnum(choice.kind());
            out.writeVarInt(choice.rewards().size());
            for (var reward : choice.rewards()) ItemStack.STREAM_CODEC.encode(out,reward);
        }
    }, in -> {
        var heading=ComponentSerialization.TRUSTED_STREAM_CODEC.decode(in);
        var dialogue=ComponentSerialization.TRUSTED_STREAM_CODEC.decode(in);
        var portrait=in.readIdentifier();
        boolean conversation=in.readBoolean();
        boolean idleOnly=in.readBoolean();
        Destination destination=in.readEnum(Destination.class);
        var identity = ComponentSerialization.TRUSTED_STREAM_CODEC.decode(in);
        int count = in.readVarInt();
        if (count < 0 || count > MAX_CHOICES || count==0 && !conversation)
            throw new IllegalArgumentException("Invalid inn quest choice count");
        var choices = new ArrayList<Choice>(count);
        for (int i = 0; i < count; i++) {
            var label=ComponentSerialization.TRUSTED_STREAM_CODEC.decode(in);
            var command=in.readUtf(256);
            boolean map=in.readBoolean();
            var kind=in.readEnum(Kind.class);
            int rewardCount=in.readVarInt();
            if (rewardCount<0 || rewardCount>4) throw new IllegalArgumentException("Invalid reward preview count");
            var rewards=new ArrayList<ItemStack>(rewardCount);
            for (int j=0;j<rewardCount;j++) rewards.add(ItemStack.STREAM_CODEC.decode(in));
            choices.add(new Choice(label,command,map,kind,rewards));
        }
        return new InnQuestChoicesPayload(heading,dialogue,portrait,choices,conversation,idleOnly,destination,identity);
    });

    public InnQuestChoicesPayload(Component heading, Component dialogue, Identifier portrait, List<Choice> choices,
                                  boolean conversation, boolean idleOnly, Destination destination) {
        this(heading, dialogue, portrait, choices, conversation, idleOnly, destination, Component.empty());
    }

    public InnQuestChoicesPayload(Component heading, Component dialogue, Identifier portrait, List<Choice> choices,
                                  boolean conversation) {
        this(heading, dialogue, portrait, choices, conversation, false, Destination.NONE);
    }

    public InnQuestChoicesPayload(Component heading, Component dialogue, Identifier portrait, List<Choice> choices) {
        this(heading, dialogue, portrait, choices, false);
    }

    public InnQuestChoicesPayload(List<Choice> choices) {
        this(de.quest.ferry.FerryDiscovery.text("inn_topics"),Component.empty(),NO_PORTRAIT,choices);
    }

    public InnQuestChoicesPayload {
        choices = List.copyOf(choices);
        if (choices.isEmpty() && !conversation || choices.size() > MAX_CHOICES)
            throw new IllegalArgumentException("Invalid inn quest choice count");
    }

    public enum Kind { TURN_IN, NEW, ACTIVE, TRADE, TALK, INFO, LOCKED, NEXT_INFO }
    public enum Destination { NONE, ROUTES, CONTRACTS, MEDIATION, CHARTER, KINGDOM, CARAVANS }

    public record Choice(Component label, String command, boolean mapIcon, Kind kind, List<ItemStack> rewards) {
        public Choice(Component label, String command) { this(label,command,command.endsWith(".vault_map"),Kind.TALK); }
        public Choice(Component label, String command, boolean mapIcon) { this(label,command,mapIcon,Kind.TALK); }
        public Choice(Component label, String command, boolean mapIcon, Kind kind) {
            this(label,command,mapIcon,kind,List.of());
        }
        public Choice {
            if (!command.startsWith("/vq ") || command.length() > 256)
                throw new IllegalArgumentException("Invalid inn quest command");
            rewards=List.copyOf(rewards);
            if(rewards.size()>4 || rewards.stream().anyMatch(ItemStack::isEmpty))
                throw new IllegalArgumentException("Invalid reward preview");
        }

        public Component title() {
            return grouped() ? label.plainCopy() : label;
        }

        public Component action() {
            return grouped() ? label.getSiblings().get(1) : Component.empty();
        }

        public Component requirement() {
            return label.getStyle().getHoverEvent() instanceof HoverEvent.ShowText requirement
                    ? requirement.value() : Component.empty();
        }

        private boolean grouped() {
            var parts = label.getSiblings();
            return parts.size() == 2 && " · ".equals(parts.getFirst().getString());
        }
    }

    public record Select(java.util.UUID token, int index) implements CustomPacketPayload {
        public static final Type<Select> ID = new Type<>(Identifier.parse("village-quest:quest_dialog_select"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Select> CODEC = StreamCodec.of((out,choice) -> {
            out.writeUUID(choice.token());
            out.writeByte(choice.index());
        }, in -> new Select(in.readUUID(),in.readUnsignedByte()));

        public Select {
            if (index < 0 || index >= MAX_CHOICES) throw new IllegalArgumentException("Invalid dialogue choice");
        }

        @Override public Type<Select> type() { return ID; }
    }

    @Override public Type<InnQuestChoicesPayload> type() { return ID; }
}
