package de.quest.ferry;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Rotation;
import org.junit.jupiter.api.Test;

final class FerryExpeditionsTest {
    @Test void castlePlacementsKeepTheTemplateRevisionFromTheirSavedLayout() {
        var origin = new BlockPos(20, 64, -35);
        var templates = java.util.List.of("royal_castle_unreleased_41", "royal_castle_unreleased_42",
                "royal_castle_unreleased_47", "royal_castle","royal_castle_terraced");
        assertEquals(templates.size() - 1, FerryExpeditions.Layout.CURRENT_CASTLE_REVISION);
        for (var rotation : Rotation.values()) {
            for (int revision = 0; revision < templates.size(); revision++) {
                var layout = new FerryExpeditions.Layout(origin, origin, rotation, revision);
                var saved = FerryExpeditions.Layout.read(layout.write());
                assertEquals(layout, saved);
                String template = FerryPlacement.authoredTemplate(FerryExpeditions.Stop.CASTLE, saved);
                assertEquals("forgotten_kingdom/" + templates.get(revision), template);
                assertNotNull(getClass().getResource("/data/village-quest/structure/" + template + ".nbt"));
            }
        }
        var future = new FerryExpeditions.Layout(origin, origin, Rotation.NONE).write();
        future.putInt("castleRevision", FerryExpeditions.Layout.CURRENT_CASTLE_REVISION + 1);
        assertNull(FerryExpeditions.Layout.read(future));
    }
    private static final BlockPos VILLAGE = new BlockPos(-231, 71, 90);
    private static final FerryExpeditions.Layout CROSSING = new FerryExpeditions.Layout(
            new BlockPos(-860, 64, 92), new BlockPos(-850, 61, 125), Rotation.CLOCKWISE_90);

    @org.junit.jupiter.api.BeforeAll static void loadRegistries() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @Test void repeatedAcceptanceAndRestartKeepTheSameCrossingReservation() {
        var state = new FerryExpeditions();
        long key = state.open(VILLAGE);
        assertFalse(state.requestVault(key));
        assertTrue(state.reserve(key, FerryExpeditions.Stop.CROSSING, 4, CROSSING));
        assertEquals(key, state.open(VILLAGE));
        assertFalse(state.reserve(key, FerryExpeditions.Stop.CROSSING, 5, CROSSING));

        var reload = FerryExpeditions.read(state.write());
        assertEquals(key, reload.open(VILLAGE));
        assertEquals(CROSSING, reload.route(key).crossing().layout());
        assertEquals(4, reload.route(key).crossing().cursor());
        assertTrue(reload.beginPlacement(key, FerryExpeditions.Stop.CROSSING, CROSSING, 126));
        assertTrue(reload.complete(key, FerryExpeditions.Stop.CROSSING, CROSSING));
        assertFalse(reload.beginPlacement(key, FerryExpeditions.Stop.CROSSING, CROSSING, 126));
        assertTrue(reload.requestVault(key));
        assertFalse(reload.requestVault(key));
    }

    @Test void aWriteReservationCanOnlyBeCompletedAtItsExactLocation() {
        var state = new FerryExpeditions();
        long key = state.open(VILLAGE);
        assertTrue(state.reserve(key, FerryExpeditions.Stop.CROSSING, 3, CROSSING));
        assertTrue(state.beginPlacement(key, FerryExpeditions.Stop.CROSSING, CROSSING, 893));
        var reload = FerryExpeditions.read(state.write());
        assertEquals(893L, reload.route(key).crossing().baseline());

        var otherSite = new FerryExpeditions.Layout(CROSSING.origin().east(), CROSSING.companion(), CROSSING.rotation());
        assertFalse(reload.reject(key, FerryExpeditions.Stop.CROSSING, CROSSING));
        assertFalse(reload.complete(key, FerryExpeditions.Stop.CROSSING, otherSite));
        assertNull(reload.route(key).crossing().destination());
        assertTrue(reload.complete(key, FerryExpeditions.Stop.CROSSING, CROSSING));
        assertEquals(CROSSING.origin(), reload.route(key).crossing().destination());
    }

