package de.quest.kingdom;

import de.quest.caravan.KingdomRouteConnections;
import de.quest.caravan.TradeGuildService;
import de.quest.data.QuestState;
import de.quest.entity.KingdomNpcEntity;
import de.quest.network.BuildingPayloads;
import de.quest.village.VillageCondition;
import java.util.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;

/** Existing council/NPC/freight adapters supply all evidence. No chunks, attacks or supplies are created. */
public final class KingdomCrisisService {
    private KingdomCrisisService() {}

    public record Guidance(Component goal,int route,UUID registerVillage) {
        Guidance(Component goal,int route) { this(goal,route,null); }
    }

    static de.quest.network.InnQuestChoicesPayload.Destination destination(ServerPlayer player, Component goal) {
        var none=de.quest.network.InnQuestChoicesPayload.Destination.NONE;
        if (!(goal.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents text)) return none;
        String key=text.getKey();
        if (!key.startsWith("message.village-quest.promise.next.")) return none;
        var result=switch (key.substring("message.village-quest.promise.next.".length())) {
            case "council", "apologize", "reopen", "friendship" -> de.quest.network.InnQuestChoicesPayload.Destination.MEDIATION;
            case "route", "route_ready", "route_survey", "route_resume", "route_blocked",
                    "repair_route", "register_home", "register_destination", "route_origin" ->
                    de.quest.network.InnQuestChoicesPayload.Destination.ROUTES;
            case "arrival" -> de.quest.network.InnQuestChoicesPayload.Destination.CARAVANS;
            case "load", "contract", "no_offer", "other_contract", "wait_stock" ->
                    de.quest.network.InnQuestChoicesPayload.Destination.CONTRACTS;
            default -> none;
        };
        if ((result==de.quest.network.InnQuestChoicesPayload.Destination.ROUTES
                || result==de.quest.network.InnQuestChoicesPayload.Destination.CONTRACTS
                || result==de.quest.network.InnQuestChoicesPayload.Destination.CARAVANS)
                && !de.quest.caravan.TradeRouteService.hasRouteAccess(player.level(),player.getUUID())) return none;
        return result;
    }

    public static Guidance guidance(ServerPlayer actor) {
        var world=actor.level();
        var state=LivingKingdomsState.get(world.getServer());
        return state.crises().current(actor.getUUID()).filter(c -> !terminal(c))
                .map(c -> guidance(actor,state,c)).orElse(new Guidance(Component.empty(),-1));
    }

    private static boolean terminal(KingdomCrisis.View c) {
        return c.phase()==KingdomCrisis.Phase.RESOLVED || c.phase()==KingdomCrisis.Phase.LAPSED;
    }

    private static Guidance guidance(ServerPlayer actor,LivingKingdomsState state,KingdomCrisis.View c) {
        Component host=CrownCompactsDesk.councilLocation(state,c.host());
        Component other=CrownCompactsDesk.councilLocation(state,c.other());
        if (c.phase()==KingdomCrisis.Phase.OPEN || c.phase()==KingdomCrisis.Phase.AID
                || c.phase()==KingdomCrisis.Phase.RECONCILING) {
            int unheard=(~c.heard())&3;
            if (unheard!=0) {
                UUID village=(unheard&1)!=0?c.host():c.other();
                var name=state.people().staff(village,KingdomPersonRegistry.Role.LEADER)
                        .<Component>map(KingdomPersonRegistry.View::displayName)
                        .orElse(null);
                var namedLeader = name == null ? Component.translatable("message.village-quest.promise.next.leader")
                        : Component.translatable("screen.village-quest.quest_dialog.named_leader", name);
                return new Guidance(promise("next.hear",namedLeader,village.equals(c.host())?host:other),-1);
            }
        }
        return switch (c.phase()) {
            case OPEN -> new Guidance(promise("next.council",host),-1);
            case AID -> freightGuidance(actor,state,c,host,other);
            case WITHDRAWN -> new Guidance(promise((c.heard()&2)==0?"next.withdrawn_hear":"next.apologize",
                    (c.heard()&2)==0?other:host),-1);
            case RECONCILING -> switch (c.personality()) {
                case 0,3 -> new Guidance(promise("next.friendship",host,other),-1);
                case 1 -> freightGuidance(actor,state,c,host,other);
                default -> c.kind()==KingdomCrisis.Kind.LOYALTY && !state.crises().freshRepairDelivery(actor.getUUID())
                        ? freightGuidance(actor,state,c,host,other) : new Guidance(promise("next.repair_route",host,other),-1);
            };
            case READY -> new Guidance(promise("next.reopen",host),-1);
            case RESOLVED,LAPSED -> new Guidance(Component.empty(),-1);
        };
    }

