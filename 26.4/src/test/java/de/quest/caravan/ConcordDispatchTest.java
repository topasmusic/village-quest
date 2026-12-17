package de.quest.caravan;

import static org.junit.jupiter.api.Assertions.*;

import de.quest.kingdom.KingdomProjectSupply.ConcordDemand;
import de.quest.village.VillageNeed;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

final class ConcordDispatchTest {
    @BeforeAll
    static void bootstrap() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
    }

    @Test
    void aMatchingOfferUsesTheDisplayedSlotsAndBindsItsExactCargo() {
        var demand = demand(VillageNeed.FORGE_BUILDING_STOCK);
        var type = TradeContractType.IRON_CONSIGNMENT;
        var line = TradeGuildService.concordDispatch(demand, List.of(TradeContractType.FORGE_FUEL, type), 3, 2, 17);
        var text = assertInstanceOf(TranslatableContents.class, line.getContents());
        assertEquals("message.village-quest.trade_guild.concord_dispatch", text.getKey());
        assertEquals(2, text.getArgs()[0]);
        assertEquals(3, text.getArgs()[1]);
        assertEquals(type.title(), text.getArgs()[4]);
        var token = TradeGuildService.concordToken(demand, type, 17, 2, 3);
        assertEquals("/vq routes contracts concord 2 3 " + token,
                assertInstanceOf(ClickEvent.RunCommand.class, line.getStyle().getClickEvent()).command());
        assertNotEquals(token, TradeGuildService.concordToken(demand, TradeContractType.ROADWORKS, 17, 2, 3));
        assertNotEquals(token, TradeGuildService.concordToken(demand, type, 18, 2, 3));
        assertNotEquals(token, TradeGuildService.concordToken(demand, type, 17, 2, 2));
    }

    @Test
    void theBoardDistinguishesRankGatesFromOffersForOtherGoods() {
        var demand = demand(VillageNeed.GRANARY_PANTRY);
        var offers = List.of(TradeContractType.ROADWORKS, TradeContractType.BAKERS_DELIVERY);
        var locked = TradeGuildService.concordDispatch(demand, offers, 2, 4, 17);
        var competing = TradeGuildService.concordDispatch(demand, offers, 2, 5, 17);
        assertEquals("message.village-quest.trade_guild.concord_rank",
                assertInstanceOf(TranslatableContents.class, locked.getContents()).getKey());
        assertEquals("message.village-quest.trade_guild.concord_other_offers",
                assertInstanceOf(TranslatableContents.class, competing.getContents()).getKey());
        assertNull(locked.getStyle().getClickEvent());
        assertNull(competing.getStyle().getClickEvent());
    }

    private static ConcordDemand demand(VillageNeed need) {
        var route = new KingdomRouteConnections.Connection(UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID(), "active");
        return new ConcordDemand(route, Component.literal("Destination"), need, UUID.randomUUID(), 0, 1);
    }
}
