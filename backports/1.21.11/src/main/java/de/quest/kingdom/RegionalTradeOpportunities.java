package de.quest.kingdom;

import de.quest.caravan.KingdomRouteConnections;
import de.quest.caravan.KingdomRouteConnections.Connection;
import de.quest.caravan.TradeContractType;
import de.quest.caravan.TradeGuildService;
import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.shrine.VillageBondType;
import de.quest.shrine.VillageRequestType;
import de.quest.village.LivingVillageNetworkState;
import de.quest.village.LivingVillageNetworkState.VillageSnapshot;
import de.quest.village.VillageLifeState;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

/** Bounded read-only trade advice for the listener's own direct routes and actual stock. */
final class RegionalTradeOpportunities {
    record Stock(Item item, int remaining, int lot) {}
    record Opportunity(Connection route, VillageSnapshot need, Stock stock, TradeContractType freight) {}
    private static final Comparator<Opportunity> BY_NEED = Comparator.comparingInt((Opportunity option) -> option.need.support())
            .thenComparing(option -> option.route.id());

    private RegionalTradeOpportunities() {}

    static Component atStorehouse(ServerLevel world, ServerPlayer actor, LivingKingdomsState state, QuestState quests,
                                  List<Connection> routes, UUID home) {
        if (routes.isEmpty()) return null;
        var server = world.getServer();
        var network = LivingVillageNetworkState.get(server);
        int rank = TradeGuildService.guildRank(world, actor.getUUID());
        var options = new ArrayList<Opportunity>();
        List<Stock> goods = null;
        for (var route : routes) {
            if (!route.active() || !route.home().equals(home)) continue;
            var demand = KingdomMarketDemandService.snapshot(state, quests, network, actor.getUUID(), route.destination());
            if (demand == null || demand.support() >= 40) continue;
            if (goods == null) goods = MarketDayEncounters.saleStock(world, actor, state, home);
            var option = opportunity(actor.getUUID(), home, route, demand, goods, rank);
            if (option != null) options.add(option);
        }
        if (options.isEmpty()) return null;
        options.sort(BY_NEED);
        var text = Component.empty();
        for (var option : options.subList(0, Math.min(2, options.size()))) {
            var town = state.village(option.route.destination()).orElseThrow();
            if (!text.getSiblings().isEmpty()) text.append(" ");
            text.append(line(town.name(), option));
        }
        return text;
    }

    static Component atMarket(ServerLevel world, ServerPlayer actor, LivingKingdomsState state, UUID host, List<Stock> stock) {
        if (stock.isEmpty()) return null;
        var server = world.getServer();
        var quests = QuestState.get(server);
        var data = quests.getPlayerData(actor.getUUID());
        if (data.getTradeRouteInt("route_count") <= 0) return null;
        var life = VillageLifeState.get(server);
        var network = LivingVillageNetworkState.get(server);
        int rank = TradeGuildService.guildRank(world, actor.getUUID());
        var best = bestAtMarket(actor.getUUID(), host, KingdomRouteConnections.read(state, life, actor.getUUID(), data),
                target -> KingdomMarketDemandService.snapshot(state, quests, network, actor.getUUID(), target), stock, rank);
        return best == null ? null : line(state.village(best.route.destination()).orElseThrow().name(), best);
    }

    static Opportunity bestAtMarket(UUID actor, UUID host, List<Connection> routes,
                                    java.util.function.Function<UUID, VillageSnapshot> demand, List<Stock> stock, int rank) {
        return routes.stream().filter(r -> r.active() && r.owner().equals(actor) && r.home().equals(host))
                .map(r -> opportunity(actor, host, r, demand.apply(r.destination()), stock, rank))
                .filter(option -> option != null && option.stock != null)
                .min(BY_NEED).orElse(null);
    }

    static Opportunity opportunity(UUID actor, UUID home, Connection route, VillageSnapshot demand, List<Stock> stock, int rank) {
        if (!route.active() || !route.owner().equals(actor) || !route.home().equals(home) || demand == null || demand.support() >= 40)
            return null;
        TradeContractType freight = RegionalSupplyStory.freightType(demand.need(), rank);
        var match = stock.stream().filter(s -> s.remaining > 0 && s.lot > 0 && demand.need().matches(s.item))
                .findFirst().orElse(null);
        return new Opportunity(route, demand, match, freight);
    }

    private static Component line(String village, Opportunity option) {
        VillageBondType identity = option.need.type();
        var text = Component.translatable("message.village-quest.trade_opportunity.need",
                village, identity.label(), option.need.need().label());
        if (option.stock != null) {
            var good = option.stock;
            text.append(" ").append(Component.translatable("message.village-quest.trade_opportunity.stock",
                    good.item.getDefaultInstance().getHoverName(), good.lot, good.remaining));
        } else {
            for (var request : VillageRequestType.values()) {
                if (!option.need.need().matches(request)) continue;
                text.append(" ").append(Component.translatable("message.village-quest.trade_opportunity.bring",
                        request.item().getDefaultInstance().getHoverName()));
                break;
            }
        }
        if (option.freight != null) text.append(" ").append(Component.translatable("message.village-quest.trade_opportunity.freight",
                option.freight.title(), option.freight.amount()));
        return text;
    }
}