    @Test void queuedSearchesRotateAndResumeBeyondSixteenCandidatesWithoutAnotherRequest() {
        var state=new FerryExpeditions();
        var first=new FerrySearches.Key(state.open(VILLAGE),FerryExpeditions.Stop.CROSSING);
        var second=new FerrySearches.Key(state.open(VILLAGE.east(600)),FerryExpeditions.Stop.CROSSING);
        var subscriber=java.util.UUID.randomUUID();
        assertTrue(state.searches.offer(first,subscriber,FerrySearches.Contact.ODRAN));
        assertFalse(state.searches.offer(first,subscriber,FerrySearches.Contact.INNKEEPER));
        assertTrue(state.searches.offer(second,java.util.UUID.randomUUID(),FerrySearches.Contact.INNKEEPER));
        for(int tick=0;tick<36;tick++) {
            var next=state.searches.next();
            assertEquals(tick%2==0?first:second,next);
            int cursor=state.route(next.route()).at(next.stop()).cursor();
            assertTrue(state.advanceSearch(next.route(),next.stop(),cursor+1));
            state.searches.yield(next);
            if(tick==19) state=FerryExpeditions.read(state.write());
        }
        assertEquals(18,state.route(first.route()).at(first.stop()).cursor());
        assertTrue(state.reserve(first.route(),first.stop(),19,CROSSING));
        assertTrue(state.beginPlacement(first.route(),first.stop(),CROSSING,42));
        state=FerryExpeditions.read(state.write());
        assertTrue(state.complete(first.route(),first.stop(),CROSSING));
        assertFalse(state.complete(first.route(),first.stop(),CROSSING));
        state.searches.finish(first);
        assertEquals(second,state.searches.next());
        state=FerryExpeditions.read(state.write());
        assertEquals(java.util.List.of(first),state.searches.waiting(subscriber));
        assertEquals(FerrySearches.Contact.ODRAN,state.searches.take(first,subscriber));
        state=FerryExpeditions.read(state.write());
        assertNull(state.searches.take(first,subscriber));
    }

    @Test void exhaustionCanOnlyContinueBeyondTheSavedCursorAndAbandonKeepsOtherSubscribers() {
        var state=new FerryExpeditions();
        var key=new FerrySearches.Key(state.open(VILLAGE),FerryExpeditions.Stop.CROSSING);
        var first=java.util.UUID.randomUUID(); var second=java.util.UUID.randomUUID();
        assertTrue(state.searches.offer(key,first,FerrySearches.Contact.ODRAN));
        assertTrue(state.searches.offer(key,second,FerrySearches.Contact.INNKEEPER));
        assertNotNull(state.searches.take(key,first));
        assertEquals(java.util.Set.of(second),state.searches.listeners(key).keySet());
        assertTrue(state.advanceSearch(key.route(),key.stop(),FerryPlacement.MAX_CANDIDATES));
        assertTrue(state.route(key.route()).at(key.stop()).exhausted());
        assertFalse(state.reserve(key.route(),key.stop(),FerryPlacement.MAX_CANDIDATES+1,CROSSING));
        state.searches.finish(key);
        assertNull(state.searches.next());
        assertTrue(state.widenSearch(key.route(),key.stop()));
        assertFalse(state.widenSearch(key.route(),key.stop()));
        assertEquals(FerryPlacement.MAX_CANDIDATES,state.route(key.route()).at(key.stop()).cursor());
        assertTrue(state.reserve(key.route(),key.stop(),FerryPlacement.MAX_CANDIDATES+1,CROSSING));
    }

    @Test void batchesExpandToTerminalAndOneDifferentSurveyKeepsTheOriginalRoute() {
        var state=new FerryExpeditions();
        long route=state.open(VILLAGE);
        var stop=FerryExpeditions.Stop.CROSSING;
        var key=new FerrySearches.Key(route,stop);
        var player=java.util.UUID.randomUUID();
        assertTrue(state.searches.offer(key,player,FerrySearches.Contact.ODRAN));
        for (int limit=FerryPlacement.MAX_CANDIDATES;;limit+=FerryPlacement.MAX_CANDIDATES) {
            assertTrue(state.advanceSearch(route,stop,limit));
            state.searches.defer(key,80);
            state=FerryExpeditions.read(state.write());
            assertNull(state.searches.next(79));
            assertEquals(key,state.searches.next(80));
            assertEquals(java.util.List.of(key),state.searches.waiting(player));
            if (limit==FerryPlacement.SEARCH_LIMIT) break;
            assertTrue(state.widenSearch(route,stop));
        }
        assertFalse(state.widenSearch(route,stop));
        assertFalse(state.relocateSearch(route,stop,VILLAGE.east(60)));
        var distant=VILLAGE.east(2_000);
        assertTrue(state.relocateSearch(route,stop,distant));
        state=FerryExpeditions.read(state.write());
        assertEquals(VILLAGE,state.route(route).village());
        assertEquals(distant,state.route(route).centre(stop));
        assertEquals(0,state.route(route).at(stop).cursor());
    }

