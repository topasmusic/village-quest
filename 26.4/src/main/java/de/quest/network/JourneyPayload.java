package de.quest.network;

import io.netty.buffer.Unpooled;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** A bounded journal view with stable milestone identities and optional journal links. */
public record JourneyPayload(List<Node> nodes) implements CustomPacketPayload {
    public static final int MAX_NODES = 92;
    static final int MAX_COMPONENT_BYTES = 3072;
    static final int MAX_ID_LENGTH = 160;
    public static final String ARCHIVE = "archive/";
    public static final Type<JourneyPayload> ID = new Type<>(
            Identifier.fromNamespaceAndPath("village-quest", "journal_journey_v2"));
    public static final StreamCodec<RegistryFriendlyByteBuf, JourneyPayload> CODEC =
            StreamCodec.composite(Node.CODEC.apply(ByteBufCodecs.list(MAX_NODES)), JourneyPayload::nodes, JourneyPayload::new);

    public JourneyPayload {
        nodes = List.copyOf(nodes);
        if (nodes.size() > MAX_NODES) throw new IllegalArgumentException("Too many Journey nodes");
        var identities = new HashSet<String>();
        for (Node node : nodes) {
            if (!node.id().isEmpty() && !identities.add(node.id()))
                throw new IllegalArgumentException("Duplicate Journey identity: " + node.id());
        }
    }

    @Override public Type<JourneyPayload> type() { return ID; }

    public enum Path {
        VILLAGE, EXPLORER, KINGDOM, GUILD, LEGEND
    }

    public enum Status {
        UNKNOWN, LOCKED, AVAILABLE, ACTIVE, PAUSED, COMPLETED, READY
    }

    private static final StreamCodec<RegistryFriendlyByteBuf, byte[]> COMPONENT_BYTES =
            ByteBufCodecs.byteArray(MAX_COMPONENT_BYTES).cast();

    private static void encodeComponent(RegistryFriendlyByteBuf out, Component component) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(128, MAX_COMPONENT_BYTES), out.registries(), out.ids());
        try {
            ComponentSerialization.TRUSTED_STREAM_CODEC.encode(buffer, component);
            byte[] data = new byte[buffer.readableBytes()];
            buffer.readBytes(data);
            COMPONENT_BYTES.encode(out, data);
        } finally {
            buffer.release();
        }
    }

    private static Component decodeComponent(RegistryFriendlyByteBuf in) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(COMPONENT_BYTES.decode(in)), in.registries(), in.ids());
        try {
            var component = ComponentSerialization.TRUSTED_STREAM_CODEC.decode(buffer);
            if (buffer.isReadable()) throw new IllegalArgumentException("Invalid Journey component framing");
            return component;
        } finally {
            buffer.release();
        }
    }

    public record Node(Path path, Status status, Component title, Component hint, String questId, int journalAction,
                       String id, boolean repeatable, Component requirements) {
        private static final StreamCodec<RegistryFriendlyByteBuf, Node> CODEC = StreamCodec.of((out, node) -> {
            out.writeEnum(node.path);
            out.writeEnum(node.status);
            encodeComponent(out, node.title);
            encodeComponent(out, node.hint);
            out.writeUtf(node.questId, MAX_ID_LENGTH);
            out.writeVarInt(node.journalAction);
            out.writeUtf(node.id, MAX_ID_LENGTH);
            out.writeBoolean(node.repeatable);
            encodeComponent(out, node.requirements);
        }, in -> new Node(in.readEnum(Path.class), in.readEnum(Status.class),
                decodeComponent(in), decodeComponent(in), in.readUtf(MAX_ID_LENGTH), in.readVarInt(),
                in.readUtf(MAX_ID_LENGTH), in.readBoolean(), decodeComponent(in)));

        public Node {
            Objects.requireNonNull(path);
            Objects.requireNonNull(status);
            Objects.requireNonNull(title);
            Objects.requireNonNull(hint);
            Objects.requireNonNull(requirements);
            if (id.length() > MAX_ID_LENGTH || questId.length() > MAX_ID_LENGTH)
                throw new IllegalArgumentException("Journey identity is too long");
        }

        public Node(Path path, Status status, Component title, Component hint, String questId, int journalAction) {
            this(path, status, title, hint, questId, journalAction, "", false, Component.empty());
        }

        public Node(Path path, Status status, Component title, Component hint) {
            this(path, status, title, hint, "", -1);
        }

        public Node identified(String id) {
            return new Node(path, status, title, hint, questId, journalAction, id, repeatable, requirements);
        }

        public Node recurring() {
            return new Node(path, status, title, hint, questId, journalAction, id, true, requirements);
        }

        public Node link(String questId, int action) {
            return new Node(path, status, title, hint, questId, action, id, repeatable, requirements);
        }

        public Node withRequirements(Component detail) {
            return new Node(path, status, title, hint, questId, journalAction, id, repeatable, detail);
        }

        public Node archived(String archiveId) {
            return link(ARCHIVE + archiveId, -1);
        }
    }
}
