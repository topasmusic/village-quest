package de.quest.kingdom;

import de.quest.caravan.KingdomRouteConnections;
import de.quest.data.QuestState;
import de.quest.village.LivingVillageNetworkState;
import de.quest.village.LivingVillageNetworkState.VillageSnapshot;
import de.quest.village.VillageLifeState;
import de.quest.village.VillageNeed;
import de.quest.village.VillageSupplyProof;
import java.util.List;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;

/** Binds an existing physical need and verifies a real matching support change. */
public final class KingdomProjectSupply {
    public record Delivery(UUID project, UUID contract, KingdomRouteConnections.Connection route,
                           UUID needOwner, VillageSnapshot before) {}

    public record ConcordDemand(KingdomRouteConnections.Connection connection,
                                net.minecraft.network.chat.Component destination, VillageNeed need,
                                UUID needOwner, int needIndex, int needCycle) {}

    private KingdomProjectSupply() {}

    public static List<ConcordDemand> concordDemands(ServerLevel world, UUID carrier) {
        if (!world.dimension().identifier().toString().equals("minecraft:overworld")) return List.of();
        var server = world.getServer();
        var state = LivingKingdomsState.get(server);
        var quests = QuestState.get(server);
        var network = LivingVillageNetworkState.get(server);
        return KingdomRouteConnections.read(state, VillageLifeState.get(server), carrier, quests.getPlayerData(carrier))
                .stream().map(route -> concordDemand(state, quests.kingdomProjects(), network, route))
                .filter(java.util.Objects::nonNull).toList();
    }

    static ConcordDemand concordDemand(LivingKingdomsState state, KingdomProjects projects,
                                       LivingVillageNetworkState network, KingdomRouteConnections.Connection route) {
        if (!route.active() || !projects.recognisesRoad(state, route)) return null;
        var goal = shortage(state, network, route.destination());
        return goal == null ? null : new ConcordDemand(route, CrownCompactsDesk.villageName(state, goal.target()),
                goal.need(), goal.owner(), goal.index(), goal.cycle());
    }

    static final int SHORTAGE_THRESHOLD = 40;

    static KingdomProjects.SupplyGoal shortage(LivingKingdomsState state, LivingVillageNetworkState network, UUID target) {
        var current = supplyStatus(state, network, target);
        return current == null || current.support() >= SHORTAGE_THRESHOLD ? null
                : new KingdomProjects.SupplyGoal(target, current.owner(), current.stock().index(),
                        current.stock().need(), current.stock().cyclesCompleted(), current.support());
    }

    record SupplyStatus(UUID owner, VillageSnapshot stock) {
        int support() { return stock.support(); }
    }

    static SupplyStatus supplyStatus(LivingKingdomsState state, LivingVillageNetworkState network, UUID target) {
        if (network == null || !network.canRecordProjectSupport() || state.markets().readOnly()) return null;
        var village = state.village(target).orElse(null);
        if (village == null || !village.legacyKey().dimension().equals("minecraft:overworld")) return null;
        var source = state.markets().homeNeedSource(target).orElseGet(() -> state.marketHomes().profile(target)
                .map(profile -> new KingdomMarketLedger.HomeNeedSource(profile.owner(), profile.index())).orElse(null));
        if (source == null) return null;
        return network.marketSnapshot(source.owner(), source.index()).filter(current -> current.x() == village.legacyKey().anchorX() && current.z() == village.legacyKey().anchorZ())
                .map(current -> new SupplyStatus(source.owner(), current)).orElse(null);
    }

    static boolean stillNeeded(LivingKingdomsState state, LivingVillageNetworkState network, KingdomProjects.SupplyGoal bound) {
        var current = shortage(state, network, bound.target());
        return current != null && current.owner().equals(bound.owner()) && current.index() == bound.index()
                && current.need() == bound.need() && current.cycle() == bound.cycle();
    }

