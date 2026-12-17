package de.quest.kingdom;

import static org.junit.jupiter.api.Assertions.*;

import de.quest.data.PlayerQuestData;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

final class LivingWorldStoriesTest {
    @Test void sameVillageNamesDoNotShareAHomeOrASpecialistIdentity() {
        var state = new LivingKingdomsState();
        var founder = UUID.randomUUID();
        var first = UUID.randomUUID();
        var second = UUID.randomUUID();
        var left = new BlockPos(0, 64, 0);
        var right = left.east(128);
        state.registerCustom(first, founder, de.quest.village.VillageLifeState.VillageKey.overworld(0, 0), left, "Willow").orElseThrow();
        assertFalse(state.hasNamesake(state.village(first).orElseThrow()));
        state.registerCustom(second, founder, de.quest.village.VillageLifeState.VillageKey.overworld(128, 0), right, "Willow").orElseThrow();
        assertTrue(state.hasNamesake(state.village(first).orElseThrow()));
        var tarin = state.people().ensure(first, KingdomPersonRegistry.Role.TARIN, 0).orElseThrow();
        var namesake = state.people().ensure(second, KingdomPersonRegistry.Role.TARIN, 0).orElseThrow();
        assertNotEquals(tarin.id(), namesake.id());
        var reloaded = LivingKingdomsState.fromNbt(LivingKingdomsState.toNbt(state));
        assertEquals(tarin.id(), reloaded.people().staff(first, KingdomPersonRegistry.Role.TARIN).orElseThrow().id());
        assertEquals(namesake.id(), reloaded.people().staff(second, KingdomPersonRegistry.Role.TARIN).orElseThrow().id());
    }

    @Test void theSameProfileInDifferentPlacesHasSeparateProofPerPlayerAndPerson() {
        var one = UUID.randomUUID();
        var two = UUID.randomUUID();
        var actor = new PlayerQuestData();
        var neighbour = new PlayerQuestData();
        assertFalse(LivingWorldStories.prove(actor, one, 20));
        assertTrue(LivingWorldStories.begin(actor, one));
        assertTrue(LivingWorldStories.begin(neighbour, one));
        assertTrue(LivingWorldStories.begin(actor, two));
        assertTrue(LivingWorldStories.prove(actor, one, 40));
        assertFalse(LivingWorldStories.prove(actor, one, 60));
        assertFalse(LivingWorldStories.begin(actor, one));
        assertTrue(LivingWorldStories.prove(actor, two, 60));
        assertTrue(LivingWorldStories.prove(neighbour, one, 80));
    }

    @Test void theThroughWorkplaceUsesAnIndependentDeliverySide() {
        var work = new BlockPos(0, 64, 0);
        var approach = work.west();
        var assist = work.east(2);
        var exit = assist.east();
        var through = new LivingWorldPlaces.Geometry(work, assist, approach, exit, exit);
        var waiting = approach.east();
        var bay = new LivingWorldPlaces.Geometry(work, null, approach, exit, waiting);
        assertEquals(new LivingWorldVillageScenes.PositionPair(work, assist), LivingWorldVillageScenes.positions(through, 1));
        assertEquals(new LivingWorldVillageScenes.PositionPair(approach, exit), LivingWorldVillageScenes.positions(through, 2));
        assertEquals(new LivingWorldVillageScenes.PositionPair(work, waiting), LivingWorldVillageScenes.positions(bay, 1));
        assertEquals(new LivingWorldVillageScenes.PositionPair(exit, waiting), LivingWorldVillageScenes.positions(bay, 3));
        assertEquals(new LivingWorldVillageScenes.PositionPair(exit, work), LivingWorldVillageScenes.positions(bay, 5));
    }

    @Test void theRegularMarketRosterHasAtMostOneSpecialistDayPerFourDays() {
        var market = UUID.randomUUID();
        for (long first = 0; first < 20; first++) {
            long from = first;
            assertEquals(1, java.util.stream.LongStream.range(from, from + 4)
                    .filter(date -> KingdomMarketVisitors.useSpecialist(market, date)).count());
        }
    }

    @Test void aVisitingTarinDoesNotReplaceTradeWithAnUnusableLocalDelivery() {
        var visitor=org.mockito.Mockito.mock(KingdomPersonRegistry.View.class);
        org.mockito.Mockito.when(visitor.visit()).thenReturn(UUID.randomUUID());
        assertFalse(LivingWorldStories.actionableAtStall(null,null,null,visitor));
    }
}
