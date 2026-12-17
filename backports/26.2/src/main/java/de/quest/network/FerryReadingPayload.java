package de.quest.network;

import de.quest.ferry.FerryEvidence;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** Opens a reading the server has already verified. The client does not submit a discovery. */
public record FerryReadingPayload(String entry) implements CustomPacketPayload {
    public static final Type<FerryReadingPayload> ID =
            new Type<>(Identifier.fromNamespaceAndPath("village-quest", "ferry_reading"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FerryReadingPayload> CODEC =
            StreamCodec.of((buffer, reading) -> buffer.writeUtf(reading.entry, 16),
                    buffer -> new FerryReadingPayload(buffer.readUtf(16)));

    public FerryReadingPayload {
        if (!FerryEvidence.isReading(entry)) throw new IllegalArgumentException("Unknown ferry reading");
    }

    @Override public Type<FerryReadingPayload> type() { return ID; }

    /** A short-lived, position-bound hint sent after the player's look ray has been verified. */
    public record Hint(Identifier dimension, BlockPos position, String entry, boolean fragment) implements CustomPacketPayload {
        public static final Type<Hint> ID = new Type<>(Identifier.fromNamespaceAndPath("village-quest", "ferry_hint"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Hint> CODEC = StreamCodec.of((buffer, hint) -> {
            buffer.writeIdentifier(hint.dimension);
            buffer.writeBlockPos(hint.position);
            buffer.writeUtf(hint.entry, 16);
            buffer.writeBoolean(hint.fragment);
        }, buffer -> new Hint(buffer.readIdentifier(), buffer.readBlockPos(), buffer.readUtf(16), buffer.readBoolean()));

        public Hint {
            if (!FerryEvidence.isReading(entry)) throw new IllegalArgumentException("Unknown ferry hint");
        }

        @Override public Type<Hint> type() { return ID; }
    }
}