    @Test void anOversubscribedQueueKeepsTheRequestAndPromotesItAfterReload() {
        var state=new FerryExpeditions();
        var player=java.util.UUID.randomUUID();
        var keys=new java.util.ArrayList<FerrySearches.Key>();
        for (int i=0;i<65;i++) {
            var key=new FerrySearches.Key(state.open(VILLAGE.east(i*50)),FerryExpeditions.Stop.CROSSING);
            keys.add(key);
            assertTrue(state.searches.offer(key,player,FerrySearches.Contact.ODRAN));
        }
        var last=keys.getLast();
        assertTrue(state.searches.queued(last));
        assertTrue(state.searches.markHeld(last,player));
        state=FerryExpeditions.read(state.write());
        assertFalse(state.searches.markHeld(last,player));
        assertTrue(state.searches.queued(last));
        state.searches.finish(keys.getFirst());
        assertTrue(state.searches.active(last));
        assertFalse(state.searches.queued(last));
        assertEquals(FerrySearches.Contact.ODRAN,state.searches.listeners(last).get(player));
    }

    @Test void theSecondVaultSearchCannotGrantAnotherStashOnTheSameRoute() {
        var state=new FerryExpeditions();
        var key=state.open(VILLAGE);
        var crossing=FerryExpeditions.Stop.CROSSING;
        var vault=FerryExpeditions.Stop.VAULT;
        assertTrue(state.reserve(key,crossing,1,CROSSING));
        assertTrue(state.beginPlacement(key,crossing,CROSSING,21));
        assertTrue(state.complete(key,crossing,CROSSING));
        assertTrue(state.requestVault(key));
        var newVault=new FerryExpeditions.Layout(CROSSING.origin().east(400),CROSSING.companion().east(400),Rotation.NONE,0,0,
                FerryExpeditions.Layout.EARTHWORK_STRUCTURE_REVISION);
        assertTrue(state.reserve(key,vault,1,newVault));
        assertTrue(state.beginPlacement(key,vault,newVault,22));
        assertTrue(state.complete(key,vault,newVault));
        assertTrue(state.replaceLostSite(key,vault,newVault));
        assertTrue(FerryExpeditions.read(state.write()).retiredVaultStash(key));
    }

    @Test void anOfflineListenerAtTheLegacyExhaustionLimitResumesBeyondTheSavedCursor() {
        var state=new FerryExpeditions();
        long route=state.open(VILLAGE);
        var stop=FerryExpeditions.Stop.CROSSING;
        var key=new FerrySearches.Key(route,stop);
        var waiting=java.util.UUID.randomUUID();
        assertTrue(state.searches.offer(key,waiting,FerrySearches.Contact.ODRAN));
        for (int limit=FerryPlacement.MAX_CANDIDATES;;limit+=FerryPlacement.MAX_CANDIDATES) {
            assertTrue(state.advanceSearch(route,stop,limit));
            if (limit==FerryPlacement.RECOVERY_LIMIT) break;
            assertTrue(state.widenSearch(route,stop));
        }
        state.searches.finish(key);
        assertNull(state.searches.next());
        var loaded=FerryExpeditions.read(state.write());
        assertEquals(key,loaded.searches.next());
        assertEquals(java.util.Map.of(waiting,FerrySearches.Contact.ODRAN),loaded.searches.listeners(key));
        assertEquals(FerryPlacement.RECOVERY_LIMIT,loaded.route(route).at(stop).cursor());
        assertTrue(loaded.widenSearch(route,stop));
        assertEquals(FerryPlacement.RECOVERY_LIMIT,loaded.route(route).at(stop).cursor());
    }

    @Test void outerSurveysKeepCastleTiersAndNeverRepeatAnEarlierRing() {
        int span=FerryPlacement.RECOVERY_LIMIT;
        var stop=FerryExpeditions.Stop.CASTLE;
        var seen=new java.util.HashSet<BlockPos>();
        for (int region=0;region<4;region++) {
            var current=new java.util.HashSet<BlockPos>();
            for (int i=0;i<span;i++) {
                var point=FerryTerrain.candidate(VILLAGE,stop,region*span+i);
                assertFalse(seen.contains(point));
                current.add(point);
            }
            seen.addAll(current);
            assertTrue(FerryTerrain.preferredCastleBiome(region*span,0));
            assertFalse(FerryTerrain.preferredCastleBiome(region*span,2));
        }
    }

    @Test void castlesNeedDryReliefBeyondTheBuildFootprint() {
        assertFalse(FerryTerrain.castleLandscape(VILLAGE,70,2,p -> new FerryTrialStructure.Surface(70,false,false)));
        assertFalse(FerryTerrain.castleLandscape(VILLAGE,82,1,p -> new FerryTrialStructure.Surface(62,true,true)));
        assertTrue(FerryTerrain.castleLandscape(VILLAGE,84,1,p ->
                new FerryTrialStructure.Surface(p.getX()<VILLAGE.getX()?68:101,false,false)));
    }

