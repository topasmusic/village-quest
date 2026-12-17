package de.quest.kingdom;

import static org.junit.jupiter.api.Assertions.*;

import de.quest.caravan.KingdomRouteConnections.Connection;
import de.quest.village.LivingVillageNetworkState.VillageSnapshot;
import de.quest.village.VillageCondition;
import de.quest.village.VillageNeed;
import java.util.List;
import java.util.UUID;
import net.minecraft.world.item.Items;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

final class RegionalTradeOpportunitiesTest {
    @Test void marketPicksBestStockedNeedIndependentlyOfRouteOrder() {
        var owner = UUID.randomUUID();
        var home = UUID.randomUUID();
        var wax = List.of(new RegionalTradeOpportunities.Stock(Items.HONEYCOMB, 2, 16));
        var wrongNeed = VillageNeed.FORGE_FUEL_AND_ORE;
        var need = VillageNeed.APIARY_WAX_STOCK;
        var first = new Connection(owner, UUID.randomUUID(), home, UUID.randomUUID(), "active");
        var second = new Connection(owner, UUID.randomUUID(), home, UUID.randomUUID(), "active");
        var third = new Connection(owner, UUID.randomUUID(), home, UUID.randomUUID(), "active");
        var snapshots = java.util.Map.of(first.destination(), demand(wrongNeed, 3),
                second.destination(), demand(need, 32), third.destination(), demand(need, 18));
        assertEquals(third, RegionalTradeOpportunities.bestAtMarket(owner, home, List.of(first, second, third),
                snapshots::get, wax, 1).route());
        assertEquals(third, RegionalTradeOpportunities.bestAtMarket(owner, home, List.of(third, first, second),
                snapshots::get, wax, 1).route());
        assertNull(RegionalTradeOpportunities.bestAtMarket(owner, home, List.of(first, second, third),
                snapshots::get, List.of(new RegionalTradeOpportunities.Stock(Items.HONEYCOMB, 0, 16)), 1));
    }

    @BeforeAll static void bootstrap() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @Test void sameSpecializationCanStillSupplyANeighbor() {
        var owner = UUID.randomUUID();
        var home = UUID.randomUUID();
        var route = new Connection(owner, UUID.randomUUID(), home, UUID.randomUUID(), "active");
        var need = VillageNeed.APIARY_WAX_STOCK;
        var wax = new RegionalTradeOpportunities.Stock(Items.HONEYCOMB, 2, 16);
        var stock = List.of(new RegionalTradeOpportunities.Stock(Items.COAL, 10, 8), wax);
        var result = RegionalTradeOpportunities.opportunity(owner, home, route, demand(need, 22), stock, 1);
        assertEquals(wax, result.stock());
        assertEquals(Items.HONEYCOMB, result.freight().item());
        assertNull(RegionalTradeOpportunities.opportunity(owner, home, route, demand(need, 40), stock, 1));
        assertNull(RegionalTradeOpportunities.opportunity(UUID.randomUUID(), home, route, demand(need, 22), stock, 1));
        assertNull(RegionalTradeOpportunities.opportunity(owner, home,
                new Connection(owner, route.id(), home, route.destination(), "paused"), demand(need, 22), stock, 1));
        assertNull(RegionalTradeOpportunities.opportunity(owner, home, route, demand(need, 22),
                List.of(new RegionalTradeOpportunities.Stock(Items.HONEYCOMB, 0, 16)), 1).stock());
    }

    @Test void everyVillageIdentityHasAtLeastOneNativeFreightChoice() {
        for (var identity : de.quest.shrine.VillageBondType.values()) {
            assertTrue(java.util.Arrays.stream(VillageNeed.values()).filter(n -> n.villageType() == identity)
                    .anyMatch(n -> RegionalSupplyStory.freightType(n, 5) != null), identity.name());
        }
    }

    private static VillageSnapshot demand(VillageNeed need, int support) {
        return new VillageSnapshot(0, 0, 0, need.villageType(), need, support,
                VillageCondition.fromSupport(support), 0, 0, 0, 0, 0, 1);
    }
}
