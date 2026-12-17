package de.quest.kingdom;

import de.quest.caravan.KingdomRouteConnections.Connection;
import de.quest.config.VillageQuestServerConfig;
import de.quest.data.QuestState;
import de.quest.entity.KingdomNpcEntity;
import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/** Read-only projection of a real visitor and today's stock. No scene actor, economic event or reward. */
public final class MarketDayEncounters {
    private MarketDayEncounters() {}
    private record Present(KingdomPersonRegistry.View person,KingdomNpcEntity body,
                           KingdomMarketLedger.VisitView visit,KingdomMarketLedger.TraderView trader) {}
    private static Present present(ServerLevel world,LivingKingdomsState state,UUID id,long now) {
        if(state.readOnly() || state.marketDays().readOnly()) return null;
        var person=state.people().person(id).orElse(null);
        if(person==null || !person.role().marketTrader() || person.body()==null
                || !(world.getEntity(person.body()) instanceof KingdomNpcEntity body) || !calm(world,body)
                || KingdomNpcService.available(world,body).filter(p -> p.id().equals(id)).isEmpty()) return null;
        UUID host=person.visit()==null?person.village():person.visit();
        var anchor=state.anchors().official(host,BuildingScanner.Role.MARKET).orElse(null);
        var place=state.marketDays().place(host,id,now).orElse(null);
        var visit=state.markets().visit(host).filter(KingdomMarketLedger.VisitView::open).orElse(null);
        if(anchor==null || place==null || visit==null || !state.anchors().mayContinue(anchor.id(),now)
                || body.blockPosition().distSqr(place.position())>16
                || state.anchors().report(anchor.id()).filter(r -> r.walkable().contains(body.blockPosition())).isEmpty()) return null;
        var journey=state.marketTravel().journey(id).orElse(null);
        if(person.visit()!=null && (journey==null || journey.phase()!=KingdomMarketTravel.Phase.STAY || journey.paused()
                || !journey.visit().equals(visit.id()) || !journey.host().equals(host)
                || !state.marketTravel().permits(person.village(),host))) return null;
        var trader=visit.traders().stream().filter(t -> t.person().equals(id) && t.home().equals(person.village())).findFirst().orElse(null);
        return trader==null?null:new Present(person,body,visit,trader);
    }
    private static boolean calm(ServerLevel world,KingdomNpcEntity npc) {
        return npc.isAlive() && !npc.isRemoved() && !npc.isSleeping() && npc.hurtTime==0 && npc.getTarget()==null
                && (npc.getLastHurtByMob()==null || npc.tickCount-npc.getLastHurtByMobTimestamp()>=200)
                && world.hasChunkAt(npc.blockPosition()) && world.isPositionEntityTicking(npc.blockPosition());
    }
    static Component question(LivingKingdomsState state,KingdomPersonRegistry.View person) {
        UUID host=person.visit()==null?person.village():person.visit();
        var visit=state.markets().visit(host).orElse(null);
        if(visit==null) return Component.empty();
        return text("ask").withStyle(s -> s.withColor(0x78B8CC).withClickEvent(
                new ClickEvent.RunCommand("/vq market_day "+person.id()+" "+visit.id())));
    }
    private static Component stock(Present current) {
        var names=Component.empty();
        for(var item : stockedItems(current.trader)) {
            if(!names.getSiblings().isEmpty()) names.append(", ");
            names.append(item.getDefaultInstance().getHoverName());
        }
        return names.getSiblings().isEmpty() ? text("empty") : text("stock",names);
    }
    static List<net.minecraft.world.item.Item> stockedItems(KingdomMarketLedger.TraderView trader) {
        return trader.goods().stream().filter(g -> g.stock() > 0 && g.offer().stock() > 0)
                .map(g -> BuiltInRegistries.ITEM.getOptional(g.offer().item()).orElse(null))
                .filter(item -> item != null && item != net.minecraft.world.item.Items.AIR).distinct().limit(3).toList();
    }
    static List<RegionalTradeOpportunities.Stock> saleStock(ServerLevel world, ServerPlayer actor, LivingKingdomsState state, UUID host) {
        var visit = state.markets().visit(host).filter(KingdomMarketLedger.VisitView::open).orElse(null);
        if (visit == null) return List.of();
        var stocks = new ArrayList<RegionalTradeOpportunities.Stock>();
        for (var trader : visit.traders()) {
            var current = present(world, state, trader.person(), world.getGameTime());
            if (current != null && current.visit.id().equals(visit.id())
                    && KingdomNpcService.tradeAllowed(world, actor, trader.person(), host))
                stocks.addAll(saleStock(trader));
        }
        return stocks;
    }
    private static List<RegionalTradeOpportunities.Stock> saleStock(KingdomMarketLedger.TraderView trader) {
        var stocks = new ArrayList<RegionalTradeOpportunities.Stock>();
        for (var goods : trader.goods()) {
            var offer = goods.offer();
            if (goods.stock() <= 0 || offer.stock() <= 0 || offer.sell() <= 0) continue;
            var item = BuiltInRegistries.ITEM.getOptional(offer.item()).orElse(null);
            if (item != null && item != net.minecraft.world.item.Items.AIR)
                stocks.add(new RegionalTradeOpportunities.Stock(item, goods.stock(), offer.lot()));
        }
        return stocks;
    }
    static void observe(ServerLevel world,LivingKingdomsState state,KingdomAnchorRegistry.AnchorView market,UUID id,long now,
                        List<Connection> routes) {
        // Existing controller budget supplies at most one trader per market observation.
        var current=present(world,state,id,now);
        if(current==null || !market.villageId().equals(current.person.visit())) return;
        state.marketDays().witness(market.villageId(),id,current.visit.id());
        if (VillageQuestServerConfig.get().caravanVisualMode() != VillageQuestServerConfig.CaravanVisualMode.MAP_ONLY)
            state.marketTravel().ferryVisitRoute(market.villageId(), id, current.visit.id(), routes)
                    .ifPresent(route -> state.witnessFerryMarket(market.villageId(), current.person.village(),
                            id, current.visit.id(), route));
        var goods = stockedItems(current.trader);
        var home = state.village(current.person.village()).orElse(null);
        if (goods.isEmpty() || home == null) return;
        var quests = QuestState.get(world.getServer());
        for(var role:List.of(KingdomPersonRegistry.Role.INNKEEPER,KingdomPersonRegistry.Role.STOREKEEPER)) {
            var local=state.people().staff(market.villageId(),role).orElse(null);
            if (local == null || local.visit() != null || local.body() == null
                    || !(world.getEntity(local.body()) instanceof KingdomNpcEntity speaker)
                    || !calm(world, speaker) || speaker.distanceToSqr(current.body) > 144 || !speaker.hasLineOfSight(current.body)
                    || KingdomNpcService.available(world, speaker).filter(p -> p.id().equals(local.id())).isEmpty()
                    || state.anchors().official(local.village(), role.anchor).filter(a -> state.anchors().mayContinue(a.id(), now)
                            && a.position().distSqr(speaker.blockPosition()) <= 256).isEmpty()) continue;
            var line = role == KingdomPersonRegistry.Role.INNKEEPER
                    ? text("arrival", current.person.name(), home.name(), stock(current))
                    : text("arrival_storekeeper", current.person.name(), goods.getFirst().getDefaultInstance().getHoverName());
            boolean witnessed = false;
            for (var listener : NpcSpeechService.nearbyListeners(world, speaker)) {
                var data = quests.getPlayersView().get(listener.getUUID());
                if (data == null || listener.distanceToSqr(current.body) > 256 || !listener.hasLineOfSight(current.body)
                        || listener.hurtTime > 0 || listener.getLastHurtByMob() != null
                                && listener.tickCount - listener.getLastHurtByMobTimestamp() < 200
                        || !MarketEncounterMemory.ready(data, id, current.visit.id(), now, role)) continue;
                if (NpcSpeechService.nearbyLine(world, listener, speaker, line)) {
                    MarketEncounterMemory.delivered(data, id, current.visit.id(), market.villageId(), now, role);
                    quests.setDirty();
                    witnessed = true;
                }
            }
            if (witnessed) VillageMoment.acknowledgeArrival(world, speaker, current.body);
        }
    }
    static boolean ask(ServerLevel world,ServerPlayer actor,KingdomNpcEntity body,KingdomPersonRegistry.View person,UUID expectedVisit) {
        var state=LivingKingdomsState.get(world.getServer());
        var current=present(world,state,person.id(),world.getServer().overworld().getGameTime());
        if(current==null || current.body!=body || actor.level()!=world || !actor.isAlive() || actor.isSpectator()
                || actor.distanceToSqr(body)>64 || !actor.hasLineOfSight(body)
                || expectedVisit!=null && !expectedVisit.equals(current.visit.id())
                || !KingdomNpcService.tradeAllowed(world,actor,person.id(),current.visit.market()) || KingdomNpcService.refuses(world,actor,body)) return false;
        var home=state.village(person.village()).orElse(null); if(home==null) return false;
        var profile=state.marketHomes().profile(person.village()).orElse(null);
        var line=text(person.visit()==null?"origin_local":"origin",person.name(),home.name());
        if(profile!=null) line.append(" ").append(text("specialty",Component.translatable("text.village-quest.village_bond.type."+profile.type().key())));
        line.append(" ").append(stock(current));
        var opportunity = RegionalTradeOpportunities.atMarket(world, actor, state, current.visit.market(), saleStock(current.trader));
        if (opportunity != null) line.append(" ").append(opportunity);
        boolean delivered=NpcSpeechService.privateLine(actor,body,line,line);
        if(delivered) {
            var quests=QuestState.get(world.getServer()); var data=quests.getPlayerData(actor.getUUID());
            var familiar=new ArrayList<>(Arrays.asList(data.getTradeRouteString("kingdoms.market.familiar").split(",")));
            familiar.removeIf(s -> s.isBlank() || s.equals(person.id().toString())); familiar.addFirst(person.id().toString());
            data.setTradeRouteString("kingdoms.market.familiar",String.join(",",familiar.stream().limit(8).toList()));
            if(profile!=null) de.quest.shrine.VillageContactService.establish(data,home,profile.type());
            quests.setDirty();
        }
        return delivered;
    }
    public static boolean command(ServerPlayer actor,String id,String visit) {
        if(actor==null || !actor.level().getServer().isSameThread()) return false;
        try {
            var world=actor.level(); var state=LivingKingdomsState.get(world.getServer());
            var person=state.people().person(UUID.fromString(id)).orElse(null);
            boolean spoken=person!=null && person.body()!=null && world.getEntity(person.body()) instanceof KingdomNpcEntity body
                    && ask(world,actor,body,person,UUID.fromString(visit));
            if(!spoken) actor.sendSystemMessage(text("unavailable"));
            return spoken;
        } catch(IllegalArgumentException invalid) { return false; }
    }
    /** Only the last certified roster is retained; an itinerary alone is never a historical arrival. */
    static Component past(ServerLevel world,ServerPlayer actor,KingdomPersonRegistry.View staff) {
        if(staff.visit()!=null || staff.role()!=KingdomPersonRegistry.Role.INNKEEPER && staff.role()!=KingdomPersonRegistry.Role.STOREKEEPER) return null;
        var state=LivingKingdomsState.get(world.getServer()); var visit=state.markets().visit(staff.village()).orElse(null);
        if(visit==null) return null;
        for(var id:state.marketDays().witnessed(staff.village())) {
            var person=state.people().person(id).orElse(null);
            if(person==null || person.village().equals(staff.village()) || present(world,state,id,world.getServer().overworld().getGameTime())!=null) continue;
            // Do not call an unloaded or interrupted ongoing visit a departure.
            var journey=state.marketTravel().journey(id).orElse(null);
            if(journey==null || journey.phase()!=KingdomMarketTravel.Phase.HOME && journey.phase()!=KingdomMarketTravel.Phase.RETURNING) continue;
            var home=state.village(person.village()).orElse(null);
            if(home!=null) return text("past",person.name(),home.name());
        }
        return null;
    }
    private static net.minecraft.network.chat.MutableComponent text(String key,Object... args) {
        return Component.translatable("message.village-quest.market_day."+key,args);
    }
}
