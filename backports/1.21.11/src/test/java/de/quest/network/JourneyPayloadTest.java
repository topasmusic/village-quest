package de.quest.network;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.Unpooled;
import java.util.stream.IntStream;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class JourneyPayloadTest {
    @BeforeAll static void bootstrapMinecraft() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @Test void maximumCatalogRoundTripsDistinctIdentitiesAndArchiveLinks() {
        var rows = IntStream.range(0, JourneyPayload.MAX_NODES).mapToObj(index ->
                new JourneyPayload.Node(JourneyPayload.Path.VILLAGE, JourneyPayload.Status.UNKNOWN,
                        Component.translatable("screen.village-quest.journal.journey.unknown"),
                        Component.literal("Hint " + index)).identified("test:" + index)).toList();
        var nodes = new java.util.ArrayList<>(rows);
        nodes.set(0, nodes.getFirst().recurring());
        nodes.set(1, nodes.get(1).archived("quest:old"));
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            var expected = new JourneyPayload(nodes);
            JourneyPayload.CODEC.encode(buffer, expected);
            assertEquals(expected, JourneyPayload.CODEC.decode(buffer));
            assertFalse(buffer.isReadable());
        } finally {
            buffer.release();
        }
        nodes.add(rows.getFirst().identified("test:overflow"));
        assertThrows(IllegalArgumentException.class, () -> new JourneyPayload(nodes));
    }

    @Test void duplicateIdentitiesAndOversizedLinksAreRejected() {
        var row = new JourneyPayload.Node(JourneyPayload.Path.GUILD, JourneyPayload.Status.READY,
                Component.empty(), Component.empty()).identified("commission:roads");
        assertThrows(IllegalArgumentException.class, () -> new JourneyPayload(java.util.List.of(row, row)));
        assertThrows(IllegalArgumentException.class, () -> row.link("a".repeat(161), -1));
    }

    @Test void boundsComponentFrames() {
        var row = new JourneyPayload.Node(JourneyPayload.Path.GUILD, JourneyPayload.Status.LOCKED,
                Component.empty(), Component.literal("a".repeat(JourneyPayload.MAX_COMPONENT_BYTES))).identified("guild:test");
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            assertThrows(IndexOutOfBoundsException.class,
                    () -> JourneyPayload.CODEC.encode(buffer, new JourneyPayload(java.util.List.of(row))));
        } finally {
            buffer.release();
        }
    }

    @Test void changedJourneyWireFormatHasItsOwnChannel() {
        assertTrue(JourneyPayload.ID.id().getPath().endsWith("_v2"));
    }
}
