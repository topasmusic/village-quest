package de.quest.reward;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import java.util.*;
import de.quest.data.QuestState;
import net.minecraft.SharedConstants;
import net.minecraft.server.*;
import net.minecraft.server.level.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.*;
import net.minecraft.core.component.DataComponents;
import net.minecraft.data.registries.VanillaRegistries;
import net.minecraft.nbt.*;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;
import net.minecraft.world.item.alchemy.*;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.entity.player.Inventory;
import org.junit.jupiter.api.*;

final class RewardDeliveryTest {
    @BeforeAll static void bootstrap() { SharedConstants.tryDetectVersion(); Bootstrap.bootStrap(); }
    @BeforeEach void bindTestComponents() {
        var stackable = net.minecraft.core.component.DataComponentMap.builder().set(DataComponents.MAX_STACK_SIZE,64).build();



    }
    @Test void realPotionAndEnchantmentComponentsRoundtrip() {
        var generated = VanillaRegistries.createLookup();
        // 1.21.11 data-generator holders are not world registry owners. Use a native
        // registry owner for the actual component encode/decode contract, as a world does.
        var enchantments=new MappedRegistry<net.minecraft.world.item.enchantment.Enchantment>(Registries.ENCHANTMENT,com.mojang.serialization.Lifecycle.stable());
        generated.lookupOrThrow(Registries.ENCHANTMENT).listElements().forEach(h -> enchantments.register(h.key(),h.value(),RegistrationInfo.BUILT_IN));
        enchantments.freeze();
        var registries=HolderLookup.Provider.create(java.util.stream.Stream.concat(generated.listRegistries()
                .filter(registry -> !registry.key().equals(Registries.ENCHANTMENT)),java.util.stream.Stream.of(enchantments)));
        var potion = new ItemStack(Items.POTION); potion.set(DataComponents.POTION_CONTENTS,new PotionContents(Potions.LONG_FIRE_RESISTANCE));
        var tool = new ItemStack(Items.DIAMOND_PICKAXE);
        tool.enchant(registries.lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.EFFICIENCY),4);
        tool.enchant(registries.lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.UNBREAKING),3);
        tool.set(DataComponents.CUSTOM_NAME,Component.literal("Frozen reward"));
        for (var stack : List.of(potion,tool)) {
            var tag = RewardItems.encode(registries,List.of(stack)).getFirst(); var loaded = RewardItems.decode(registries,tag);
            assertTrue(ItemStack.isSameItemSameComponents(stack,loaded)); assertEquals(stack.getCount(),loaded.getCount());
        }
    }
    @Test void fixedQuestGoodsAreQueuedTogetherWithinCapacityAndPreserveOwedStacks() throws Exception {
        var server = mock(MinecraftServer.class);
        var world = mock(ServerLevel.class);
        var player = mock(ServerPlayer.class);
        when(world.getServer()).thenReturn(server);
        when(world.registryAccess()).thenReturn(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
        var id = UUID.randomUUID();
        when(player.getUUID()).thenReturn(id);
        var fromNbt = QuestState.class.getDeclaredMethod("fromNbt", CompoundTag.class);
        fromNbt.setAccessible(true);
        var quests = (QuestState) fromNbt.invoke(null, new CompoundTag());
        var state = quests.getPlayerData(id).vanillaRewards();
        try (var lookup = mockStatic(QuestState.class)) {
            lookup.when(() -> QuestState.get(server)).thenReturn(quests);
            var carrots = new ItemStack(Items.GOLDEN_CARROT, 12);
            assertTrue(VanillaRewardService.canQueueQuestGoods(world, player, 2, false));
            assertTrue(VanillaRewardService.queueQuestGoods(world, player, carrots, ItemStack.EMPTY, carrots));
            assertEquals(2, state.pending().size());
            var existing = state.pending();
            var seed = existing.getFirst();
            while (existing.size() < 239) existing.add(seed.copy());
            state.pending(existing);
            assertFalse(VanillaRewardService.canQueueQuestGoods(world, player, 2, false));
            assertFalse(VanillaRewardService.queueQuestGoods(world, player, carrots, carrots));
            assertEquals(existing, state.pending());
        }
    }

    @Test void fullThenPartialInventoryRetainsExactItemsAndDoesNotRedeemTwice() throws Exception {
        var server = mock(MinecraftServer.class); var world = mock(ServerLevel.class); var player = mock(ServerPlayer.class); var inventory = mock(Inventory.class);
        when(world.getServer()).thenReturn(server); when(world.registryAccess()).thenReturn(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
        var id = UUID.randomUUID(); when(player.getUUID()).thenReturn(id); when(player.isAlive()).thenReturn(true); when(player.getInventory()).thenReturn(inventory);
        var method = QuestState.class.getDeclaredMethod("fromNbt",CompoundTag.class); method.setAccessible(true); var state = (QuestState)method.invoke(null,new CompoundTag());
        var potion = new ItemStack(Items.POTION); potion.set(DataComponents.POTION_CONTENTS,new PotionContents(Potions.STRONG_HEALING));
        var carrots = new ItemStack(Items.GOLDEN_CARROT,24); carrots.set(DataComponents.CUSTOM_NAME,Component.literal("Saved supplies"));
        var snapshot = new CompoundTag(); snapshot.put("items",RewardItems.encode(world,List.of(potion,carrots)));
        assertTrue(state.getPlayerData(id).vanillaRewards().accept("weekly","1",snapshot));
        var bag = new net.minecraft.world.SimpleContainer(4);
        when(inventory.getContainerSize()).thenReturn(bag.getContainerSize());
        when(inventory.getItem(anyInt())).thenAnswer(call -> bag.getItem(call.getArgument(0)));
        try (var lookup = mockStatic(QuestState.class); var delivery = new RewardDeliveryTestBridge(world, player, state)) {
            lookup.when(() -> QuestState.get(server)).thenReturn(state);
            VanillaRewardService.complete(world,player,"weekly","1"); var rewards = state.getPlayerData(id).vanillaRewards();
            assertEquals(2,rewards.pending().size());
            VanillaRewardService.complete(world,player,"weekly","1"); assertEquals(2,rewards.pending().size());
            when(inventory.add(any(ItemStack.class))).thenAnswer(call -> { var stack=call.getArgument(0,ItemStack.class); if (stack.is(Items.GOLDEN_CARROT)) { bag.setItem(0, stack.copyWithCount(5)); stack.shrink(5); } return false; });
            assertEquals(5,VanillaRewardService.claim(world,player)); assertEquals(2,rewards.pending().size());
            var remaining = RewardItems.decode(world,rewards.pending().get(1)); assertEquals(19,remaining.getCount()); assertEquals(carrots.get(DataComponents.CUSTOM_NAME),remaining.get(DataComponents.CUSTOM_NAME));
            assertEquals(potion.get(DataComponents.POTION_CONTENTS),RewardItems.decode(world,rewards.pending().getFirst()).get(DataComponents.POTION_CONTENTS));
            doAnswer(call -> { var stack = call.getArgument(0,ItemStack.class);
                stack.setCount(bag.addItem(stack).getCount()); return stack.isEmpty();
            }).when(inventory).add(any(ItemStack.class));
            assertEquals(20,VanillaRewardService.claim(world,player)); assertTrue(rewards.pending().isEmpty()); assertEquals(0,VanillaRewardService.claim(world,player));
        }
    }
}
