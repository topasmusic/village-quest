package de.quest.kingdom;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import de.quest.caravan.KingdomRouteConnections;
import de.quest.content.block.GuildNoticePostBlock;
import de.quest.shrine.VillageBondType;
import de.quest.village.GuildCornerLandmarkState;
import de.quest.village.LivingVillageNetworkState.VillageSnapshot;
import de.quest.village.VillageCondition;
import de.quest.village.VillageLifeState;
import de.quest.village.VillageNeed;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

final class LocalStoriesTest {
    @BeforeAll static void bootstrap() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @Test void matchingFreightMustIncreaseTheSameVillagesSupportBeforeItCanCloseTheStory() {
        var data = new de.quest.data.PlayerQuestData();
        var route = new KingdomRouteConnections.Connection(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "active");
        var story = new RegionalRoadStory.Case(route.id(), route.home(), route.destination(),
                VillageNeed.GRANARY_PANTRY, 0, RegionalRoadStory.Stage.OPEN);
        RegionalRoadStory.save(data, story);
        var before = supply(10, 1);
        var observed = new RegionalRoadStory.Freight(route, before);
        assertFalse(RegionalRoadStory.delivered(data, route, before, observed));
        var replacement = new KingdomRouteConnections.Connection(route.owner(), UUID.randomUUID(), route.home(), route.destination(), "active");
        assertFalse(RegionalRoadStory.delivered(data, replacement, supply(30, 2), observed));
        assertTrue(RegionalRoadStory.delivered(data, route, supply(30, 2), observed));
        assertEquals(RegionalRoadStory.Stage.FREIGHT, RegionalRoadStory.read(data).stage());
        assertFalse(RegionalRoadStory.delivered(data, route, supply(30, 2), observed));
    }

    @Test void theFirsthandReportCanBeReturnedAtTheOriginWithoutMakingAFreightReceipt() {
        var state = KingdomMarketPlacesTest.state(0);
        var target = UUID.randomUUID();
        state.registerCustom(target, UUID.randomUUID(), VillageLifeState.VillageKey.overworld(128, 0),
                new BlockPos(128, 64, 0), "Downstream").orElseThrow();
        try (var f = new WorldRemembersAdapterTest.Fixture(state);
             var network = mockStatic(de.quest.village.LivingVillageNetworkState.class, CALLS_REAL_METHODS)) {
            var person = f.body(KingdomPersonRegistry.Role.STOREKEEPER);
            var blank = de.quest.village.LivingVillageNetworkState.TYPE.constructor().get();
            network.when(() -> de.quest.village.LivingVillageNetworkState.get(f.server)).thenReturn(blank);
            var leader = f.state.people().ensure(target, KingdomPersonRegistry.Role.LEADER, 0).orElseThrow();
            var data = f.quests.getPlayerData(f.actor.getUUID());
            var story = new RegionalRoadStory.Case(UUID.randomUUID(), person.village(), target,
                    VillageNeed.GRANARY_PANTRY, 0, RegionalRoadStory.Stage.OPEN);
            RegionalRoadStory.save(data, story);
            var report = RegionalRoadStory.talk(f.world, f.actor, f.state, f.quests, data, leader);
            assertEquals(RegionalRoadStory.Stage.REPORT, report.next().stage());
            RegionalRoadStory.save(data, report.next());
            var done = RegionalRoadStory.talk(f.world, f.actor, f.state, f.quests, data, person);
            assertEquals(RegionalRoadStory.Stage.DONE_REPORT, done.next().stage());
            assertEquals(0, f.state.relations().latestReceipt(person.village(), target, f.actor.getUUID()));
        }
    }

    @Test void onlyADeliberateReadFromTheGeneratedBoardFrontAddsEvidence() {
        var state = KingdomMarketPlacesTest.state(0);
        var pos = new BlockPos(80, 64, 80);
        var key = VillageLifeState.VillageKey.overworld(80, 80);
        var village = state.registerGenerated(key, pos, "Wayside").orElseThrow().id();
        try (var f = new WorldRemembersAdapterTest.Fixture(state);
             var saved = mockStatic(GuildCornerLandmarkState.class, CALLS_REAL_METHODS)) {
            var landmarks = GuildCornerLandmarkState.TYPE.constructor().get();
            var landmark = GuildCornerLandmarkState.VillageKey.overworld(80, 80);
            landmarks.reserve(landmark, pos, GuildCornerLandmarkState.CornerFacing.NORTH, GuildCornerLandmarkState.CornerStyle.GENERIC,
                    new GuildCornerLandmarkState.Footprint(79, 63, 79, 81, 66, 81));
            assertTrue(landmarks.markGenerated(landmark));
            saved.when(() -> GuildCornerLandmarkState.get(f.server)).thenReturn(landmarks);
            var data = f.quests.getPlayerData(f.actor.getUUID());
            NoticePostStory.save(data, new NoticePostStory.Case(village, null, false, false));
            var block = mock(BlockState.class);
            when(block.getBlock()).thenReturn(mock(GuildNoticePostBlock.class));
            when(block.getValue(GuildNoticePostBlock.FACING)).thenReturn(Direction.NORTH);
            when(f.world.getBlockState(pos)).thenReturn(block);
            when(f.actor.getX()).thenReturn(80.5);
            when(f.actor.getZ()).thenReturn(82d);
            when(f.actor.getEyePosition()).thenReturn(new Vec3(80.5, 65.5, 78));
            when(f.actor.getLookAngle()).thenReturn(new Vec3(0, 0, 1));
            var point = Vec3.atCenterOf(pos);
            when(f.world.clip(any())).thenReturn(BlockHitResult.miss(point, Direction.NORTH, pos));
            NoticePostStory.readBoard(f.world, f.actor, pos);
            assertNull(NoticePostStory.read(data).observed());
            when(f.actor.getZ()).thenReturn(78d);
            NoticePostStory.readBoard(f.world, f.actor, pos);
            assertNull(NoticePostStory.read(data).observed());
            when(f.world.clip(any())).thenReturn(new BlockHitResult(point, Direction.NORTH, pos, false));
            NoticePostStory.readBoard(f.world, f.actor, pos);
            assertEquals(Direction.NORTH, NoticePostStory.read(data).observed());
            verify(f.actor, times(1)).sendSystemMessage(any(net.minecraft.network.chat.Component.class));
        }
    }

