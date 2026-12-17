package de.quest.caravan;

import net.minecraft.util.Prediction;
import de.quest.data.PlayerQuestData;
import de.quest.data.QuestState;
import de.quest.economy.CurrencyService;
import de.quest.economy.ProsperityService;
import de.quest.economy.DeliveryEconomy;
import de.quest.kingdom.KingdomProjectSupply;
import de.quest.reputation.ReputationService;
import de.quest.util.TimeUtil;
import de.quest.village.VillageNeed;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.InteractionResult;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.ItemContainerContents;
import de.quest.registry.ModItems;
import de.quest.shrine.VillageBondService;

/** Long-term progression, freight contracts and investments for the caravan network. */
public final class TradeGuildService {
    private static final String CONTRACT_TYPE = "guild_contract_type";
    private static final String CONTRACT_ROUTE = "guild_contract_route";
    private static final String CONTRACT_DUE_DAY = "guild_contract_due_day";
    private static final String CONTRACT_SUPPLIED = "guild_contract_supplied";
    private static final String CONTRACTS_COMPLETED = "guild_contracts_completed";
    public static int completedContracts(PlayerQuestData data) { return data.getTradeRouteInt(CONTRACTS_COMPLETED); }
    private static final String CONTRACT_QUOTE = "guild_contract_reward_quote";
    private static final int[] RANK_THRESHOLDS = {0, 30, 65, 110, 165};

    private TradeGuildService() {}

    public record FreightProgress(TradeContractType type,int route,boolean supplied,boolean waitingForSettlement) {}

    public static FreightProgress freightProgress(ServerLevel world,UUID owner) {
        var type=activeContract(world,owner);
        var data=data(world,owner);
        return type==null || expired(data)?null:new FreightProgress(type,data.getTradeRouteInt(CONTRACT_ROUTE)-1,
                data.hasTradeRouteFlag(CONTRACT_SUPPLIED),TradeContractHold.isHeld(data));
    }

    public static boolean canAbandon(ServerLevel world, UUID owner) {
        var progress = freightProgress(world, owner);
        return progress != null && !progress.supplied() && !progress.waitingForSettlement();
    }

    public static boolean abandon(ServerLevel world, UUID owner) {
        if (!canAbandon(world, owner)) return false;
        clearContract(data(world, owner));
        QuestState.get(world.getServer()).setDirty();
        return true;
    }

    static de.quest.network.Payloads.FreightView freightView(ServerLevel world,ServerPlayer player) {
        UUID owner=player.getUUID();
        var data=data(world,owner);
        var guidance = de.quest.kingdom.KingdomCrisisService.guidance(player);
        var kingdoms=de.quest.kingdom.LivingKingdomsState.get(world.getServer());
        var crisis=kingdoms.crises().current(owner).orElse(null);
        var progress=freightProgress(world,owner);
        String guidanceQuest = guidance.goal().equals(Component.empty()) ? "" : "special:promise";
        Component guidanceTitle = guidanceQuest.isEmpty() ? Component.empty() : Component.translatable("message.village-quest.promise.title");
        var village=de.quest.content.story.ShadowsTradeRoadEncounterService.currentVillage(world,player.blockPosition());
        boolean register=village!=null && player.level()==world && player.isAlive() && !player.isSpectator()
                && !TradeRouteService.isRegisteredDestination(data,village.centerX(),village.centerZ())
                && (!TradeRouteData.hasHome(data) || (data.getTradeRouteInt("home_x")!=village.centerX()
                    || data.getTradeRouteInt("home_z")!=village.centerZ())
                    && TradeRouteService.routeCount(world,owner)<TradeRouteService.routeCapacity(world,owner))
                && TradeRouteService.villageInhabitantStatus(world,village)==VillageInhabitantPolicy.Status.INHABITED;
        boolean registerRecommended=register && guidance.registerVillage()!=null
                && kingdoms.village(guidance.registerVillage()).filter(target -> target.legacyKey().anchorX()==village.centerX()
                    && target.legacyKey().anchorZ()==village.centerZ()).isPresent();
        if (progress!=null) {
            int amount = progress.type().amount();
            int cargo = progress.supplied() ? amount : Math.min(amount,countCargo(player,progress.type()));
            long pay = acceptedReward(data,progress.type(),distanceRewardMultiplier(
                    TradeRouteService.routeEconomyDistanceBlocks(world,owner,progress.route())));
            Component details = currentContractLine(world,owner).copy().append("\n")
                    .append(Component.translatable("screen.village-quest.trade_route.freight_route",
                            TradeRouteService.freightDestination(world,owner,progress.route()))).append("\n")
                    .append(Component.translatable("screen.village-quest.trade_route.freight_amount",cargo,amount))
                    .append(" · ").append(Component.translatable("screen.village-quest.trade_route.freight_quote",CurrencyService.formatBalance(pay)));
            Component objective=Component.translatable(progress.supplied()
                    ?"quest.village-quest.tracker.freight.arrival":"quest.village-quest.tracker.freight.supply",
                    progress.supplied()?new Object[]{progress.route()+1}
                            :new Object[]{cargo,amount,new ItemStack(progress.type().item()).getHoverName(),progress.route()+1});
            return new de.quest.network.Payloads.FreightView(
                    guidance.goal().equals(Component.empty())?objective:guidance.goal(),guidance.route(),
                    progress.route(),!progress.supplied() && !progress.waitingForSettlement() && cargo==amount,
                    register,List.of(),details,progress.supplied(),registerRecommended,guidanceQuest,guidanceTitle);
        }
        int routes=TradeRouteService.routeCount(world,owner);
        var offers=offers(world,owner).stream().map(type -> new de.quest.network.Payloads.FreightOffer(type.ordinal(),
                type.title(),new ItemStack(type.item(),type.amount()),guidance.route()>=0
                        && crisis != null && typeMatchesGuidedNeed(guidance.goal(),crisis.need(),type),
                java.util.stream.IntStream.range(0,routes).mapToObj(route -> Component.translatable(
                        "screen.village-quest.trade_route.freight_quote",CurrencyService.formatBalance(quote(world,owner,data,type,route)))
                        .append(" · ").append(TradeRouteService.freightDestination(world,owner,route)))
                        .map(Component.class::cast).toList())).toList();
        Component status=guidance.goal().equals(Component.empty())
                ? Component.translatable(offers.isEmpty()?"screen.village-quest.trade_route.freight_none":"screen.village-quest.trade_route.freight_select")
                : guidance.goal();
        return new de.quest.network.Payloads.FreightView(status,guidance.route(),-1,false,register,offers,Component.empty(),false,registerRecommended,guidanceQuest,guidanceTitle);
    }

