package de.quest.content.daily;

import static de.quest.quest.daily.DailyQuestKeys.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import de.quest.data.QuestState;
import de.quest.quest.daily.DailyQuestService;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

final class WheatHarvestAuditTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        for (var item : java.util.List.of(Items.WHEAT, Items.BREAD)) {
            item.builtInRegistryHolder().bindComponents(net.minecraft.core.component.DataComponentMap.builder()
                    .set(net.minecraft.core.component.DataComponents.MAX_STACK_SIZE, 64)
                    .set(net.minecraft.core.component.DataComponents.ITEM_NAME, Component.translatable(item.getDescriptionId()))
                    .build());
        }
    }

    @Test void earlyCraftsAndSavedStatsAreDistinctFromTheHandInBundle() {
        for (int[] profile : new int[][]{{14, 2, 8}, {42, 6, 24}}) {
            var definition = new WheatHarvestDailyQuest();
            var world = mock(ServerLevel.class);
            var player = mock(ServerPlayer.class);
            var actor = UUID.randomUUID();
            when(player.getUUID()).thenReturn(actor);
            when(player.level()).thenReturn(world);
            var state = new AtomicReference<>(QuestState.TYPE.codec().parse(NbtOps.INSTANCE, new CompoundTag()).getOrThrow());
            var crafted = new AtomicInteger(16);
            var breadInBag = new AtomicInteger(profile[1]);
            try (var daily = mockStatic(DailyQuestService.class)) {
                daily.when(DailyQuestService::wheatHarvestTarget).thenReturn(profile[0]);
                daily.when(DailyQuestService::breadTarget).thenReturn(profile[1]);
                daily.when(DailyQuestService::wheatTarget).thenReturn(profile[2]);
                daily.when(() -> DailyQuestService.getCraftedStat(player, Items.BREAD)).thenAnswer(call -> crafted.get());
                daily.when(() -> DailyQuestService.isTrackingQuest(world, actor, definition.type())).thenReturn(true);
                daily.when(() -> DailyQuestService.getQuestInt(eq(world), eq(actor), anyString()))
                        .thenAnswer(call -> state.get().getPlayerData(actor).getDailyInt(call.getArgument(2)));
                daily.when(() -> DailyQuestService.setQuestInt(eq(world), eq(actor), anyString(), anyInt()))
                        .thenAnswer(call -> { state.get().getPlayerData(actor).setDailyInt(call.getArgument(2), call.getArgument(3)); return null; });
                daily.when(() -> DailyQuestService.addQuestInt(eq(world), eq(actor), anyString(), anyInt()))
                        .thenAnswer(call -> { state.get().getPlayerData(actor).addDailyInt(call.getArgument(2), call.getArgument(3)); return null; });
                daily.when(() -> DailyQuestService.countCompletionItem(world, player, Items.WHEAT)).thenReturn(profile[2]);
                daily.when(() -> DailyQuestService.countCompletionItem(world, player, Items.BREAD)).thenAnswer(call -> breadInBag.get());

                assertArrayEquals(new Object[]{profile[0], profile[1], profile[2]}, contents(definition.offerParagraph2()).getArgs());
                definition.onAccepted(world, player);
                crafted.addAndGet(3);
                definition.onServerTick(world, player);
                assertTrue(contents(definition.claimBlockedMessage(world, player)).getKey().endsWith(".stage.1"));
                crafted.addAndGet(2);
                definition.onTrackedItemPickup(world, player, new ItemStack(Items.WHEAT), profile[0]);
                definition.onServerTick(world, player);
                assertEquals(0, state.get().getPlayerData(actor).getDailyInt(BREAD_PROGRESS));
                assertTrue(contents(definition.claimBlockedMessage(world, player)).getKey().endsWith(".stage.2"));

                var saved = QuestState.TYPE.codec().encodeStart(NbtOps.INSTANCE, state.get()).getOrThrow();
                state.set(QuestState.TYPE.codec().parse(NbtOps.INSTANCE, saved).getOrThrow());
                crafted.addAndGet(profile[1] + 4);
                breadInBag.set(0);
                definition.onServerTick(world, player);
                definition.onServerTick(world, player);
                assertEquals(profile[1], state.get().getPlayerData(actor).getDailyInt(BREAD_PROGRESS));
                assertFalse(definition.isComplete(world, player));
                assertTrue(contents(definition.claimBlockedMessage(world, player)).getKey().startsWith("text.village-quest.turnin_missing."));
                breadInBag.set(profile[1]);
                assertTrue(definition.isComplete(world, player));
                assertNull(definition.claimBlockedMessage(world, player));
                daily.verify(() -> DailyQuestService.recordWheatFunnel(world, player, "harvest"), times(1));
                daily.verify(() -> DailyQuestService.recordWheatFunnel(world, player, "bake"), times(1));
            }
        }
    }

    private static TranslatableContents contents(Component message) {
        return assertInstanceOf(TranslatableContents.class, message.getContents());
    }
}
