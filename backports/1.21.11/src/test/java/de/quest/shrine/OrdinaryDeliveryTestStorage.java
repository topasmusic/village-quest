package de.quest.shrine;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockStatic;

import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.server.level.ServerPlayer;
import org.mockito.MockedStatic;

/** Models the save boundary for callers using mocked players without Fabric attachments. */
public final class OrdinaryDeliveryTestStorage {
    private OrdinaryDeliveryTestStorage() {}

    public static MockedStatic<OrdinaryDeliveryInventory> forPlayer(ServerPlayer player) {
        var store = mockStatic(OrdinaryDeliveryInventory.class);
        UUID[] pending = new UUID[1];
        store.when(() -> OrdinaryDeliveryInventory.recover(player)).thenAnswer(call -> pending[0] == null);
        store.when(() -> OrdinaryDeliveryInventory.begin(eq(player), any(UUID.class), any(BooleanSupplier.class)))
                .thenAnswer(call -> {
                    if (pending[0] != null) return OrdinaryDeliveryInventory.Result.HELD;
                    if (!call.getArgument(2, BooleanSupplier.class).getAsBoolean())
                        return OrdinaryDeliveryInventory.Result.MISSING;
                    pending[0] = call.getArgument(1, UUID.class);
                    return OrdinaryDeliveryInventory.Result.READY;
                });
        store.when(() -> OrdinaryDeliveryInventory.commit(eq(player), any(UUID.class))).thenAnswer(call -> {
            if (!call.getArgument(1, UUID.class).equals(pending[0])) return false;
            pending[0] = null;
            return true;
        });
        return store;
    }
}