    private static boolean typeMatchesGuidedNeed(Component goal,VillageNeed need,TradeContractType type) {
        return goal.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents key
                && (need == null ? key.getKey().equals("quest.village-quest.tracker.freight.select_route")
                : key.getKey().equals("message.village-quest.promise.next.contract") && need.matches(type.item()));
    }

    static boolean acceptMapContract(ServerLevel world,ServerPlayer player,int type,int route) {
        if (type<0 || type>=TradeContractType.values().length) return false;
        int offer=offers(world,player.getUUID()).indexOf(TradeContractType.values()[type]);
        return offer>=0 && acceptContract(world,player,offer+1,route);
    }

    /** Presentation only: expiry, settlement synchronization and payment stay in their event paths. */
    public static List<de.quest.quest.JournalActiveQuest> journalEntries(ServerLevel world, ServerPlayer player) {
        PlayerQuestData data=data(world,player.getUUID());
        TradeContractType type=activeContract(world,player.getUUID());
        if(type==null) return List.of();
        int route=data.getTradeRouteInt(CONTRACT_ROUTE);
        String instance=data.getTradeRouteString("guild_contract_instance");
        try { instance=UUID.fromString(instance).toString(); }
        catch(IllegalArgumentException absent) { instance="legacy:"+type.ordinal()+":"+Math.max(0,route); }
        Component objective;
        if(TradeContractHold.isHeld(data)) objective=Component.translatable(
                "message.village-quest.trade_guild.contract_settlement_hold",type.title(),route);
        else if(expired(data)) objective=Component.translatable("message.village-quest.trade_guild.contract_expired");
        else if(data.hasTradeRouteFlag(CONTRACT_SUPPLIED)) objective=Component.translatable(
                "quest.village-quest.tracker.freight.arrival",route);
        else objective=Component.translatable("quest.village-quest.tracker.freight.supply",
                Math.min(type.amount(),countCargo(player,type)),type.amount(),new ItemStack(type.item()).getHoverName(),route);
        var details=List.of(currentContractLine(world,player.getUUID()),
                Component.translatable("message.village-quest.trade_guild.contract_help"));
        return List.of(new de.quest.quest.JournalActiveQuest(new de.quest.quest.TrackerEntry(
                "special:freight:"+instance,"special",type.title(),objective),details,-1));
    }

    private static PlayerQuestData data(ServerLevel world, UUID playerId) {
        return QuestState.get(world.getServer()).getPlayerData(playerId);
    }

    public static int guildScore(ServerLevel world, UUID playerId) {
        if (world == null || playerId == null || !TradeRouteService.hasRouteAccess(world, playerId)) return 0;
        int score = TradeRouteService.routeCount(world, playerId) * 10
                + Math.max(0, data(world, playerId).getTradeRouteInt(CONTRACTS_COMPLETED)) * 8;
        for (int route = 0; route < TradeRouteService.routeCount(world, playerId); route++) {
            score += TradeRouteService.routeQuality(world, playerId, route) / 10;
            score += Math.min(30, TradeRouteService.routeSuccesses(world, playerId, route) * 3);
        }
        return score;
    }

    public static int guildRank(ServerLevel world, UUID playerId) {
        int score = guildScore(world, playerId);
        int rank = 1;
        for (int i = 0; i < RANK_THRESHOLDS.length; i++) {
            if (score >= RANK_THRESHOLDS[i]) rank = i + 1;
        }
        return Math.min(5, rank);
    }

    public static Component rankLabel(int rank) {
        return Component.translatable("text.village-quest.trade_guild.rank." + Math.max(1, Math.min(5, rank)));
    }

    public static List<Component> overview(ServerLevel world, UUID playerId) {
        expireIfNeeded(world, playerId);
        List<Component> lines = new ArrayList<>();
        int rank = guildRank(world, playerId);
        int score = guildScore(world, playerId);
        int next = rank >= 5 ? score : RANK_THRESHOLDS[rank];
        lines.add(Component.translatable("message.village-quest.trade_guild.overview",
                rankLabel(rank), score, next,
                TradeRouteService.incomeToday(world, playerId),
                TradeRouteService.escrow(world, playerId)).withStyle(ChatFormatting.GOLD));
        for (int route = 0; route < TradeRouteService.routeCount(world, playerId); route++) {
            lines.add(Component.translatable("message.village-quest.trade_guild.route",
                    route + 1,
                    TradeRouteService.specialization(world, playerId, route).label(),
                    TradeRouteService.routeQuality(world, playerId, route),
                    TradeRouteService.routeEconomyDistanceBlocks(world, playerId, route),
                    TradeRouteService.routeSuccesses(world, playerId, route)).withStyle(ChatFormatting.GRAY));
        }
        lines.add(currentContractLine(world, playerId));
        return lines;
    }

