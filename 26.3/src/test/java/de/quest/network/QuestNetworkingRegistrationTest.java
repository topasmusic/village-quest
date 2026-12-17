package de.quest.network;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertTrue;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Registration only: no Minecraft client, server, level or world is started. */
final class QuestNetworkingRegistrationTest {
    @BeforeAll static void bootstrap() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @Test void payloadTypesExistBeforeTheirServerReceiversAreRegistered() {
        assertDoesNotThrow(QuestNetworking::register);
        assertTrue(ServerPlayNetworking.getGlobalReceivers().contains(OdranDialogPayload.Action.ID.id()),
                "Odran's action receiver belongs to the network setup after payload registration");
    }
}