    @Test void aRemovedOriginalRemainsInTheJournalAndTheInnkeeperExplainsThePause() {
        var state = KingdomMarketPlacesTest.state(0);
        var pos = new BlockPos(80, 64, 80);
        var village = state.registerGenerated(VillageLifeState.VillageKey.overworld(80, 80), pos, "Wayside").orElseThrow().id();
        try (var f = new WorldRemembersAdapterTest.Fixture(state);
             var saved = mockStatic(GuildCornerLandmarkState.class, CALLS_REAL_METHODS)) {
            var landmarks = GuildCornerLandmarkState.TYPE.constructor().get();
            var landmark = GuildCornerLandmarkState.VillageKey.overworld(80, 80);
            landmarks.reserve(landmark, pos, GuildCornerLandmarkState.CornerFacing.NORTH, GuildCornerLandmarkState.CornerStyle.GENERIC,
                    new GuildCornerLandmarkState.Footprint(79, 63, 79, 81, 66, 81));
            assertTrue(landmarks.markGenerated(landmark));
            saved.when(() -> GuildCornerLandmarkState.get(f.server)).thenReturn(landmarks);
            var innkeeper = state.people().ensure(village, KingdomPersonRegistry.Role.INNKEEPER, 0).orElseThrow();
            var data = f.quests.getPlayerData(f.actor.getUUID());
            var opened = new NoticePostStory.Case(village, null, false, false);
            NoticePostStory.save(data, opened);
            landmarks.markRemovedByPlayer(landmark.dimension(), pos);
            assertEquals(NoticePostStory.t("paused_inn"), NoticePostStory.journal(f.world, f.actor)
                    .getFirst().entry().shortObjective());
            var talk = NoticePostStory.talk(f.world, state, data, innkeeper);
            assertEquals(NoticePostStory.t("paused_site"), talk.line());
            assertNull(talk.next());
            assertEquals(opened, NoticePostStory.read(data));
        }
    }

    @Test void aMissingRoadDestinationLeavesAnExplicitPauseAndRetainsAnEarnedReport() {
        try (var f = new WorldRemembersAdapterTest.Fixture();
             var life = mockStatic(VillageLifeState.class, CALLS_REAL_METHODS)) {
            var settlementLife = VillageLifeState.TYPE.constructor().get();
            life.when(() -> VillageLifeState.get(f.server)).thenReturn(settlementLife);
            var storekeeper = f.body(KingdomPersonRegistry.Role.STOREKEEPER);
            var data = f.quests.getPlayerData(f.actor.getUUID());
            var opened = new RegionalRoadStory.Case(UUID.randomUUID(), storekeeper.village(), UUID.randomUUID(),
                    VillageNeed.GRANARY_PANTRY, 0, RegionalRoadStory.Stage.OPEN);
            RegionalRoadStory.save(data, opened);
            assertEquals(RegionalRoadStory.t("paused_target"), RegionalRoadStory.journal(f.world, f.actor)
                    .getFirst().entry().shortObjective());
            var paused = RegionalRoadStory.talk(f.world, f.actor, f.state, f.quests, data, storekeeper);
            assertEquals(RegionalRoadStory.t("paused_target"), paused.line());
            assertNull(paused.next());
            assertEquals(opened, RegionalRoadStory.read(data));

            var heard = opened.stage(RegionalRoadStory.Stage.REPORT);
            RegionalRoadStory.save(data, heard);
            var returning = RegionalRoadStory.talk(f.world, f.actor, f.state, f.quests, data, storekeeper);
            assertEquals(RegionalRoadStory.Stage.DONE_REPORT, returning.next().stage());
        }
    }

    private static VillageSnapshot supply(int support, int revision) {
        return new VillageSnapshot(0, 4, 5, VillageBondType.GRANARY, VillageNeed.GRANARY_PANTRY, support,
                VillageCondition.fromSupport(support), 0, 0, 1, 0, 0, revision);
    }
}