    public static List<TradeContractType> offers(ServerLevel world, UUID playerId) {
        return offers(world, playerId, (int) TimeUtil.currentDay());
    }

    private static List<TradeContractType> offers(ServerLevel world, UUID playerId, int day) {
        return offers(world, playerId, day, false);
    }

    public static List<TradeContractType> planningOffers(ServerLevel world, UUID playerId) {
        return offers(world, playerId, (int) TimeUtil.currentDay(), true);
    }

    private static List<TradeContractType> offers(ServerLevel world, UUID playerId, int day, boolean planning) {
        if (!DeliveryEconomy.canAccept(data(world, playerId), day, DeliveryEconomy.DAILY_COMMISSIONS)) return List.of();
        int rank = guildRank(world, playerId);
        List<TradeContractType> eligible = new ArrayList<>();
        for (TradeContractType type : TradeContractType.values()) {
            if (type.requiredGuildRank() <= rank) eligible.add(type);
        }
        if (eligible.isEmpty()) return List.of();
        var villages = planning ? VillageBondService.knownVillages(world, playerId) : VillageBondService.villages(world, playerId);
        List<TradeContractType> needMatched = eligible.stream()
                .filter(type -> villages.stream()
                        .anyMatch(village -> village.network() != null && village.network().need().matches(type.item())))
                .toList();
        List<TradeContractType> offers = new ArrayList<>();
        int seed = playerId.hashCode() * 31 + day * 17;
        var kingdom=de.quest.kingdom.LivingKingdomsState.get(world.getServer());
        var promised = java.util.stream.Stream.of(kingdom.relations().attackRepairNeeds(playerId),
                de.quest.kingdom.KingdomProjectSupply.requestedNeeds(world, kingdom, playerId),
                kingdom.crises().requestedNeeds(playerId), kingdom.diplomacy().requestedNeeds(playerId))
                .flatMap(List::stream).distinct().limit(3).toList();
        var promisedCargo=eligible.stream().filter(type -> promised.stream().anyMatch(need -> need.matches(type.item()))).toList();
        if(!promisedCargo.isEmpty()) {
            int start=Math.floorMod(seed,promisedCargo.size());
            for(int i=0;i<promisedCargo.size() && offers.size()<3;i++) offers.add(promisedCargo.get((start+i)%promisedCargo.size()));
        }
        // The story only nominates ordinary eligible cargo, after existing obligations.
        var storyNeed = de.quest.kingdom.RegionalSupplyStory.freightNeed(world, playerId);
        if (storyNeed != null && offers.size() < 3) eligible.stream()
                .filter(type -> storyNeed.matches(type.item()) && !offers.contains(type)).findFirst().ifPresent(offers::add);
        if (!needMatched.isEmpty()) {
            int start = Math.floorMod(seed, needMatched.size());
            for (int i = 0; i < needMatched.size() && offers.size() < 3; i++) {
                var candidate=needMatched.get((start+i)%needMatched.size());
                if(!offers.contains(candidate)) offers.add(candidate);
            }
        }
        int generalStart = Math.floorMod(seed, eligible.size());
        for (int i = 0; i < eligible.size() && offers.size() < 3; i++) {
            TradeContractType candidate = eligible.get((generalStart + i) % eligible.size());
            if (!offers.contains(candidate)) offers.add(candidate);
        }
        return List.copyOf(offers);
    }

    public static List<Component> contractBoard(ServerLevel world, UUID playerId) {
        expireIfNeeded(world, playerId);
        List<Component> lines = new ArrayList<>();
        TradeContractType active = activeContract(world, playerId);
        if (active != null) {
            lines.add(currentContractLine(world, playerId));
            lines.add(Component.translatable("message.village-quest.trade_guild.contract_help").withStyle(ChatFormatting.GRAY));
            return lines;
        }
        lines.add(Component.translatable("message.village-quest.trade_guild.contract_board")
                .withStyle(ChatFormatting.GOLD));
        int day = (int) TimeUtil.currentDay();
        List<TradeContractType> offers = offers(world, playerId, day);
        if (offers.isEmpty()) lines.add(Component.translatable("message.village-quest.delivery.daily_limit",
                DeliveryEconomy.DAILY_COMMISSIONS).withStyle(ChatFormatting.GRAY));
        for (int i = 0; i < offers.size(); i++) {
            TradeContractType type = offers.get(i);
            lines.add(Component.translatable("message.village-quest.trade_guild.contract_offer",
                    i + 1, type.title(), type.amount(), new ItemStack(type.item()).getHoverName(),
                    CurrencyService.formatBalance(type.reward()), type.specialization().label(),
                    matchingRouteLabel(world, playerId, type))
                    .withStyle(ChatFormatting.GRAY));
        }
        if (!offers.isEmpty()) {
            addConcordDispatch(world, playerId, offers, day, lines);
            lines.add(Component.translatable("message.village-quest.trade_guild.contract_help").withStyle(ChatFormatting.GRAY));
        }
        return lines;
    }

    private static void addConcordDispatch(ServerLevel world, UUID playerId, List<TradeContractType> offers,
                                           int day, List<Component> lines) {
        var playerData = data(world, playerId);
        var demands = KingdomProjectSupply.concordDemands(world, playerId);
        if (demands.isEmpty()) return;
        int rank = guildRank(world, playerId);
        for (int route = 0; route < TradeRouteService.routeCount(world, playerId); route++) {
            var demand = demandForRoute(demands, TradeRouteData.connectionId(playerData, route));
            if (demand == null) continue;
            lines.add(concordDispatch(demand, offers, route + 1, rank, day));
        }
    }

