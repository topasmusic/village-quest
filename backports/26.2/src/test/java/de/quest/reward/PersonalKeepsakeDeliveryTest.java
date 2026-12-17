package de.quest.reward;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import de.quest.shrine.OrdinaryDeliveryInventory;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.junit.jupiter.api.Test;

final class PersonalKeepsakeDeliveryTest {
    @Test void cannotRecordAnIssuedKeepsakeBeforeThePlayerSaveAndVerifiesCommit() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var player = mock(ServerPlayer.class);
        var order = new ArrayList<String>();
        UUID[] prepared = new UUID[1];
        try (var storage = mockStatic(OrdinaryDeliveryInventory.class)) {
            storage.when(() -> OrdinaryDeliveryInventory.begin(eq(player), any(UUID.class), any(BooleanSupplier.class)))
                    .thenReturn(OrdinaryDeliveryInventory.Result.MISSING, OrdinaryDeliveryInventory.Result.HELD)
                    .thenAnswer(call -> {
                        prepared[0] = call.getArgument(1);
                        order.add("player save");
                        return OrdinaryDeliveryInventory.Result.READY;
                    });
            storage.when(() -> OrdinaryDeliveryInventory.commit(eq(player), any(UUID.class))).thenAnswer(call -> {
                order.add("quest save");
                assertEquals(prepared[0], call.getArgument(1));
                return false;
            });

            Runnable record = () -> order.add("reward receipt");
            assertEquals(PersonalKeepsakeDelivery.Result.FULL,
                    PersonalKeepsakeDelivery.saveGrant(player, ItemStack.EMPTY, record));
            assertEquals(PersonalKeepsakeDelivery.Result.RECOVERY_REQUIRED,
                    PersonalKeepsakeDelivery.saveGrant(player, ItemStack.EMPTY, record));
            assertTrue(order.isEmpty());
            assertEquals(PersonalKeepsakeDelivery.Result.RECOVERY_REQUIRED,
                    PersonalKeepsakeDelivery.saveGrant(player, ItemStack.EMPTY, record));
            assertEquals(List.of("player save", "reward receipt", "quest save"), order);
        }
    }
}
