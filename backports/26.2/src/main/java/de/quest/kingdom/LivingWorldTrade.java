package de.quest.kingdom;

import de.quest.caravan.KingdomRouteConnections;
import de.quest.caravan.TradeGuildService;
import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.entity.KingdomNpcEntity;
import de.quest.village.LivingVillageNetworkState;
import de.quest.village.VillageLifeState;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.UUID;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;

/** Tarin's regional follow-through points to a regular contract and observes its real supply change. */
public final class LivingWorldTrade {
    private static final String KEY = "kingdoms.living_world_trade.";
    record Offer(KingdomRouteConnections.Connection route, LivingVillageNetworkState.VillageSnapshot need) {}
    public record Freight(UUID person, UUID route, LivingVillageNetworkState.VillageSnapshot before) {}

    private LivingWorldTrade() {}

    static void offer(ServerLevel world, ServerPlayer player, KingdomNpcEntity npc, KingdomPersonRegistry.View person) {
        if (person.visit() != null) return;
        var data = QuestState.get(world.getServer()).getPlayerData(player.getUUID());
        var id = person.id();
        if (!data.getTradeRouteString(KEY + id + ".delivered").isEmpty()
                && data.getTradeRouteString(KEY + id + ".focus").isEmpty()) {
            player.sendSystemMessage(LivingWorldStories.text("tarin.regional_return")
                    .append(LivingWorldStories.action(npc, "focus", "tarin_focus")), false);
        }
        if (!data.getTradeRouteString(KEY + id + ".delivered").isEmpty()) return;
        var opportunity = select(world, player.getUUID(), data, person.village(), null);
        if (opportunity == null) return;
        var state = LivingKingdomsState.get(world.getServer());
        String village = state.village(opportunity.route.destination()).orElseThrow().name();
        Component link = LivingWorldStories.text("tarin.regional_offer", village, opportunity.need.need().label())
                .withStyle(style -> style.withColor(0x78B8CC).withClickEvent(new ClickEvent.RunCommand(
                        "/vq local_story " + npc.getUUID() + " lw2_trade_" + opportunity.route.id() + "_" + token(opportunity))));
        player.sendSystemMessage(link, false);
    }

    static boolean choose(ServerLevel world, ServerPlayer player, KingdomPersonRegistry.View person, String source) {
        if (person.role() != KingdomPersonRegistry.Role.TARIN || person.visit() != null) return false;
        var quests = QuestState.get(world.getServer());
        var data = quests.getPlayerData(player.getUUID());
        if (!LivingWorldStories.completed(data, person.id()) || !data.getTradeRouteString(KEY + person.id() + ".delivered").isEmpty()) return false;
        var fields = source.split("_", -1);
        if (fields.length != 2) return false;
        UUID id;
        try { id = UUID.fromString(fields[0]); }
        catch (IllegalArgumentException invalid) { return false; }
        var offer = select(world, player.getUUID(), data, person.village(), id);
        if (offer == null || !token(offer).toString().equals(fields[1]))
            return LivingWorldStories.tell(player, "tarin.regional_unavailable");
        data.setTradeRouteString(KEY + person.id() + ".route", id.toString());
        data.setTradeRouteString(KEY + person.id() + ".need", needKey(offer.need));
        quests.setDirty();
        player.sendSystemMessage(LivingWorldStories.text("tarin.regional_chosen").withStyle(style ->
                style.withClickEvent(new ClickEvent.RunCommand("/vq routes guild"))), false);
        return true;
    }

    static boolean focus(ServerLevel world, ServerPlayer actor, KingdomPersonRegistry.View person, PlayerQuestData data) {
        if (person.role() != KingdomPersonRegistry.Role.TARIN || person.visit() != null
                || !LivingWorldStories.completed(data, person.id())
                || data.getTradeRouteString(KEY + person.id() + ".delivered").isEmpty()) return false;
        var route = data.getTradeRouteString(KEY + person.id() + ".route");
        var state = LivingKingdomsState.get(world.getServer());
        boolean active = KingdomRouteConnections.read(state, VillageLifeState.get(world.getServer()), actor.getUUID(), data)
                .stream().anyMatch(connection -> connection.active() && connection.home().equals(person.village())
                        && connection.id().toString().equals(route));
        if (!active) return LivingWorldStories.tell(actor, "tarin.regional_unavailable");
        data.setTradeRouteString(KEY + person.id() + ".focus", route);
        QuestState.get(world.getServer()).setDirty();
        actor.sendSystemMessage(LivingWorldStories.text("tarin_focus_saved"), false);
        return true;
    }

