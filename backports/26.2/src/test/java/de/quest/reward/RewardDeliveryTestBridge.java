package de.quest.reward;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

import java.util.function.IntConsumer;
import de.quest.data.QuestState;
import de.quest.kingdom.KingdomMarketTransferService;
import de.quest.shrine.OrdinaryDeliveryInventory;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

public final class RewardDeliveryTestBridge implements AutoCloseable {
    private final org.mockito.MockedStatic<KingdomMarketTransferService> market = mockStatic(KingdomMarketTransferService.class);
    private final org.mockito.MockedStatic<OrdinaryDeliveryInventory> ordinary = mockStatic(OrdinaryDeliveryInventory.class);
    private final org.mockito.MockedStatic<RewardItemDelivery> delivery = mockStatic(RewardItemDelivery.class, CALLS_REAL_METHODS);

    public RewardDeliveryTestBridge(ServerLevel world, ServerPlayer player, QuestState quests) {
        ordinary.when(() -> OrdinaryDeliveryInventory.recover(player)).thenReturn(true);
        var storage = new RewardItemDelivery.Storage() {
            private CompoundTag proof;
            public CompoundTag proof() { return proof; }
            public void proof(CompoundTag value) { proof = value; }
            public boolean saveQuests() { return true; }
            public boolean savePlayer() { return true; }
        };
        delivery.when(() -> RewardItemDelivery.deliver(eq(player), eq(quests), anyInt(), anyInt(), any(IntConsumer.class))).thenAnswer(call ->
                RewardItemDelivery.deliver(quests.getPlayerData(player.getUUID()).vanillaRewards(), player.getUUID(),
                        player.getInventory(), world.registryAccess(), player.getInventory()::add, storage,
                        call.getArgument(4),call.getArgument(2),call.getArgument(3)));
    }

    @Override public void close() {
        delivery.close();
        ordinary.close();
        market.close();
    }
}