    static Component concordDispatch(KingdomProjectSupply.ConcordDemand demand, List<TradeContractType> offers,
                                     int routeNumber, int rank, long day) {
        for (int offer = 0; offer < offers.size(); offer++) {
            var type = offers.get(offer);
            if (!demand.need().matches(type.item())) continue;
            int offerNumber = offer + 1;
            var token = concordToken(demand, type, day, offerNumber, routeNumber);
            var command = "/vq routes contracts concord " + offerNumber + " " + routeNumber + " " + token;
            return Component.translatable("message.village-quest.trade_guild.concord_dispatch",
                    offerNumber, routeNumber, demand.destination(), demand.need().label(), type.title())
                    .withStyle(style -> style.withColor(ChatFormatting.GOLD).withClickEvent(new ClickEvent.RunCommand(command)));
        }
        return missingConcordOffer(demand, routeNumber, rank);
    }

    private static KingdomProjectSupply.ConcordDemand demandForRoute(List<KingdomProjectSupply.ConcordDemand> demands,
                                                                     UUID connection) {
        return demands.stream().filter(demand -> demand.connection().id().equals(connection)).findFirst().orElse(null);
    }

    private static int concordRank(VillageNeed need) {
        return java.util.Arrays.stream(TradeContractType.values()).filter(type -> need.matches(type.item()))
                .mapToInt(TradeContractType::requiredGuildRank).min().orElse(0);
    }

    private static Component missingConcordOffer(KingdomProjectSupply.ConcordDemand demand, int route, int rank) {
        int required = concordRank(demand.need());
        String key = required == 0 ? "concord_no_cargo" : required > rank ? "concord_rank" : "concord_other_offers";
        if (required > rank) return Component.translatable("message.village-quest.trade_guild." + key,
                route, demand.destination(), demand.need().label(), rankLabel(required)).withStyle(ChatFormatting.GRAY);
        return Component.translatable("message.village-quest.trade_guild." + key,
                route, demand.destination(), demand.need().label()).withStyle(ChatFormatting.GRAY);
    }

    // This binds a displayed selection to live server data. It never grants permission or reserves a commission.
    static UUID concordToken(KingdomProjectSupply.ConcordDemand demand, TradeContractType type, long day,
                             int offerNumber, int routeNumber) {
        var route = demand.connection();
        var identity = day + ":" + offerNumber + ":" + routeNumber + ":" + type.key() + ":" + route.id()
                + ":" + route.owner() + ":" + route.home() + ":" + route.destination()
                + ":" + demand.needOwner() + ":" + demand.needIndex() + ":" + demand.needCycle() + ":" + demand.need().id();
        return UUID.nameUUIDFromBytes(identity.getBytes(StandardCharsets.UTF_8));
    }

    public static boolean acceptContract(ServerLevel world, ServerPlayer player, int offerNumber, int routeIndex) {
        return acceptContract(world, player, offerNumber, routeIndex, null);
    }

    public static boolean acceptConcordContract(ServerLevel world, ServerPlayer player, int offerNumber, int routeIndex,
                                                 String token) {
        return acceptContract(world, player, offerNumber, routeIndex, token);
    }