    public static Freight before(ServerLevel world, UUID owner, int index, Item item) {
        if (!world.getServer().isSameThread() || world != world.getServer().overworld()) return null;
        var state = LivingKingdomsState.get(world.getServer());
        var quests = QuestState.get(world.getServer());
        var data = quests.getPlayersView().get(owner);
        if (data == null) return null;
        var route = KingdomRouteConnections.route(state, VillageLifeState.get(world.getServer()), owner, data, index)
                .filter(KingdomRouteConnections.Connection::active).orElse(null);
        if (route == null) return null;
        var tarin = state.people().staff(route.home(), KingdomPersonRegistry.Role.TARIN).orElse(null);
        if (tarin == null || !LivingWorldStories.completed(data, tarin.id())
                || !data.getTradeRouteString(KEY + tarin.id() + ".delivered").isEmpty()
                || !route.id().toString().equals(data.getTradeRouteString(KEY + tarin.id() + ".route"))) return null;
        var need = KingdomMarketDemandService.snapshot(state, quests, LivingVillageNetworkState.get(world.getServer()),
                owner, route.destination());
        return need != null && need.support() < 40 && need.need().matches(item)
                && needKey(need).equals(data.getTradeRouteString(KEY + tarin.id() + ".need"))
                ? new Freight(tarin.id(), route.id(), need) : null;
    }

    static void delivered(LivingKingdomsState state, QuestState quests, LivingVillageNetworkState network,
                          PlayerQuestData data, KingdomRouteConnections.Connection route, UUID receipt, Freight freight) {
        if (freight == null || receipt == null || !freight.route.equals(route.id())
                || !data.getTradeRouteString(KEY + freight.person + ".delivered").isEmpty()) return;
        var after = KingdomMarketDemandService.snapshot(state, quests, network, route.owner(), route.destination());
        if (advanced(freight.before, after)) {
            data.setTradeRouteString(KEY + freight.person + ".delivered", receipt.toString());
            quests.setDirty();
        }
    }

    static boolean advanced(LivingVillageNetworkState.VillageSnapshot before, LivingVillageNetworkState.VillageSnapshot after) {
        return after != null && before.index() == after.index() && before.x() == after.x() && before.z() == after.z()
                && before.type() == after.type() && after.revision() > before.revision()
                && (before.cyclesCompleted() == after.cyclesCompleted() && before.need() == after.need() && after.support() > before.support()
                    || (long) after.cyclesCompleted() == (long) before.cyclesCompleted() + 1);
    }

    private static String needKey(LivingVillageNetworkState.VillageSnapshot need) {
        return need.index() + "/" + need.x() + "/" + need.z() + "/" + need.type() + "/"
                + need.cyclesCompleted() + "/" + need.need();
    }

    private static UUID token(Offer offer) {
        return UUID.nameUUIDFromBytes((offer.route.id() + "/" + needKey(offer.need)).getBytes(StandardCharsets.UTF_8));
    }

    static Offer select(ServerLevel world, UUID actor, PlayerQuestData data, UUID home, UUID expectedRoute) {
        var server = world.getServer();
        var state = LivingKingdomsState.get(server);
        var quests = QuestState.get(server);
        var network = LivingVillageNetworkState.get(server);
        var life = VillageLifeState.get(server);
        if (TradeGuildService.activeContract(world, actor) != null) return null;
        var cargo = TradeGuildService.offers(world, actor);
        if (cargo.isEmpty()) return null;
        String focus = state.people().staff(home, KingdomPersonRegistry.Role.TARIN)
                .map(tarin -> data.getTradeRouteString(KEY + tarin.id() + ".focus")).orElse("");
        return KingdomRouteConnections.read(state, life, actor, data).stream()
                .filter(route -> route.active() && route.home().equals(home) && (expectedRoute == null || expectedRoute.equals(route.id())))
                .map(route -> new Offer(route, KingdomMarketDemandService.snapshot(state, quests, network, actor, route.destination())))
                .filter(offer -> offer.need != null && offer.need.support() < 40
                        && cargo.stream().anyMatch(type -> offer.need.need().matches(type.item())))
                .min(Comparator.comparing((Offer offer) -> !offer.route.id().toString().equals(focus))
                        .thenComparingInt(offer -> offer.need.support()).thenComparing(offer -> offer.route.id()))
                .orElse(null);
    }
}