    private static Guidance freightGuidance(ServerPlayer actor,LivingKingdomsState state,KingdomCrisis.View c,
                                            Component host,Component other) {
        return directFreight(actor, state, c.host(), c.other(), host, other, c.need());
    }

    static Guidance directFreight(ServerPlayer actor, LivingKingdomsState state, UUID from, UUID to,
            Component host, Component other, de.quest.village.VillageNeed need) {
        var world=actor.level();
        var owner=actor.getUUID();
        var data=QuestState.get(world.getServer()).getPlayerData(owner);
        var routes=KingdomRouteConnections.read(state,de.quest.village.VillageLifeState.get(world.getServer()),owner,data)
                .stream().filter(route -> route.home().equals(from) && route.destination().equals(to)).toList();
        if (routes.isEmpty()) {
            var origin=state.village(from).orElse(null);
            if (origin==null) return new Guidance(promise("next.route",host,other),-1);
            return switch (de.quest.caravan.TradeRouteService.freightOrigin(world,owner,origin.legacyKey())) {
                case UNREGISTERED -> new Guidance(promise("next.register_home",host),-1,from);
                case MATCHING -> new Guidance(promise("next.register_destination",host,other),-1,to);
                case OTHER -> new Guidance(promise("next.route_origin",host,other),-1);
            };
        }
        var route=routes.stream().filter(KingdomRouteConnections.Connection::active).findFirst().orElse(routes.getFirst());
        int index=KingdomRouteConnections.indexOf(data,route.id());
        if (!route.active()) {
            String next=de.quest.caravan.TradeRouteService.surveyingRoute(world,owner,index) ? "route_survey"
                    : switch (route.reason()) {
                        case "player_paused" -> "route_resume";
                        case "anchor_moved" -> "route_survey";
                        default -> "route_blocked";
                    };
            if (next.equals("route_blocked")) {
                var reason=Component.translatable("screen.village-quest.trade_route.availability."+route.reason());
                return new Guidance(promise("next.route_blocked",index+1,other,reason),index);
            }
            return new Guidance(promise("next."+next,index+1,other),index);
        }
        var contract=TradeGuildService.freightProgress(world,owner);
        if (contract!=null) {
            if (contract.route()!=index || need != null && !need.matches(contract.type().item()))
                return new Guidance(promise("next.other_contract",other,need == null ? contract.type().title() : need.label()),index);
            if (contract.waitingForSettlement()) return new Guidance(promise("next.wait_stock",other),index);
            if (contract.supplied()) return new Guidance(promise("next.arrival",index+1,other),index);
            return new Guidance(promise("next.load",contract.type().amount(),new net.minecraft.world.item.ItemStack(contract.type().item()).getHoverName(),index+1),index);
        }
        boolean offered=TradeGuildService.offers(world,owner).stream().anyMatch(type -> need == null || need.matches(type.item()));
        if (need == null && offered)
            return new Guidance(Component.translatable("quest.village-quest.tracker.freight.select_route",index+1,other),index);
        return new Guidance(promise(offered?"next.contract":"next.no_offer",index+1,other,
                need == null ? Component.empty() : need.label()),index);
    }
    private static boolean shortage(VillageCondition condition) { return condition==VillageCondition.CRISIS || condition==VillageCondition.STRAINED; }
    static void observe(ServerPlayer player) {
        var world=player.level(); var server=world.getServer(); if(!server.isSameThread()) return;
        var state=LivingKingdomsState.get(server); long now=server.overworld().getGameTime();
        if(state.crises().readOnly() || !player.isAlive() || player.isSpectator() || player.isSleeping() || player.hurtTime>0
                || player.getLastHurtByMob()!=null && player.tickCount-player.getLastHurtByMobTimestamp()<200) return;
        state.crises().refreshAgreement(player.getUUID());
        var initial=state.crises().current(player.getUUID()); var current=initial;
        var anchor=state.anchors().near(world.dimension().identifier().toString(),player.blockPosition(),64,8).stream()
                .filter(a -> a.role()==BuildingScanner.Role.COUNCIL && state.anchors().maySpawn(a.id(),now))
                .filter(a -> initial.filter(v -> v.host().equals(a.villageId()) || v.other().equals(a.villageId())).isPresent()
                        || state.canManageVillage(player.getUUID(),a.villageId()))
                .min(Comparator.comparingDouble(a -> a.position().distSqr(player.blockPosition())));
        if(anchor.isEmpty() || !NativeNpcPathPolicy.loaded(player.blockPosition(),0,12,(x,z) -> world.hasChunkAt(new net.minecraft.core.BlockPos(x*16,player.blockPosition().getY(),z*16)))) return;
        var enemies=new ArrayList<Monster>(); world.getEntities(EntityTypeTest.forClass(Monster.class),new AABB(player.blockPosition()).inflate(12),NativeNpcActivities::hostile,enemies,16);
        if(!enemies.isEmpty()) return;
        if(current.filter(v -> v.host().equals(anchor.get().villageId()) || v.other().equals(anchor.get().villageId())).isPresent()
                && state.canManageVillage(player.getUUID(),current.get().host())) {
            state.crises().advance(player.getUUID(),20,true); repair(player); current=state.crises().current(player.getUUID());
            if(current.filter(v -> v.phase()==KingdomCrisis.Phase.OPEN || v.phase()==KingdomCrisis.Phase.AID).isPresent()
                    && (KingdomMarketDemandService.current(player,current.get().other()).filter(n -> !shortage(n.condition())).isPresent()
                    || current.get().kind()==KingdomCrisis.Kind.LOYALTY && KingdomMarketDemandService.current(player,current.get().host()).filter(n -> !shortage(n.condition())).isPresent()))
                state.crises().settleNaturally(player.getUUID());
            current=state.crises().current(player.getUUID());
            if(current.filter(v -> v.phase()!=KingdomCrisis.Phase.RESOLVED && v.phase()!=KingdomCrisis.Phase.LAPSED).isPresent()) return;
        }
        consider(player,anchor.get().villageId());
    }
    /** Only creates a saved request. Decision time and physical conversations still require local presence. */
    static void consider(ServerPlayer player,UUID host) {
        var server=player.level().getServer();var state=LivingKingdomsState.get(server);
        if(!server.isSameThread() || !state.canManageVillage(player.getUUID(),host) || state.crises().readOnly()
                || state.crises().current(player.getUUID()).filter(v -> v.phase()!=KingdomCrisis.Phase.RESOLVED && v.phase()!=KingdomCrisis.Phase.LAPSED).isPresent())return;
        var known=KingdomDiplomacyService.contacts(state,QuestState.get(server).getPlayerData(player.getUUID()),host);
        for(var deal:state.diplomacy().contracts(host)) {
            if(deal.type()!=KingdomDiplomacy.Type.SUPPLY || deal.status()!=KingdomDiplomacy.Status.SIGNED) continue;
            UUID other=deal.left().equals(host)?deal.right():deal.left(); if(known.stream().noneMatch(v -> v.id().equals(other))) continue;
            var need=KingdomMarketDemandService.current(player,other); if(need.isEmpty() || !shortage(need.get().condition())) continue;
            var person=state.people().ensure(other,KingdomPersonRegistry.Role.LEADER,0); if(person.isEmpty()) continue;
            boolean competing=KingdomMarketDemandService.current(player,host).filter(n -> shortage(n.condition())).isPresent();
            boolean loyalty=competing && state.diplomacy().between(host,other,KingdomDiplomacy.Type.FRIENDSHIP)
                    .filter(d -> d.status()==KingdomDiplomacy.Status.SIGNED && state.diplomacy().met(d)).isPresent();
            var started=loyalty?state.crises().startLoyalty(player.getUUID(),host,other,need.get().need(),need.get().cyclesCompleted(),person.get().personality()):
                    state.crises().start(player.getUUID(),host,other,need.get().need(),need.get().cyclesCompleted(),person.get().personality(),competing);
            if(started.isPresent()) {
                de.quest.quest.WorldNewsService.offer(player,"crisis",Component.translatable(loyalty?"message.village-quest.kingdom.loyalty_open":"message.village-quest.kingdom.crisis_open",state.village(other).orElseThrow().name(),need.get().need().label()),true);
                break;
            }
        }
    }
    static BuildingPayloads.Crisis view(ServerPlayer player,UUID council) {
        var state=LivingKingdomsState.get(player.level().getServer());
        state.crises().refreshAgreement(player.getUUID());
        return state.crises().current(player.getUUID()).filter(v -> v.host().equals(council) || v.other().equals(council))
                .map(v -> new BuildingPayloads.Crisis(v.id(),v.revision(),state.village(v.host()).orElseThrow().name(),state.village(v.other()).orElseThrow().name(),
                        v.phase().name().toLowerCase(Locale.ROOT),v.need().key(),v.remaining(),v.heard(),v.personality(),v.competing(),v.kind().name().toLowerCase(Locale.ROOT)))
                .orElse(BuildingPayloads.Crisis.EMPTY);
    }
    static boolean choose(ServerPlayer player,UUID council,BuildingPayloads.Crisis offered,UUID id,long revision,int choice) {
        var server=player.level().getServer(); var state=LivingKingdomsState.get(server);
        var current=state.crises().current(player.getUUID());
        if(!server.isSameThread() || choice<0 || choice>=KingdomCrisis.Choice.values().length || !offered.id().equals(id) || offered.revision()!=revision
                || current.filter(v -> v.id().equals(id) && (v.host().equals(council) || v.other().equals(council))).isEmpty()) return false;
        var before=current.get(); var selected=KingdomCrisis.Choice.values()[choice];
        if(before.phase()==KingdomCrisis.Phase.OPEN && (selected==KingdomCrisis.Choice.SUPPORT || selected==KingdomCrisis.Choice.KEEP_HOME)) {
            if(KingdomMarketDemandService.current(player,before.other()).filter(n -> shortage(n.condition())
                    && n.need()==before.need() && n.cyclesCompleted()==before.cycle()).isEmpty()
                    || before.kind()==KingdomCrisis.Kind.LOYALTY && KingdomMarketDemandService.current(player,before.host()).filter(n -> shortage(n.condition())).isEmpty()) return false;
        }
        if(!state.crises().choose(player.getUUID(),id,revision,selected)) return false;
        if (selected == KingdomCrisis.Choice.REOPEN && before.kind() == KingdomCrisis.Kind.LOYALTY) {
            var quests = de.quest.data.QuestState.get(server);
            state.compacts().kingdomFor(before.host()).ifPresent(realm -> {
                var projects = quests.kingdomProjects();
                var project = projects.active(realm.id());
                if (projects.reconcilePeace(state, realm.id())) {
                    quests.setDirty();
                    if (project != null) projects.awardCompletion(server, realm.id(), project.id());
                }
            });
        }
        if(selected==KingdomCrisis.Choice.APOLOGIZE && (before.personality()==0 || before.personality()==3))
            state.diplomacy().prepareRepairMeeting(player.getUUID(),before.host(),before.other());
        if(selected==KingdomCrisis.Choice.REOPEN) {
            var deal=state.diplomacy().between(before.host(),before.other(),KingdomDiplomacy.Type.SUPPLY).orElseThrow();
            var need=KingdomMarketDemandService.current(player,before.other());
            state.diplomacy().respond(deal,KingdomNegotiation.answer(before.personality(),deal.type(),deal.terms(),
                    need.map(de.quest.village.LivingVillageNetworkState.VillageSnapshot::need).orElse(null),
                    need.map(de.quest.village.LivingVillageNetworkState.VillageSnapshot::condition).orElse(null)));
        }
        player.sendSystemMessage(Component.translatable("screen.village-quest.building."+(before.kind()==KingdomCrisis.Kind.LOYALTY?"loyalty":"crisis")+"_choice_done."+choice)); repair(player); return true;
    }
    record Voice(Component line,UUID id,long revision,UUID village,boolean leader,int endingMarker) {
        Voice(Component line,UUID id,long revision,UUID village,boolean leader) { this(line,id,revision,village,leader,0); }
    }
    static Voice dialogue(ServerPlayer player,KingdomNpcEntity body,KingdomPersonRegistry.View person) {
        var state=LivingKingdomsState.get(player.level().getServer()); var current=state.crises().current(player.getUUID());
        state.crises().refreshAgreement(player.getUUID()); current=state.crises().current(player.getUUID());
        if(current.isEmpty() || person.visit()!=null || person.guest()>=0 || person.role()==KingdomPersonRegistry.Role.MARKET_TRADER
                || !player.hasLineOfSight(body) || body.isSleeping()
                || state.anchors().official(person.village(),person.role().anchor)
                    .filter(a -> state.anchors().mayContinue(a.id(),player.level().getServer().overworld().getGameTime())).isEmpty()) return null;
        var c=current.get(); boolean other=c.other().equals(person.village());
        if(!other && !c.host().equals(person.village())) return null;
        int marker=c.phase()==KingdomCrisis.Phase.RESOLVED || c.phase()==KingdomCrisis.Phase.LAPSED
                ?1<<(person.role().ordinal()+(other?3:0)):0;
        if(marker>0 && (KingdomCrisisVoiceMemory.heard(QuestState.get(player.level().getServer()).getPlayerData(player.getUUID()),c.id())&marker)!=0) return null;
        var line=perspective(player,state,c,person.village(),person.role());
        if(person.role()!=KingdomPersonRegistry.Role.LEADER) return new Voice(line,c.id(),c.revision(),person.village(),false,marker);
        String scene=switch(c.phase()) { case OPEN,AID -> "request"; case WITHDRAWN -> "withdrawn"; case RECONCILING,READY -> "repair"; case RESOLVED -> "resolved"; case LAPSED -> "lapsed"; };
        var voice=Component.translatable("message.village-quest.kingdom."+(c.kind()==KingdomCrisis.Kind.LOYALTY?"loyalty":"crisis")+"_voice."+(other?c.personality()+".":"home.")+scene,
                state.village(c.host()).orElseThrow().name(),state.village(c.other()).orElseThrow().name(),c.need().label());
        boolean request=c.phase()==KingdomCrisis.Phase.OPEN || c.phase()==KingdomCrisis.Phase.AID;
        boolean liveNeed=KingdomMarketDemandService.current(player,c.other()).filter(n -> n.need()==c.need() && n.cyclesCompleted()==c.cycle() && shortage(n.condition())).isPresent();
        boolean paused=state.diplomacy().between(c.host(),c.other(),KingdomDiplomacy.Type.SUPPLY).filter(d -> d.status()==KingdomDiplomacy.Status.PAUSED).isPresent();
        boolean loyaltyPause=c.kind()!=KingdomCrisis.Kind.LOYALTY || state.diplomacy().between(c.host(),c.other(),KingdomDiplomacy.Type.FRIENDSHIP)
                .filter(d -> d.status()==KingdomDiplomacy.Status.PAUSED).isPresent();
        if(request && liveNeed || !request && paused && loyaltyPause && !terminal(c)) line=voice;
        return new Voice(line,c.id(),c.revision(),person.village(),true,marker);
    }
    static boolean unheardLeader(ServerPlayer player, Voice voice) {
        return voice.leader() && voice.endingMarker() == 0
                && LivingKingdomsState.get(player.level().getServer()).crises().current(player.getUUID())
                        .filter(c -> c.id().equals(voice.id()) && c.revision() == voice.revision()
                                && (c.heard() & (c.host().equals(voice.village()) ? 1 : 2)) == 0).isPresent();
    }
    static void delivered(ServerPlayer player,Voice voice) {
        var state=LivingKingdomsState.get(player.level().getServer());
        if(state.crises().current(player.getUUID()).filter(c -> c.id().equals(voice.id()) && c.revision()==voice.revision()).isEmpty()) return;
        if(voice.endingMarker()>0) {
            var quests=QuestState.get(player.level().getServer());
            KingdomCrisisVoiceMemory.delivered(quests.getPlayerData(player.getUUID()),voice.id(),voice.endingMarker()); quests.setDirty();
        } else if(voice.leader()) {
            state.crises().hear(player.getUUID(),voice.village()); repair(player);
        }
    }
    private static net.minecraft.network.chat.MutableComponent perspective(ServerPlayer player,LivingKingdomsState state,KingdomCrisis.View c,UUID village,KingdomPersonRegistry.Role role) {
        var line=Component.empty();
        var local=KingdomMarketDemandService.current(player,village);
        if(role==KingdomPersonRegistry.Role.STOREKEEPER) line.append(local
                .<Component>map(n -> promise("stock",state.village(village).orElseThrow().name(),n.condition().label(),n.need().label()))
                .orElseGet(() -> promise("unknown_stock"))).append(" ");
        String ending=state.crises().ending(player.getUUID());
        if(c.phase()==KingdomCrisis.Phase.RESOLVED) line.append(promise(ending.equals("aid")?"aid":ending.equals("natural")?"natural":ending.equals("reopened")?"reopened":"closed"));
        else if(c.phase()==KingdomCrisis.Phase.LAPSED) line.append(promise(ending.equals("agreement_changed")?"agreement_changed":"deferred"));
        else if(c.phase()==KingdomCrisis.Phase.WITHDRAWN || c.phase()==KingdomCrisis.Phase.RECONCILING || c.phase()==KingdomCrisis.Phase.READY) line.append(promise(
                state.diplomacy().between(c.host(),c.other(),KingdomDiplomacy.Type.SUPPLY).filter(d -> d.status()==KingdomDiplomacy.Status.PAUSED).isPresent()?"paused":"agreement_changed"));
        else {
            var need=KingdomMarketDemandService.current(player,c.other());
            boolean live=need.filter(n -> n.need()==c.need() && n.cyclesCompleted()==c.cycle() && shortage(n.condition())).isPresent();
            line.append(live?promise(village.equals(c.other())?"partner":"home",state.village(c.other()).orElseThrow().name(),c.need().label()):promise("outdated_need"));
            line.append(" ").append(promise(c.phase()==KingdomCrisis.Phase.AID?"aid_next":"options"));
        }
        var agreement=state.diplomacy().between(c.host(),c.other(),KingdomDiplomacy.Type.SUPPLY);
        agreement.ifPresent(d -> line.append(" ").append(promise("agreement",Component.translatable("screen.village-quest.building.diplomacy_terms."+d.terms().ordinal()),
                promise("status."+d.status().name().toLowerCase(Locale.ROOT)))));
        return line;
    }
    public static java.util.List<de.quest.quest.JournalActiveQuest> journal(net.minecraft.server.level.ServerLevel world,ServerPlayer player) {
        var state=LivingKingdomsState.get(world.getServer()); state.crises().refreshAgreement(player.getUUID());
        var current=state.crises().current(player.getUUID());
        if(current.isEmpty() || terminal(current.get())) return java.util.List.of(); var c=current.get();
        var lines=new ArrayList<Component>(); lines.add(perspective(player,state,c,c.host(),KingdomPersonRegistry.Role.STOREKEEPER));
        lines.add(promise("heard",Integer.bitCount(c.heard()),2));
        var council=state.anchors().official(c.host(),BuildingScanner.Role.COUNCIL);
        council.ifPresent(a -> lines.add(promise("council",state.village(c.host()).orElseThrow().name(),a.position().getX(),a.position().getY(),a.position().getZ())));
        return List.of(new de.quest.quest.JournalActiveQuest(new de.quest.quest.TrackerEntry("special:promise","special",promise("title"),
                guidance(player,state,c).goal()),lines,-1));
    }
    public static boolean active(ServerPlayer player) {
        return LivingKingdomsState.get(player.level().getServer()).crises().current(player.getUUID())
                .filter(c -> c.phase()!=KingdomCrisis.Phase.RESOLVED && c.phase()!=KingdomCrisis.Phase.LAPSED).isPresent();
    }
    private static net.minecraft.network.chat.MutableComponent promise(String key,Object... args) { return Component.translatable("message.village-quest.promise."+key,args); }
    private static void repair(ServerPlayer player) {
        var server=player.level().getServer(); var state=LivingKingdomsState.get(server); var current=state.crises().current(player.getUUID());
        if(current.filter(v -> v.phase()==KingdomCrisis.Phase.RECONCILING).isEmpty()) return; var c=current.get(); boolean done;
        if(c.personality()==0 || c.personality()==3) done=state.diplomacy().between(c.host(),c.other(),KingdomDiplomacy.Type.FRIENDSHIP)
                .filter(d -> d.revision()>state.crises().meetingBaseline(player.getUUID()) && (d.status()==KingdomDiplomacy.Status.SIGNED || state.diplomacy().repairMeeting(d)) && state.diplomacy().met(d)).isPresent();
        else if(c.personality()==1) done=KingdomMarketDemandService.current(player,c.other()).filter(n -> !shortage(n.condition())).isPresent();
        else done=KingdomRouteConnections.read(server).stream().anyMatch(r -> r.active() && r.joins(c.host(),c.other()))
                && (c.kind()!=KingdomCrisis.Kind.LOYALTY || state.crises().freshRepairDelivery(player.getUUID()));
        state.crises().ready(player.getUUID(),done);
    }
}
