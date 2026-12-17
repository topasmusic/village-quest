package de.quest.archive;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.mojang.authlib.GameProfile;
import de.quest.data.QuestState;
import de.quest.kingdom.KingdomStoryProgress;
import de.quest.registry.ModItems;
import de.quest.reward.VanillaRewardService;
import java.util.UUID;
import net.minecraft.SharedConstants;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.Test;

final class ArchivePaidReissueTest {
    @org.junit.jupiter.api.BeforeAll static void bootstrapItemComponents() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var rod = Items.BLAZE_ROD;
        try {
            rod.components();
        } catch (NullPointerException unboundComponents) {
            rod.builtInRegistryHolder().bindComponents(DataComponentMap.builder()
                    .set(DataComponents.MAX_STACK_SIZE, 64).build());
        }
    }

    @Test void hammerReplacementRequiresPriorDeliveryAndRevokesTheOriginal() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var type=GuildArchiveService.ArchiveItem.MASTER_BUILDER_HAMMER;
        var reward=de.quest.reward.StoryReward.MASTER_BUILDER_HAMMER;
        var item=Items.BLAZE_ROD;
        var oldComponents=item.components();
        item.builtInRegistryHolder().bindComponents(DataComponentMap.builder()
                .set(DataComponents.MAX_STACK_SIZE,1).set(DataComponents.ITEM_NAME,Component.literal("Hammer")).build());
        var world=mock(ServerLevel.class);
        var server=mock(MinecraftServer.class);
        var player=mock(ServerPlayer.class);
        var actor=UUID.randomUUID();
        var original=new net.minecraft.world.item.ItemStack(item);
        when(world.getServer()).thenReturn(server);
        when(world.registryAccess()).thenReturn(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
        when(server.isSameThread()).thenReturn(true);
        when(player.level()).thenReturn(world);
        when(player.getUUID()).thenReturn(actor);
        when(player.getGameProfile()).thenReturn(new GameProfile(actor,"Tester"));
        when(player.getInventory()).thenReturn(mock(Inventory.class));
        var quests=QuestState.TYPE.codec().parse(NbtOps.INSTANCE,new CompoundTag()).getOrThrow();
        var state=quests.getPlayerData(actor);
        String request=GuildArchiveService.ENTRY_PREFIX+type.id();
        try (var states=mockStatic(QuestState.class); var items=mockStatic(ModItems.class);
             var recovery=mockStatic(de.quest.shrine.OrdinaryDeliveryInventory.class);
             var rewards=mockStatic(de.quest.reward.StoryRewardService.class)) {
            states.when(()->QuestState.get(server)).thenReturn(quests);
            items.when(()->ModItems.storyReward(reward)).thenReturn(item);
            assertFalse(GuildArchiveService.handleEntryAction(world,player,request));
            assertTrue(VanillaRewardService.queuedItems(world,player).isEmpty());
            rewards.when(()->de.quest.reward.StoryRewardService.received(player,reward)).thenReturn(true);
            rewards.when(()->de.quest.reward.StoryRewardService.ownsOriginalHammer(player,original)).thenReturn(true);
            assertTrue(GuildArchiveService.isValidOwnedStack(world,player,original,type));
            assertFalse(GuildArchiveService.handleEntryAction(world,player,request));
            assertTrue(GuildArchiveService.handleEntryAction(world,player,request));
            var replacement=VanillaRewardService.queuedItems(world,player).getFirst();
            assertTrue(GuildArchiveService.isIssuedTo(world,actor,replacement,type));
            assertFalse(GuildArchiveService.isValidOwnedStack(world,player,original,type));
            assertFalse(GuildArchiveService.handleEntryAction(world,player,request));
            assertEquals(1,state.getTradeRouteInt("archive.reissues.master_builder_hammer"));
        } finally {
            item.builtInRegistryHolder().bindComponents(oldComponents);
            VanillaRewardService.clearPersonalSession(actor);
            GuildArchiveService.resetTransientState();
        }
    }

    @Test void confirmedPaymentAndRegisteredReplacementReloadTogetherWithFullInventory() throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var originalComponents=Items.BLAZE_ROD.components();
        Items.BLAZE_ROD.builtInRegistryHolder().bindComponents(DataComponentMap.builder()
                .set(DataComponents.MAX_STACK_SIZE, 1)
                .set(DataComponents.ITEM_NAME, Component.literal("Village Check")).build());
        var previous = ModItems.VILLAGE_CHECK;
        ModItems.VILLAGE_CHECK = Items.BLAZE_ROD;
        var actor = UUID.randomUUID();
        var world = mock(ServerLevel.class);
        var server = mock(MinecraftServer.class);
        var player = mock(ServerPlayer.class);
        when(world.getServer()).thenReturn(server);
        when(world.registryAccess()).thenReturn(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
        when(server.isSameThread()).thenReturn(true);
        when(player.level()).thenReturn(world);
        when(player.getUUID()).thenReturn(actor);
        when(player.getGameProfile()).thenReturn(new GameProfile(actor, "Tester"));
        var inventory = mock(Inventory.class);
        when(player.getInventory()).thenReturn(inventory);
        var menu = net.minecraft.world.entity.player.Player.class.getField("inventoryMenu");
        menu.setAccessible(true);
        menu.set(player, mock(net.minecraft.world.inventory.InventoryMenu.class));
        var quests = QuestState.TYPE.codec().parse(NbtOps.INSTANCE, new CompoundTag()).getOrThrow();
        var data = quests.getPlayerData(actor);
        data.setCurrencyBalance(10000);
        data.setMilestoneFlag(KingdomStoryProgress.CHECK_EARNED, true);
        data.setTradeRouteInt("archive.gen.village_check", 3);
        data.setTradeRouteInt("archive.reissues.village_check", 1);
        String entry = GuildArchiveService.ENTRY_PREFIX + "village_check";
        try {
            try (var states = mockStatic(QuestState.class);
                 var recovery = mockStatic(de.quest.shrine.OrdinaryDeliveryInventory.class)) {
                states.when(() -> QuestState.get(server)).thenReturn(quests);
                recovery.when(() -> de.quest.shrine.OrdinaryDeliveryInventory.blocksInventoryMutation(player)).thenReturn(true);
                assertFalse(GuildArchiveService.handleEntryAction(world, player, entry));
                assertEquals(10000,data.getCurrencyBalance());
                assertEquals(3,data.getTradeRouteInt("archive.gen.village_check"));
                assertTrue(VanillaRewardService.queuedItems(world,player).isEmpty());
                recovery.when(() -> de.quest.shrine.OrdinaryDeliveryInventory.blocksInventoryMutation(player)).thenReturn(false);
                assertFalse(GuildArchiveService.handleEntryAction(world, player, entry));
                assertTrue(GuildArchiveService.handleEntryAction(world, player, entry));
                assertFalse(GuildArchiveService.handleEntryAction(world, player, entry));
            }
            assertEquals(9996, data.getCurrencyBalance());
            var saved = QuestState.TYPE.codec().encodeStart(NbtOps.INSTANCE, quests).getOrThrow();
            var reloaded = QuestState.TYPE.codec().parse(NbtOps.INSTANCE, saved).getOrThrow();
            var restored = reloaded.getPlayerData(actor);
            assertEquals(data.getCurrencyBalance(), restored.getCurrencyBalance());
            assertEquals(4, restored.getTradeRouteInt("archive.gen.village_check"));
            assertEquals(2, restored.getTradeRouteInt("archive.reissues.village_check"));
            assertEquals(1, restored.getTradeRouteInt("archive.next_day.village_check"));
            try (var states = mockStatic(QuestState.class)) {
                states.when(() -> QuestState.get(server)).thenReturn(reloaded);
                var goods = VanillaRewardService.queuedItems(world, player);
                assertEquals(1, goods.size());
                assertTrue(GuildArchiveService.isIssuedTo(world, actor, goods.getFirst(), GuildArchiveService.ArchiveItem.VILLAGE_CHECK));
            }
            verify(inventory, never()).add(any());
        } finally {
            VanillaRewardService.clearPersonalSession(actor);
            GuildArchiveService.resetTransientState();
            ModItems.VILLAGE_CHECK = previous;
            Items.BLAZE_ROD.builtInRegistryHolder().bindComponents(originalComponents);
        }
    }

    @Test void threeHandsCanReissueTheCrackedCoreAfterTheLegacyFlagWasLost() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var item = Items.BLAZE_ROD;
        var components = item.components();
        item.builtInRegistryHolder().bindComponents(DataComponentMap.builder().set(DataComponents.MAX_STACK_SIZE, 64).build());
        var previous = ModItems.CRACKED_SHRINE_CORE;
        ModItems.CRACKED_SHRINE_CORE = item;
        var owner = UUID.randomUUID();
        var world = mock(ServerLevel.class);
        var server = mock(MinecraftServer.class);
        var player = mock(ServerPlayer.class);
        when(world.getServer()).thenReturn(server);
        when(world.registryAccess()).thenReturn(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
        when(player.level()).thenReturn(world);
        when(player.getUUID()).thenReturn(owner);
        when(player.getInventory()).thenReturn(mock(Inventory.class));
        var quests = QuestState.TYPE.codec().parse(NbtOps.INSTANCE, new CompoundTag()).getOrThrow();
        var data = quests.getPlayerData(owner);
        var arc = de.quest.quest.story.StoryArcType.SHRINES_BETWEEN_ROADS;
        String action = GuildArchiveService.ENTRY_PREFIX + "cracked_shrine_core";
        data.setActiveStoryArc(arc);
        data.setStoryChapterProgress(arc.id(), 1);
        try (var states = mockStatic(QuestState.class); var recovery = mockStatic(de.quest.shrine.OrdinaryDeliveryInventory.class)) {
            states.when(() -> QuestState.get(server)).thenReturn(quests);

            assertFalse(GuildArchiveService.handleEntryAction(world, player, action));
            assertTrue(VanillaRewardService.queuedItems(world, player).isEmpty());

            // .87 cleared the recovery flag, but completed chapters survive in the save.
            data.setStoryChapterProgress(arc.id(), 2);
            assertFalse(GuildArchiveService.handleEntryAction(world, player, action));
            assertTrue(GuildArchiveService.handleEntryAction(world, player, action));
            assertTrue(VanillaRewardService.queuedItems(world, player).getFirst().is(item));
            assertFalse(GuildArchiveService.handleEntryAction(world, player, action));
            assertEquals(1, VanillaRewardService.queuedItems(world, player).size());

            data.setStoryChapterProgress(arc.id(), 3);
            assertFalse(GuildArchiveService.hasCrackedCoreProof(data, 3));
        } finally {
            ModItems.CRACKED_SHRINE_CORE = previous;
            item.builtInRegistryHolder().bindComponents(components);
            VanillaRewardService.clearPersonalSession(owner);
            GuildArchiveService.resetTransientState();
        }
    }

}
