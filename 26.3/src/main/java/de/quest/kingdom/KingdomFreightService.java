package de.quest.kingdom;

import de.quest.caravan.KingdomRouteConnections;
import de.quest.data.QuestState;
import de.quest.village.VillageLifeState;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;

/** Called only after the original freight service committed a supplied contract. No personal story gate. */
public final class KingdomFreightService {
    private KingdomFreightService() {}
    public static void delivered(ServerLevel world, UUID owner, int route, int sequence, Item item, UUID contract,
                                 KingdomProjectSupply.Delivery supply, RegionalRoadStory.Freight regionalStory,
                                 de.quest.village.LivingVillageNetworkState.VillageSnapshot supplyStory,
                                 LivingWorldTrade.Freight tarin) {
        if(world==null || owner==null || route<0 || sequence<=0 || item==null || !world.getServer().isSameThread()
                || !world.dimension().identifier().toString().equals("minecraft:overworld")) return;
        var state=LivingKingdomsState.get(world.getServer());
        var quests = QuestState.get(world.getServer());
        var data=quests.getPlayersView().get(owner); if(data==null) return;
        KingdomRouteConnections.route(state,VillageLifeState.get(world.getServer()),owner,data,route)
                .filter(KingdomRouteConnections.Connection::active).ifPresent(connection -> {
                    var projects = quests.kingdomProjects();
                    var realm = state.compacts().kingdomFor(connection.home()).orElse(null);
                    var current = realm == null ? null : projects.active(realm.id());
                    if (projects.deliveredRoad(state, connection, contract)) {
                        quests.setDirty();
                        if (current != null) projects.awardCompletion(world.getServer(), realm.id(), current.id());
                    }
                    state.recognition().contribute(connection.home(), KingdomStoryProgress.Deed.STORE_DELIVERY, owner, contract);
                    state.recognition().contribute(connection.destination(), KingdomStoryProgress.Deed.STORE_DELIVERY, owner, contract);
                    // Preserve the existing participating-endpoint rule, using canonical IDs rather than legacy coordinates.
                    boolean progress=KingdomStoryProgress.recordProject(data,connection.home(),KingdomStoryProgress.Deed.STORE_DELIVERY,"freight:"+owner+":"+sequence,true);
                    progress|=KingdomStoryProgress.recordProject(data,connection.destination(),KingdomStoryProgress.Deed.STORE_DELIVERY,"freight:"+owner+":"+sequence,true);
                    if(progress) quests.setDirty();
                    var network = de.quest.village.LivingVillageNetworkState.get(world.getServer());
                    boolean shared = sharedDemand(state, quests, network, owner, connection.destination(),
                            sequence, item, de.quest.util.TimeUtil.currentDay());
                    if (KingdomProjectSupply.afterArrival(state, quests, network, connection, supply, sequence, shared)
                            && realm != null) projects.awardCompletion(world.getServer(), realm.id(), supply.project());
                    LivingWorldTrade.delivered(state, quests, network, data, connection, contract, tarin);
                    if(state.relations().delivered(connection.home(),connection.destination(),owner,connection.id(),sequence)) {
                        if (regionalStory != null && RegionalRoadStory.delivered(data, connection,
                                KingdomMarketDemandService.snapshot(state, quests, network, owner, connection.destination()), regionalStory))
                            quests.setDirty();
                        if (supplyStory != null && RegionalSupplyStory.finishFreight(data, connection, supplyStory,
                                KingdomMarketDemandService.personalSnapshot(state, quests, network, owner, connection.destination()), item)) {
                            RegionalSupplyStory.rememberReceipt(network, owner, data, contract);
                            quests.setDirty();
                            var carrier = world.getServer().getPlayerList().getPlayer(owner);
                            if (carrier != null) RegionalSupplyStory.rewardDelivery(carrier);
                        }
                        state.diplomacy().delivered(connection.home(),connection.destination(),item);
                        state.crises().delivered(owner,connection.home(),connection.destination(),sequence,item);
                        if(state.relations().repairAttackFreight(owner,connection.home(),connection.destination(),sequence,item)) {
                            var actor=world.getServer().getPlayerList().getPlayer(owner);
                            if(actor!=null) actor.sendSystemMessage(net.minecraft.network.chat.Component.translatable("message.village-quest.kingdom.attack_repaired",
                                    state.village(connection.destination()).orElseThrow().name()));
                        }
                    }
                });
    }
    /** Exact existing owner/index binding; missing/future sources stay neutral and no row is created. */
    static boolean sharedDemand(LivingKingdomsState state,QuestState quests,de.quest.village.LivingVillageNetworkState network,
                                UUID carrier,UUID village,int sequence,Item item,long day) {
        if(state==null || quests==null || network==null || sequence<=0 || item==null
                || !KingdomMarketDemandService.observe(state,quests,network,carrier,village)) return false;
        var source=state.markets().homeNeedSource(village); var town=state.village(village);
        if(source.isEmpty() || town.isEmpty()) return false;
        var current=network.marketSnapshot(source.get().owner(),source.get().index()); if(current.isEmpty()) return false;
        boolean changed=network.sharedFreight(source.get().owner(),source.get().index(),town.get().legacyKey().anchorX(),
                town.get().legacyKey().anchorZ(),current.get().type(),carrier,sequence,item,day);
        KingdomMarketDemandService.observe(state,quests,network,carrier,village); return changed;
    }
}