    public static boolean supportAlreadyRecorded(ServerLevel world, UUID contract) {
        if (contract == null) return false;
        var network = LivingVillageNetworkState.get(world.getServer());
        return network != null && network.hasSupplyContract(contract);
    }

    public static List<VillageNeed> requestedNeeds(ServerLevel world, LivingKingdomsState state, UUID carrier) {
        if (!world.dimension().identifier().toString().equals("minecraft:overworld")) return List.of();
        var server = world.getServer();
        var quests = QuestState.get(server);
        var routes = KingdomRouteConnections.read(state, VillageLifeState.get(server), carrier, quests.getPlayerData(carrier));
        var network = LivingVillageNetworkState.get(server);
        return routes.stream().filter(KingdomRouteConnections.Connection::active)
                .map(route -> activeDelivery(state, quests.kingdomProjects(), network, route))
                .filter(java.util.Objects::nonNull).map(project -> project.supply().need()).distinct().limit(3).toList();
    }

    private static KingdomProjects.Project activeDelivery(LivingKingdomsState state, KingdomProjects projects,
                                                          LivingVillageNetworkState network, KingdomRouteConnections.Connection route) {
        var realm = state.compacts().kingdomFor(route.destination()).orElse(null);
        if (realm == null) return null;
        var project = projects.active(realm.id());
        return project != null && project.kind() == KingdomProjects.Kind.SUPPLY
                && projects.phase(state, realm, project) == KingdomProjects.Phase.ACTIVE
                && route.joins(project.pair().first(), project.pair().second())
                && route.destination().equals(project.supply().target()) && stillNeeded(state, network, project.supply())
                ? project : null;
    }

    public static Delivery beforeArrival(ServerLevel world, UUID carrier, int index, UUID contract, Item cargo) {
        if (contract == null || cargo == null || !world.getServer().isSameThread()
                || !world.dimension().identifier().toString().equals("minecraft:overworld")) return null;
        var server = world.getServer();
        var state = LivingKingdomsState.get(server);
        var quests = QuestState.get(server);
        var projects = quests.kingdomProjects();
        var route = KingdomRouteConnections.route(state, VillageLifeState.get(server), carrier, quests.getPlayerData(carrier), index)
                .filter(KingdomRouteConnections.Connection::active).orElse(null);
        if (route == null) return null;
        var network = LivingVillageNetworkState.get(server);
        var project = activeDelivery(state, projects, network, route);
        if (project == null || !project.supply().need().matches(cargo) || network.hasSupplyContract(contract)) return null;
        var goal = project.supply();
        var before = network.marketSnapshot(goal.owner(), goal.index()).orElse(null);
        return before == null ? null : new Delivery(project.id(), contract, route, goal.owner(), before);
    }

    static boolean afterArrival(LivingKingdomsState state, QuestState quests, LivingVillageNetworkState network,
                             KingdomRouteConnections.Connection route, Delivery delivery, int sequence, boolean shared) {
        if (delivery == null || !route.id().equals(delivery.route().id())
                || !route.owner().equals(delivery.route().owner()) || !route.home().equals(delivery.route().home())
                || !route.destination().equals(delivery.route().destination()) || sequence <= 0
                || !shared && !route.owner().equals(delivery.needOwner())) return false;
        var before = delivery.before();
        var after = network.marketSnapshot(delivery.needOwner(), before.index()).orElse(null);
        if (after == null || after.need() != before.need() || after.cyclesCompleted() != before.cyclesCompleted()
                || after.support() <= before.support() || after.support() - before.support() > 24
                || after.revision() <= before.revision()) return false;
        var proof = new VillageSupplyProof(delivery.project(), delivery.contract(), route.id(), route.owner(),
                route.home(), route.destination(), delivery.needOwner(), before.index(), before.x(), before.z(),
                before.need(), before.cyclesCompleted(), before.revision(), before.support(), after.support(), sequence);
        if (!network.recordProjectSupport(proof) || !quests.kingdomProjects().completeSupply(state, proof)) return false;
        quests.setDirty();
        return true;
    }
}
