package de.quest.data;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import de.quest.caravan.TradeContractRefundLedger;
import de.quest.caravan.TradeContractType;
import de.quest.caravan.TradeGuildService;
import de.quest.reward.RewardDeliveryTestBridge;
import de.quest.reward.VanillaRewardService;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

final class CaravanFreightDeliveryTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
        var components = net.minecraft.core.component.DataComponentMap.builder().set(net.minecraft.core.component.DataComponents.MAX_STACK_SIZE, 64).build();
        Items.STONE.builtInRegistryHolder().bindComponents(components);
        for (var type : TradeContractType.values()) type.item().builtInRegistryHolder().bindComponents(components);
    }
    @Test void aLegacyRefundBecomesOneClaimAndPartialDeliveryKeepsTheRemainder() {
        var server = mock(MinecraftServer.class);
        var world = mock(ServerLevel.class);
        var player = mock(ServerPlayer.class);
        var inventory = mock(Inventory.class);
        var actor = UUID.randomUUID();
        when(world.getServer()).thenReturn(server);
        when(world.registryAccess()).thenReturn(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
        when(player.getUUID()).thenReturn(actor);
        when(player.getInventory()).thenReturn(inventory);
        when(player.isAlive()).thenReturn(true);
        var slots = new SimpleContainer(36);
        for (int slot = 0; slot < slots.getContainerSize(); slot++) slots.setItem(slot, new ItemStack(Items.STONE, 64));
        when(inventory.getContainerSize()).thenReturn(slots.getContainerSize());
        when(inventory.getItem(anyInt())).thenAnswer(call -> slots.getItem(call.getArgument(0)));
        when(inventory.add(any(ItemStack.class))).thenAnswer(call -> {
            var stack = call.getArgument(0, ItemStack.class);
            stack.setCount(slots.addItem(stack).getCount());
            return stack.isEmpty();
        });
        var quests = QuestState.fromNbt(new CompoundTag());
        var data = quests.getPlayerData(actor);
        var cargo = TradeContractType.values()[0].item();
        assertTrue(TradeContractRefundLedger.queue(data, 1, 32));
        try (var lookup = mockStatic(QuestState.class);
             var delivery = new RewardDeliveryTestBridge(world, player, quests)) {
            lookup.when(() -> QuestState.get(server)).thenReturn(quests);
            TradeGuildService.deliverPendingRefund(world, player);
            assertTrue(TradeContractRefundLedger.peek(data).isEmpty());
            assertEquals(32, VanillaRewardService.queuedItems(world, player).getFirst().getCount());
            assertEquals(0, VanillaRewardService.claim(world, player));

            slots.setItem(0, new ItemStack(cargo, 63));
            assertEquals(1, VanillaRewardService.claim(world, player));
            assertEquals(64, slots.getItem(0).getCount());
            assertEquals(31, VanillaRewardService.queuedItems(world, player).getFirst().getCount());

            slots.setItem(1, ItemStack.EMPTY);
            assertEquals(31, VanillaRewardService.claim(world, player));
            assertEquals(31, slots.getItem(1).getCount());
            TradeGuildService.deliverPendingRefund(world, player);
            assertEquals(0, VanillaRewardService.claim(world, player));
            assertTrue(VanillaRewardService.queuedItems(world, player).isEmpty());
        }
    }
}