    private static boolean acceptContract(ServerLevel world, ServerPlayer player, int offerNumber, int routeIndex,
                                          String concordToken) {
        if (world == null || player == null) return false;
        if (activeContract(world, player.getUUID()) != null) {
            if (concordToken != null) player.sendSystemMessage(currentContractLine(world, player.getUUID()), false);
            return false;
        }
        int day = (int) TimeUtil.currentDay();
        int limit = DeliveryEconomy.DAILY_COMMISSIONS;
        if (!DeliveryEconomy.canAccept(data(world, player.getUUID()), day, limit)) {
            player.sendSystemMessage(Component.translatable("message.village-quest.delivery.daily_limit",
                    limit).withStyle(ChatFormatting.GRAY), false);
            return false;
        }
        List<TradeContractType> offers = offers(world, player.getUUID(), day);
        if (offerNumber < 1 || offerNumber > offers.size()
                || routeIndex < 0 || routeIndex >= TradeRouteService.routeCount(world, player.getUUID())) {
            player.sendSystemMessage(Component.translatable(concordToken == null
                            ? "message.village-quest.trade_guild.contract_invalid"
                            : "message.village-quest.trade_guild.concord_stale")
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
        TradeContractType type = offers.get(offerNumber - 1);
        PlayerQuestData data = data(world, player.getUUID());
        if (concordToken != null) {
            var demand = demandForRoute(KingdomProjectSupply.concordDemands(world, player.getUUID()),
                    TradeRouteData.connectionId(data, routeIndex));
            if (demand == null || !demand.need().matches(type.item())
                    || !concordToken(demand, type, day, offerNumber, routeIndex + 1).toString().equals(concordToken)) {
                player.sendSystemMessage(Component.translatable("message.village-quest.trade_guild.concord_stale")
                        .withStyle(ChatFormatting.YELLOW), false);
                return false;
            }
        }
        if (!TradeRouteService.settlementAvailable(world, data, routeIndex)) {
            player.sendSystemMessage(Component.translatable(
                    "message.village-quest.village_life.work_paused").withStyle(ChatFormatting.YELLOW), false);
            return false;
        }
        if (!DeliveryEconomy.reserve(data, day, limit)) {
            player.sendSystemMessage(Component.translatable("message.village-quest.delivery.daily_limit",
                    limit).withStyle(ChatFormatting.GRAY), false);
            return false;
        }
        int quote = quote(world,player.getUUID(),data,type,routeIndex);
        data.setTradeRouteInt(CONTRACT_QUOTE, quote);
        data.setTradeRouteInt(CONTRACT_TYPE, type.ordinal() + 1);
        de.quest.network.GameplayStatsEvent.send(player,"quest","started","freight_"+type.key());
        data.setTradeRouteString("guild_contract_instance",UUID.randomUUID().toString());
        data.setTradeRouteInt(CONTRACT_ROUTE, routeIndex + 1);
        data.setTradeRouteInt(CONTRACT_DUE_DAY, day + 3);
        data.setTradeRouteFlag(CONTRACT_SUPPLIED, false);
        QuestState.get(world.getServer()).setDirty();
        player.sendSystemMessage(Component.translatable(matchesRouteNeed(world, player.getUUID(), routeIndex, type)
                        ? "message.village-quest.trade_guild.contract_accepted_matching"
                        : "message.village-quest.trade_guild.contract_accepted",
                type.title(), routeIndex + 1).withStyle(ChatFormatting.GREEN), false);
        return true;
    }

    private static int quote(ServerLevel world, UUID owner, PlayerQuestData data, TradeContractType type, int route) {
        return type.reward() + DeliveryEconomy.transportBonus(
                TradeRouteService.routeEconomyDistanceBlocks(world, owner, route),
                TradeRouteService.specialization(world, owner, route) == type.specialization(),
                TradeRouteService.hasUpgrade(world, owner, route, TradeRouteUpgrade.TRADE_OFFICE),
                TradeRouteData.status(data, route) == TradeRouteStatus.DANGEROUS);
    }

    private static boolean matchesRouteNeed(ServerLevel world, UUID playerId, int routeIndex, TradeContractType type) {
        int x = TradeRouteService.routeDestinationX(world, playerId, routeIndex);
        int z = TradeRouteService.routeDestinationZ(world, playerId, routeIndex);
        return VillageBondService.villages(world, playerId).stream()
                .anyMatch(village -> Math.abs(village.x() - x) <= 8 && Math.abs(village.z() - z) <= 8
                        && village.network().need().matches(type.item()));
    }

    private static Component matchingRouteLabel(ServerLevel world, UUID playerId, TradeContractType type) {
        List<String> matches = new ArrayList<>();
        for (int route = 0; route < TradeRouteService.routeCount(world, playerId); route++) {
            if (matchesRouteNeed(world, playerId, route, type)) matches.add(Integer.toString(route + 1));
        }
        return matches.isEmpty()
                ? Component.translatable("text.village-quest.trade_guild.contract.general_supply")
                : Component.translatable("text.village-quest.trade_guild.contract.need_routes", String.join(", ", matches));
    }

    public static boolean supplyContract(ServerLevel world, ServerPlayer player) {
        if (world == null || player == null) return false;
        TradeContractType type = activeContract(world, player.getUUID());
        PlayerQuestData data = data(world, player.getUUID());
        if (type == null || data.hasTradeRouteFlag(CONTRACT_SUPPLIED)) return false;
        if (syncSettlementHold(world, player.getUUID(), data)) {
            player.sendSystemMessage(Component.translatable(
                    "message.village-quest.village_life.work_paused").withStyle(ChatFormatting.YELLOW), false);
            return false;
        }
        if (expired(data)) {
            failContract(world, player.getUUID());
            return false;
        }
        var receipt = contractInstance(data, true);
        var intake = de.quest.shrine.OrdinaryDeliveryInventory.begin(player, receipt, () -> consume(player, type));
        if (intake == de.quest.shrine.OrdinaryDeliveryInventory.Result.MISSING) {
            de.quest.network.GameplayStatsEvent.send(player,"reject","freight","materials");
            player.sendSystemMessage(Component.translatable("message.village-quest.trade_guild.contract_missing",
                    type.amount(), new ItemStack(type.item()).getHoverName()).withStyle(ChatFormatting.RED), false);
            return false;
        }
        if (intake == de.quest.shrine.OrdinaryDeliveryInventory.Result.HELD) {
            player.sendSystemMessage(Component.translatable("message.village-quest.delivery.save_pending"), false);
            return false;
        }
        data.setTradeRouteFlag(CONTRACT_SUPPLIED, true);
        if (!de.quest.shrine.OrdinaryDeliveryInventory.commit(player, receipt)) {
            player.sendSystemMessage(Component.translatable("message.village-quest.delivery.save_pending"), false);
            return false;
        }
        player.sendSystemMessage(Component.translatable("message.village-quest.trade_guild.contract_supplied",
                type.title(), data.getTradeRouteInt(CONTRACT_ROUTE)).withStyle(ChatFormatting.GREEN), false);
        return true;
    }

    public static InteractionResult useSatchel(ServerLevel world, ServerPlayer player, ItemStack satchel) {
        if (world == null || player == null || satchel == null || !satchel.is(ModItems.GUILD_COURIERS_SATCHEL)) {
            return InteractionResult.FAIL;
        }
        if (de.quest.shrine.OrdinaryDeliveryInventory.blocksInventoryMutation(player)) {
            player.sendSystemMessage(Component.translatable("reward.village-quest.delivery_held"),false);
            return InteractionResult.FAIL;
        }
        ItemStack stored = satchel.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).copyOne();
        if (player.isShiftKeyDown()) {
            if (stored.isEmpty()) {
                player.sendSystemMessage(Component.translatable("message.village-quest.satchel.empty")
                        .withStyle(ChatFormatting.GRAY), false);
                return InteractionResult.FAIL;
            }
            satchel.set(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
            if (!player.getInventory().add(stored)) player.drop(stored, false, Prediction.SERVER_ONLY);
            player.inventoryMenu.broadcastChanges();
            player.sendSystemMessage(Component.translatable("message.village-quest.satchel.unpacked",
                    stored.getCount(), stored.getHoverName()).withStyle(ChatFormatting.GREEN), false);
            return InteractionResult.SUCCESS;
        }
        TradeContractType type = activeContract(world, player.getUUID());
        if (type == null) {
            player.sendSystemMessage(Component.translatable("message.village-quest.satchel.no_contract")
                    .withStyle(ChatFormatting.RED), false);
            return InteractionResult.FAIL;
        }
        if (!stored.isEmpty() && !stored.is(type.item())) {
            player.sendSystemMessage(Component.translatable("message.village-quest.satchel.wrong_cargo",
                    stored.getHoverName()).withStyle(ChatFormatting.RED), false);
            return InteractionResult.FAIL;
        }
        int storedCount = stored.getCount();
        int available = countLooseCargo(player, type.item());
        int moved = Math.min(type.amount() - storedCount, available);
        if (moved <= 0) {
            player.sendSystemMessage(Component.translatable("message.village-quest.satchel.missing",
                    type.amount() - storedCount, new ItemStack(type.item()).getHoverName())
                    .withStyle(ChatFormatting.RED), false);
            return InteractionResult.FAIL;
        }
        removeLooseCargo(player, type.item(), moved);
        satchel.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(
                List.of(new ItemStack(type.item(), storedCount + moved))));
        if(storedCount+moved==type.amount()) de.quest.kingdom.ArtifactJourneyService.packed(world,player,
                data(world,player.getUUID()).getTradeRouteInt(CONTRACTS_COMPLETED)+1,
                data(world,player.getUUID()).getTradeRouteInt(CONTRACT_ROUTE)-1,contractInstance(data(world,player.getUUID()),true));
        player.inventoryMenu.broadcastChanges();
        player.sendSystemMessage(Component.translatable("message.village-quest.satchel.packed",
                storedCount + moved, type.amount(), new ItemStack(type.item()).getHoverName())
                .withStyle(ChatFormatting.GREEN), false);
        return InteractionResult.SUCCESS;
    }

    public static void onRouteArrival(ServerLevel world, UUID ownerId, int routeIndex) {
        if (world == null || ownerId == null) return;
        PlayerQuestData data = data(world, ownerId);
        if (data.hasTradeRouteFlag("guild_contract_crew_loss_pending")) { onCrewJourneyLost(world, ownerId, data.getTradeRouteInt(CONTRACT_ROUTE) - 1); return; }

        if (syncSettlementHold(world, ownerId, data)
                || !TradeRouteService.settlementAvailable(world, data, routeIndex)) return;
        TradeContractType type = activeContract(world, ownerId);
        boolean suppliedFreight = type != null && !expired(data)
                && data.hasTradeRouteFlag(CONTRACT_SUPPLIED)
                && data.getTradeRouteInt(CONTRACT_ROUTE) == routeIndex + 1;
        UUID deliveredInstance = suppliedFreight ? contractInstance(data, false) : null;
        var regionalStory = deliveredInstance == null ? null : de.quest.kingdom.RegionalRoadStory.beforeFreight(world, ownerId, routeIndex, type.item());
        var supplyStory = deliveredInstance == null ? null : de.quest.kingdom.RegionalSupplyStory.beforeFreight(world, ownerId, routeIndex, type.item());
        var tarin = deliveredInstance == null ? null : de.quest.kingdom.LivingWorldTrade.before(world, ownerId, routeIndex, type.item());
        var supply = suppliedFreight ? de.quest.kingdom.KingdomProjectSupply.beforeArrival(world, ownerId, routeIndex,
                deliveredInstance, type.item()) : null;
        if (!de.quest.kingdom.KingdomProjectSupply.supportAlreadyRecorded(world, deliveredInstance))
            VillageBondService.recordRouteArrival(world, ownerId,
                    TradeRouteService.routeDestinationX(world, ownerId, routeIndex),
                    TradeRouteService.routeDestinationZ(world, ownerId, routeIndex),
                    suppliedFreight ? type.item() : null, suppliedFreight);
        de.quest.kingdom.ArtifactJourneyService.arrived(world,ownerId,routeIndex);
        if (type == null) return;
        if (expired(data)) {
            failContract(world, ownerId);
            return;
        }
        if (!data.hasTradeRouteFlag(CONTRACT_SUPPLIED) || data.getTradeRouteInt(CONTRACT_ROUTE) != routeIndex + 1) return;
        double multiplier = distanceRewardMultiplier(TradeRouteService.routeEconomyDistanceBlocks(world, ownerId, routeIndex));
        if (TradeRouteService.specialization(world, ownerId, routeIndex) == type.specialization()) multiplier += 0.25;
        if (TradeRouteService.hasUpgrade(world, ownerId, routeIndex, TradeRouteUpgrade.TRADE_OFFICE)) multiplier += 0.25;
        long reward = ProsperityService.applyCeremonyBonus(world, ownerId,
                acceptedReward(data, type, multiplier));
        CurrencyService.addBalance(world, ownerId, reward);
        ReputationService.add(world, ownerId, ReputationService.ReputationTrack.TRADE, 8 + guildRank(world, ownerId) * 2);
        data.setTradeRouteInt(CONTRACTS_COMPLETED, data.getTradeRouteInt(CONTRACTS_COMPLETED) + 1);
        clearContract(data);
        QuestState.get(world.getServer()).setDirty();
        de.quest.kingdom.KingdomFreightService.delivered(world, ownerId, routeIndex,
                data.getTradeRouteInt(CONTRACTS_COMPLETED), type.item(), deliveredInstance, supply, regionalStory, supplyStory, tarin);
        de.quest.kingdom.ArtifactJourneyService.delivered(world,ownerId,routeIndex,data.getTradeRouteInt(CONTRACTS_COMPLETED),deliveredInstance);
        de.quest.kingdom.KingdomStoryService.freightDelivered(world,ownerId,routeIndex,data.getTradeRouteInt(CONTRACTS_COMPLETED));
        ServerPlayer owner = world.getServer().getPlayerList().getPlayer(ownerId);
        if (owner != null) {
            de.quest.network.GameplayStatsEvent.send(owner,"quest","completed","freight_"+type.key());
            owner.sendSystemMessage(Component.translatable("message.village-quest.trade_guild.contract_complete",
                    type.title(), CurrencyService.formatDelta(reward)).withStyle(ChatFormatting.GREEN), false);
        }
    }

    public static void onRouteRemoved(ServerLevel world, UUID ownerId, int removedRouteIndex) {
        if (world == null || ownerId == null) return;
        PlayerQuestData data = data(world, ownerId);
        TradeContractType active = activeContract(world, ownerId);
        if (active == null) return;
        int assigned = data.getTradeRouteInt(CONTRACT_ROUTE) - 1;
        if (assigned == removedRouteIndex) {
            if (!refundSuppliedFreight(data, active)) return;
            ServerPlayer owner = world.getServer().getPlayerList().getPlayer(ownerId);
            clearContract(data);
            if (owner != null) deliverPendingRefund(world, owner);
            if (owner != null) de.quest.network.GameplayStatsEvent.send(owner,"quest","abandoned","freight_"+active.key());
            if (owner != null) owner.sendSystemMessage(Component.translatable(
                    "message.village-quest.trade_guild.contract_route_removed").withStyle(ChatFormatting.RED), false);
        } else if (assigned > removedRouteIndex) {
            data.setTradeRouteInt(CONTRACT_ROUTE, assigned);
        }
        QuestState.get(world.getServer()).setDirty();
    }

    public static boolean recordCrewLoss(PlayerQuestData data, int route) {
        if (data == null || data.getTradeRouteInt(CONTRACT_ROUTE) != route + 1) return false;
        int typeId = data.getTradeRouteInt(CONTRACT_TYPE);
        if (typeId <= 0 || typeId > TradeContractType.values().length) return false;
        data.setTradeRouteFlag("guild_contract_crew_loss_pending", true);
        if (data.hasTradeRouteFlag(CONTRACT_SUPPLIED) && !TradeContractRefundLedger.queue(data, typeId,
                TradeContractType.values()[typeId - 1].amount())) return false;
        clearContract(data); return true;
    }

    public static void onCrewJourneyLost(ServerLevel world, UUID ownerId, int route) {
        recordCrewLoss(data(world, ownerId), route); QuestState.get(world.getServer()).setDirty();
    }

    static double distanceRewardMultiplier(int economyDistanceBlocks) {
        return 1.0 + Math.min(0.35, Math.max(0, economyDistanceBlocks) / 2000.0);
    }

    static long acceptedReward(PlayerQuestData data, TradeContractType type, double legacyMultiplier) {
        int quote = data.getTradeRouteInt(CONTRACT_QUOTE);
        return quote > 0 ? quote : Math.max(type.legacyReward(), Math.round(type.legacyReward() * legacyMultiplier));
    }

    private static Component currentContractLine(ServerLevel world, UUID playerId) {
        PlayerQuestData data = data(world, playerId);
        TradeContractType type = activeContract(world, playerId);
        if (type == null) return Component.translatable("message.village-quest.trade_guild.contract_none").withStyle(ChatFormatting.GRAY);
        if (TradeContractHold.isHeld(data)) {
            return Component.translatable("message.village-quest.trade_guild.contract_settlement_hold",
                    type.title(), data.getTradeRouteInt(CONTRACT_ROUTE))
                    .withStyle(ChatFormatting.YELLOW);
        }
        return Component.translatable("message.village-quest.trade_guild.contract_current",
                type.title(), data.getTradeRouteInt(CONTRACT_ROUTE),
                data.hasTradeRouteFlag(CONTRACT_SUPPLIED)
                        ? Component.translatable("text.village-quest.trade_guild.loaded")
                        : Component.translatable("text.village-quest.trade_guild.awaiting_cargo"),
                data.getTradeRouteInt(CONTRACT_DUE_DAY) - (int) TimeUtil.currentDay())
                .withStyle(ChatFormatting.GRAY);
    }

    public static TradeContractType activeContract(ServerLevel world, UUID playerId) {
        int stored = data(world, playerId).getTradeRouteInt(CONTRACT_TYPE) - 1;
        TradeContractType[] values = TradeContractType.values();
        return stored >= 0 && stored < values.length ? values[stored] : null;
    }

    private static boolean expired(PlayerQuestData data) {
        return data.getTradeRouteInt(CONTRACT_DUE_DAY) <= (int) TimeUtil.currentDay();
    }

    private static void expireIfNeeded(ServerLevel world, UUID playerId) {
        if (activeContract(world, playerId) != null
                && !syncSettlementHold(world, playerId, data(world, playerId))
                && expired(data(world, playerId))) {
            failContract(world, playerId);
        }
    }

    /** Called for offline owners as soon as a known physical settlement changes state. */
    public static void onSettlementChanged(ServerLevel world, UUID playerId) {
        if (world != null && playerId != null && activeContract(world, playerId) != null) {
            syncSettlementHold(world, playerId, data(world, playerId));
        }
    }

    private static boolean syncSettlementHold(ServerLevel world, UUID ownerId, PlayerQuestData data) {
        if (activeContract(world, ownerId) == null) return false;
        int routeIndex = data.getTradeRouteInt(CONTRACT_ROUTE) - 1;
        int day = (int) TimeUtil.currentDay();
        if (!TradeRouteService.settlementAvailable(world, data, routeIndex)) {
            if (TradeContractHold.begin(data, day)) QuestState.get(world.getServer()).setDirty();
            return true;
        }
        if (TradeContractHold.end(data, day)) QuestState.get(world.getServer()).setDirty();
        return false;
    }

    private static void failContract(ServerLevel world, UUID ownerId) {
        PlayerQuestData data = data(world, ownerId);
        TradeContractType type = activeContract(world, ownerId);
        if (type != null && !refundSuppliedFreight(data, type)) return;
        clearContract(data);
        QuestState.get(world.getServer()).setDirty();
        ServerPlayer owner = world.getServer().getPlayerList().getPlayer(ownerId);
        if (owner != null) deliverPendingRefund(world, owner);
        if (owner != null && type != null) de.quest.network.GameplayStatsEvent.send(owner,"quest","abandoned","freight_"+type.key());
        if (owner != null) owner.sendSystemMessage(Component.translatable("message.village-quest.trade_guild.contract_expired")
                .withStyle(ChatFormatting.RED), false);
    }

    private static boolean refundSuppliedFreight(PlayerQuestData data, TradeContractType type) {
        return !data.hasTradeRouteFlag(CONTRACT_SUPPLIED)
                || TradeContractRefundLedger.queue(data, type.ordinal() + 1, type.amount());
    }

    public static void deliverPendingRefund(ServerLevel world, ServerPlayer player) {
        if (world == null || player == null
                || de.quest.shrine.OrdinaryDeliveryInventory.blocksInventoryMutation(player)) return;
        var data = data(world, player.getUUID());
        boolean queued = false;
        for (var refund : TradeContractRefundLedger.peek(data)) {
            var item = TradeContractType.values()[refund.typeId() - 1].item();
            int maximum = new ItemStack(item).getMaxStackSize();
            for (int rest = refund.amount(); rest > 0; rest -= maximum) {
                int count = Math.min(rest, maximum);
                if (!de.quest.reward.VanillaRewardService.queueItems(world, player, List.of(new ItemStack(item, count)))) break;
                TradeContractRefundLedger.claim(data, refund.typeId(), count);
                queued = true;
            }
        }
        if (queued) {
            QuestState.get(world.getServer()).setDirty();
            de.quest.reward.VanillaRewardService.deliverItems(world, player);
        }
    }

    private static UUID contractInstance(PlayerQuestData data,boolean adopt) {
        String raw=data.getTradeRouteString("guild_contract_instance");
        if(raw.isEmpty() && adopt) { raw=UUID.randomUUID().toString(); data.setTradeRouteString("guild_contract_instance",raw); }
        try { return UUID.fromString(raw); } catch(IllegalArgumentException unknown) { return null; }
    }
    private static void clearContract(PlayerQuestData data) {
        data.setTradeRouteString("guild_contract_instance","");
        data.setTradeRouteFlag("guild_contract_crew_loss_pending", false);
        data.setTradeRouteInt(CONTRACT_TYPE, 0);
        data.setTradeRouteInt(CONTRACT_ROUTE, 0);
        data.setTradeRouteInt(CONTRACT_DUE_DAY, 0);
        data.setTradeRouteInt(CONTRACT_QUOTE, 0);
        data.setTradeRouteFlag(CONTRACT_SUPPLIED, false);
        TradeContractHold.clear(data);
    }

    private static boolean consume(ServerPlayer player, TradeContractType type) {
        Inventory inventory = player.getInventory();
        if (countCargo(player,type) < type.amount()) return false;
        int remaining = type.amount();
        for (int slot = 0; slot < inventory.getContainerSize() && remaining > 0; slot++) {
            ItemStack satchel = inventory.getItem(slot);
            if (!satchel.is(ModItems.GUILD_COURIERS_SATCHEL)) continue;
            ItemStack cargo = satchel.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).copyOne();
            if (!cargo.is(type.item())) continue;
            int removed = Math.min(remaining, cargo.getCount());
            cargo.shrink(removed);
            remaining -= removed;
            satchel.set(DataComponents.CONTAINER, cargo.isEmpty() ? ItemContainerContents.EMPTY
                    : ItemContainerContents.fromItems(List.of(cargo)));
        }
        for (int slot = 0; slot < inventory.getContainerSize() && remaining > 0; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (!stack.is(type.item())) continue;
            int removed = Math.min(remaining, stack.getCount());
            stack.shrink(removed);
            remaining -= removed;
        }
        player.inventoryMenu.broadcastChanges();
        return true;
    }

    private static int countCargo(ServerPlayer player, TradeContractType type) {
        Inventory inventory = player.getInventory();
        int total = 0;
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.is(type.item())) total += stack.getCount();
            if (stack.is(ModItems.GUILD_COURIERS_SATCHEL)) {
                ItemStack cargo = stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).copyOne();
                if (cargo.is(type.item())) total += cargo.getCount();
            }
        }
        return total;
    }

    private static int countLooseCargo(ServerPlayer player, net.minecraft.world.item.Item item) {
        int count = 0;
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (stack.is(item)) count += stack.getCount();
        }
        return count;
    }

    private static void removeLooseCargo(ServerPlayer player, net.minecraft.world.item.Item item, int amount) {
        Inventory inventory = player.getInventory();
        int remaining = amount;
        for (int slot = 0; slot < inventory.getContainerSize() && remaining > 0; slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (!stack.is(item)) continue;
            int removed = Math.min(remaining, stack.getCount());
            stack.shrink(removed);
            remaining -= removed;
        }
    }
}