    @Test void castleFallbackTiersDoNotAdmitJungle() {
        int batch=FerryPlacement.MAX_CANDIDATES;
        assertTrue(FerryTerrain.preferredCastleBiome(0,0));
        assertFalse(FerryTerrain.preferredCastleBiome(batch-1,1));
        assertTrue(FerryTerrain.preferredCastleBiome(batch,1));
        assertEquals(FerryTerrain.candidate(VILLAGE,FerryExpeditions.Stop.CASTLE,0),
                FerryTerrain.candidate(VILLAGE,FerryExpeditions.Stop.CASTLE,batch*2));
        assertNotEquals(FerryTerrain.candidate(VILLAGE,FerryExpeditions.Stop.CASTLE,0),
                FerryTerrain.candidate(VILLAGE,FerryExpeditions.Stop.CASTLE,batch*3));
        assertFalse(FerryTerrain.preferredCastleBiome(batch,2));
        assertTrue(FerryTerrain.preferredCastleBiome(batch*2,2));
        assertFalse(FerryTerrain.preferredCastleBiome(FerryPlacement.RECOVERY_LIMIT,3));
    }

    @Test void theCrossingNeedsTwoBanksAndDryBuildingFootprints() {
        var dry = new FerryTrialStructure.Surface(64, false, false);
        var river = new FerryTrialStructure.Surface(63, true, true);
        assertNull(FerryTerrain.crossing(BlockPos.ZERO, point -> dry, -64, 320));
        assertNull(FerryTerrain.crossing(BlockPos.ZERO, point -> river, -64, 320));
        var site = FerryTerrain.crossing(BlockPos.ZERO,
                point -> point.getX() >= 0 && point.getX() < 24 ? river : dry, -64, 320);
        assertNotNull(site);
        assertEquals(64, site.origin().getY());
        assertEquals(60, site.companion().getY());
    }

    @Test void aLostReadySiteCanBeReplacedWithoutDiscardingTheOtherStopOrReusingTheOldMap() {
        var state = new FerryExpeditions();
        long key = state.open(VILLAGE);
        var crossing = FerryExpeditions.Stop.CROSSING;
        var vault = FerryExpeditions.Stop.VAULT;
        assertTrue(state.reserve(key, crossing, 4, CROSSING));
        assertTrue(state.beginPlacement(key, crossing, CROSSING, 17));
        assertTrue(state.complete(key, crossing, CROSSING));
        assertTrue(state.requestVault(key));
        var oldVault = state.route(key).vault();
        String oldMap = FerryWizard.mapKey(key, crossing, CROSSING);
        var replacement = new FerryExpeditions.Layout(CROSSING.origin().east(400), CROSSING.companion().east(400), CROSSING.rotation());
        assertFalse(state.replaceLostSite(key, crossing, replacement));
        assertTrue(state.replaceLostSite(key, crossing, CROSSING));
        assertFalse(state.replaceLostSite(key, crossing, CROSSING));

        var reload = FerryExpeditions.read(state.write());
        assertEquals(oldVault, reload.route(key).vault());
        assertEquals(4, reload.route(key).crossing().cursor());
        assertNull(reload.route(key).crossing().destination());
        assertTrue(reload.reserve(key, crossing, 5, replacement));
        assertTrue(reload.beginPlacement(key, crossing, replacement, 18));
        assertTrue(reload.complete(key, crossing, replacement));
        assertNotEquals(oldMap, FerryWizard.mapKey(key, crossing, replacement));
        assertFalse(reload.replaceLostSite(key, crossing, CROSSING));
    }

    @Test void anUnloadedChunkOrASurvivingStructuralWitnessCannotRetireASite() {
        var points = java.util.stream.IntStream.range(0, 16)
                .mapToObj(i -> new net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo(
                        BlockPos.ZERO.east(i), null, null)).toList();
        assertFalse(FerryPlacement.allWitnessesLost(points, pos -> pos.getX() < 15, witness -> false));
        assertFalse(FerryPlacement.allWitnessesLost(points, pos -> true, witness -> witness.pos().getX() == 11));
        assertFalse(FerryPlacement.allWitnessesLost(points.subList(0, 8), pos -> true, witness -> false));
        assertTrue(FerryPlacement.allWitnessesLost(points, pos -> true, witness -> false));
    }

    @Test void aFallenRuneRequiresFacingTheOriginalSideWithinPersonalReach() {
        var centre = new net.minecraft.world.phys.Vec3(0, 0, 0);
        var eye = new net.minecraft.world.phys.Vec3(0, 0, -2);
        var south = new net.minecraft.world.phys.Vec3(0, 0, 1);
        var north = net.minecraft.core.Direction.NORTH;
        assertTrue(FerryRuneAdventure.canReadTrace(eye, centre, north, south, 3));
        assertFalse(FerryRuneAdventure.canReadTrace(eye, centre, north, south, 1.9));
        assertFalse(FerryRuneAdventure.canReadTrace(eye, centre, north, south.reverse(), 3));
        assertFalse(FerryRuneAdventure.canReadTrace(eye.reverse(), centre, north, south.reverse(), 3));
    }
}
